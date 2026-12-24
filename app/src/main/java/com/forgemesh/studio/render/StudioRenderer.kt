package com.forgemesh.studio.render

import android.graphics.Bitmap
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import com.forgemesh.studio.model.Mat4
import com.forgemesh.studio.model.MeshPart
import com.forgemesh.studio.model.SceneDocument
import com.forgemesh.studio.model.Vec3
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.IntBuffer
import java.util.concurrent.ConcurrentLinkedQueue
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.cos
import kotlin.math.sin

class StudioRenderer(private val scene: SceneDocument) : GLSurfaceView.Renderer {

    @Volatile var yawDeg: Float = 24f
    @Volatile var pitchDeg: Float = 14f
    @Volatile var distance: Float = 3.1f
    @Volatile var showSkeleton: Boolean = true
    @Volatile var showGrid: Boolean = true
    @Volatile var wireframe: Boolean = false
    @Volatile var selectedPartId: String? = null

    private var meshProgram = 0
    private var lineProgram = 0
    private var projMatrix = Mat4.identity()
    private var lastFrameNs = System.nanoTime()

    private class GpuBuffers(
        var posVbo: Int = 0,
        var nrmVbo: Int = 0,
        var uvVbo: Int = 0,
        var ibo: Int = 0,
        var indexCount: Int = 0
    )

    private val gpuMap = HashMap<String, GpuBuffers>()
    private val pendingTextures = ConcurrentLinkedQueue<Pair<String, Bitmap>>()
    private val textureMap = HashMap<String, Int>()
    private var gridVbo = 0
    private var gridVertexCount = 0

    fun enqueueTextureForPart(partId: String, bitmap: Bitmap) {
        pendingTextures.add(partId to bitmap)
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES30.glClearColor(0.067f, 0.075f, 0.094f, 1.0f)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthFunc(GLES30.GL_LEQUAL)

        meshProgram = createProgram(MESH_VERT, MESH_FRAG)
        lineProgram = createProgram(LINE_VERT, LINE_FRAG)
        buildGridBuffer()
        lastFrameNs = System.nanoTime()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        val h = height.coerceAtLeast(1)
        GLES30.glViewport(0, 0, width, h)
        projMatrix = Mat4.perspective(45f, width.toFloat() / h.toFloat(), 0.05f, 80f)
    }

    override fun onDrawFrame(gl: GL10?) {
        val now = System.nanoTime()
        val dt = ((now - lastFrameNs) / 1_000_000_000f).coerceIn(0f, 0.05f)
        lastFrameNs = now

        processPendingTextures()
        scene.stepAnimation(dt)

        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)

        val yawRad = Math.toRadians(yawDeg.toDouble()).toFloat()
        val pitchRad = Math.toRadians(pitchDeg.coerceIn(-75f, 75f).toDouble()).toFloat()
        val eye = Vec3(
            x = distance * cos(pitchRad) * sin(yawRad),
            y = distance * sin(pitchRad) + 0.25f,
            z = distance * cos(pitchRad) * cos(yawRad)
        )
        val view = Mat4.lookAt(eye, Vec3(0f, 0.1f, 0f), Vec3(0f, 1f, 0f))
        val vp = Mat4.multiply(projMatrix, view)

        if (showGrid) {
            drawGrid(vp)
        }

        val boneById = scene.bones.associateBy { it.id }
        val partsSnapshot = scene.parts.toList()

        GLES30.glUseProgram(meshProgram)
        val uMvp = GLES30.glGetUniformLocation(meshProgram, "uMvp")
        val uModel = GLES30.glGetUniformLocation(meshProgram, "uModel")
        val uBaseColor = GLES30.glGetUniformLocation(meshProgram, "uBaseColor")
        val uMetallic = GLES30.glGetUniformLocation(meshProgram, "uMetallic")
        val uRoughness = GLES30.glGetUniformLocation(meshProgram, "uRoughness")
        val uEyePos = GLES30.glGetUniformLocation(meshProgram, "uEyePos")
        val uUseTex = GLES30.glGetUniformLocation(meshProgram, "uUseTex")
        val uTex = GLES30.glGetUniformLocation(meshProgram, "uTex")
        val uSelected = GLES30.glGetUniformLocation(meshProgram, "uSelected")

        GLES30.glUniform3f(uEyePos, eye.x, eye.y, eye.z)

        for (part in partsSnapshot) {
            val gpu = ensureGpuBuffers(part)
            if (gpu.indexCount <= 0) continue

            val local = Mat4.fromTRS(part.position, part.rotationDeg, part.scale)
            val model = part.boneId?.let { id ->
                boneById[id]?.let { Mat4.multiply(it.worldMatrix, local) }
            } ?: local
            val mvp = Mat4.multiply(vp, model)

            GLES30.glUniformMatrix4fv(uMvp, 1, false, mvp, 0)
            GLES30.glUniformMatrix4fv(uModel, 1, false, model, 0)

            val c = part.material.colorArgb
            GLES30.glUniform3f(
                uBaseColor,
                ((c shr 16) and 0xFF) / 255f,
                ((c shr 8) and 0xFF) / 255f,
                (c and 0xFF) / 255f
            )
            GLES30.glUniform1f(uMetallic, part.material.metallic)
            GLES30.glUniform1f(uRoughness, part.material.roughness)
            GLES30.glUniform1f(uSelected, if (part.id == selectedPartId) 1f else 0f)

            val texId = textureMap[part.id]
            if (texId != null) {
                GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texId)
                GLES30.glUniform1i(uTex, 0)
                GLES30.glUniform1i(uUseTex, 1)
            } else {
                GLES30.glUniform1i(uUseTex, 0)
            }

            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, gpu.posVbo)
            GLES30.glEnableVertexAttribArray(0)
            GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 0, 0)

            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, gpu.nrmVbo)
            GLES30.glEnableVertexAttribArray(1)
            GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, 0, 0)

            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, gpu.uvVbo)
            GLES30.glEnableVertexAttribArray(2)
            GLES30.glVertexAttribPointer(2, 2, GLES30.GL_FLOAT, false, 0, 0)

            GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, gpu.ibo)
            val mode = if (wireframe) GLES30.GL_LINES else GLES30.GL_TRIANGLES
            GLES30.glDrawElements(mode, gpu.indexCount, GLES30.GL_UNSIGNED_INT, 0)
        }

        if (showSkeleton && scene.bones.isNotEmpty()) {
            drawSkeleton(vp)
        }
    }

    private fun processPendingTextures() {
        while (true) {
            val pair = pendingTextures.poll() ?: break
            val (partId, bmp) = pair
            val texHandles = IntArray(1)
            GLES30.glGenTextures(1, texHandles, 0)
            val texId = texHandles[0]
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texId)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_REPEAT)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_REPEAT)
            GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bmp, 0)
            GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
            textureMap[partId]?.let { old -> GLES30.glDeleteTextures(1, intArrayOf(old), 0) }
            textureMap[partId] = texId
        }
    }

    private fun ensureGpuBuffers(part: MeshPart): GpuBuffers {
        val existing = gpuMap[part.id]
        if (existing != null && !part.dirtyGpu) return existing

        val gpu = existing ?: GpuBuffers().also {
            val ids = IntArray(4)
            GLES30.glGenBuffers(4, ids, 0)
            it.posVbo = ids[0]
            it.nrmVbo = ids[1]
            it.uvVbo = ids[2]
            it.ibo = ids[3]
            gpuMap[part.id] = it
        }

        uploadFloatBuffer(gpu.posVbo, part.positions)
        uploadFloatBuffer(gpu.nrmVbo, part.normals)
        uploadFloatBuffer(gpu.uvVbo, part.uvs)
        uploadIndexBuffer(gpu.ibo, part.indices)
        gpu.indexCount = part.indices.size
        part.dirtyGpu = false
        return gpu
    }

    private fun buildGridBuffer() {
        val lines = mutableListOf<Float>()
        val half = 3f
        val step = 0.5f
        val y = -0.78f
        var x = -half
        while (x <= half + 0.001f) {
            lines.add(x); lines.add(y); lines.add(-half)
            lines.add(x); lines.add(y); lines.add(half)
            lines.add(-half); lines.add(y); lines.add(x)
            lines.add(half); lines.add(y); lines.add(x)
            x += step
        }
        val arr = lines.toFloatArray()
        gridVertexCount = arr.size / 3
        val ids = IntArray(1)
        GLES30.glGenBuffers(1, ids, 0)
        gridVbo = ids[0]
        uploadFloatBuffer(gridVbo, arr)
    }

    private fun drawGrid(vp: FloatArray) {
        GLES30.glUseProgram(lineProgram)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(lineProgram, "uMvp"), 1, false, vp, 0)
        GLES30.glUniform4f(GLES30.glGetUniformLocation(lineProgram, "uColor"), 0.20f, 0.24f, 0.31f, 0.7f)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, gridVbo)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 0, 0)
        GLES30.glDrawArrays(GLES30.GL_LINES, 0, gridVertexCount)
    }

    private fun drawSkeleton(vp: FloatArray) {
        val byId = scene.bones.associateBy { it.id }
        val segs = mutableListOf<Float>()
        for (b in scene.bones) {
            val head = Mat4.transformPoint(b.worldMatrix, Vec3(0f, 0f, 0f))
            val parent = b.parentId?.let { byId[it] }
            if (parent != null) {
                val pHead = Mat4.transformPoint(parent.worldMatrix, Vec3(0f, 0f, 0f))
                segs.add(pHead.x); segs.add(pHead.y); segs.add(pHead.z)
                segs.add(head.x); segs.add(head.y); segs.add(head.z)
            }
        }
        if (segs.isEmpty()) return
        val buf = toFloatBuffer(segs.toFloatArray())
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glUseProgram(lineProgram)
        GLES30.glLineWidth(4f)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(lineProgram, "uMvp"), 1, false, vp, 0)
        GLES30.glUniform4f(GLES30.glGetUniformLocation(lineProgram, "uColor"), 0.23f, 0.51f, 0.96f, 1.0f)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 0, buf)
        GLES30.glDrawArrays(GLES30.GL_LINES, 0, segs.size / 3)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
    }

    private fun uploadFloatBuffer(vbo: Int, data: FloatArray) {
        val buf = toFloatBuffer(data)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, data.size * 4, buf, GLES30.GL_DYNAMIC_DRAW)
    }

    private fun uploadIndexBuffer(ibo: Int, data: IntArray) {
        val buf: IntBuffer = ByteBuffer.allocateDirect(data.size * 4)
            .order(ByteOrder.nativeOrder())
            .asIntBuffer()
            .apply { put(data); position(0) }
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, ibo)
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, data.size * 4, buf, GLES30.GL_DYNAMIC_DRAW)
    }

    private fun toFloatBuffer(data: FloatArray): FloatBuffer =
        ByteBuffer.allocateDirect(data.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply { put(data); position(0) }

    private fun createProgram(vertSrc: String, fragSrc: String): Int {
        val vs = compileShader(GLES30.GL_VERTEX_SHADER, vertSrc)
        val fs = compileShader(GLES30.GL_FRAGMENT_SHADER, fragSrc)
        val prog = GLES30.glCreateProgram()
        GLES30.glAttachShader(prog, vs)
        GLES30.glAttachShader(prog, fs)
        GLES30.glLinkProgram(prog)
        val status = IntArray(1)
        GLES30.glGetProgramiv(prog, GLES30.GL_LINK_STATUS, status, 0)
        if (status[0] == 0) {
            val log = GLES30.glGetProgramInfoLog(prog)
            GLES30.glDeleteProgram(prog)
            throw RuntimeException("GLSL link hatasi: $log")
        }
        return prog
    }

    private fun compileShader(type: Int, src: String): Int {
        val s = GLES30.glCreateShader(type)
        GLES30.glShaderSource(s, src)
        GLES30.glCompileShader(s)
        val status = IntArray(1)
        GLES30.glGetShaderiv(s, GLES30.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            val log = GLES30.glGetShaderInfoLog(s)
            GLES30.glDeleteShader(s)
            throw RuntimeException("GLSL derleme hatasi: $log")
        }
        return s
    }

    companion object {
        private val MESH_VERT = """
            #version 300 es
            layout(location = 0) in vec3 aPos;
            layout(location = 1) in vec3 aNormal;
            layout(location = 2) in vec2 aUv;
            uniform mat4 uMvp;
            uniform mat4 uModel;
            out vec3 vWorldPos;
            out vec3 vNormal;
            out vec2 vUv;
            void main() {
                vec4 world = uModel * vec4(aPos, 1.0);
                vWorldPos = world.xyz;
                vNormal = normalize(mat3(uModel) * aNormal);
                vUv = aUv;
                gl_Position = uMvp * vec4(aPos, 1.0);
            }
        """.trimIndent()

        private val MESH_FRAG = """
            #version 300 es
            precision highp float;
            in vec3 vWorldPos;
            in vec3 vNormal;
            in vec2 vUv;
            uniform vec3 uBaseColor;
            uniform float uMetallic;
            uniform float uRoughness;
            uniform vec3 uEyePos;
            uniform int uUseTex;
            uniform sampler2D uTex;
            uniform float uSelected;
            out vec4 fragColor;
            void main() {
                vec3 N = normalize(vNormal);
                vec3 V = normalize(uEyePos - vWorldPos);
                vec3 keyDir = normalize(vec3(0.55, 0.78, 0.62));
                vec3 fillDir = normalize(vec3(-0.65, 0.35, -0.45));
                vec3 albedo = uBaseColor;
                if (uUseTex == 1) {
                    albedo = mix(albedo, texture(uTex, vUv).rgb, 0.92);
                }
                float diffKey = max(dot(N, keyDir), 0.0);
                float diffFill = max(dot(N, fillDir), 0.0) * 0.38;
                vec3 H = normalize(keyDir + V);
                float shininess = mix(96.0, 8.0, clamp(uRoughness, 0.05, 1.0));
                float spec = pow(max(dot(N, H), 0.0), shininess) * mix(0.22, 0.88, uMetallic);
                float rim = pow(1.0 - max(dot(N, V), 0.0), 3.0) * 0.25;
                vec3 col = albedo * (0.20 + diffKey * 0.88 + diffFill) + vec3(spec) + vec3(0.45, 0.62, 0.92) * rim;
                if (uSelected > 0.5) {
                    col = mix(col, vec3(0.23, 0.51, 0.96), 0.16);
                }
                fragColor = vec4(col, 1.0);
            }
        """.trimIndent()

        private val LINE_VERT = """
            #version 300 es
            layout(location = 0) in vec3 aPos;
            uniform mat4 uMvp;
            void main() {
                gl_Position = uMvp * vec4(aPos, 1.0);
            }
        """.trimIndent()

        private val LINE_FRAG = """
            #version 300 es
            precision mediump float;
            uniform vec4 uColor;
            out vec4 fragColor;
            void main() {
                fragColor = uColor;
            }
        """.trimIndent()
    }
}
