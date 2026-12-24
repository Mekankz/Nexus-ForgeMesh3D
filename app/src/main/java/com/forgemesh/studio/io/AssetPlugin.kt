package com.forgemesh.studio.io

import com.forgemesh.studio.model.MeshPart
import com.forgemesh.studio.model.SceneDocument
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class ImportOutcome(
    val loadedParts: Int,
    val loadedImages: Int,
    val summary: String,
    val textures: List<Pair<String, ByteArray>> = emptyList()
)

interface AssetPlugin {
    val supportedExtensions: Set<String>
    fun canHandle(fileName: String): Boolean {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return ext in supportedExtensions
    }
    fun importBytes(fileName: String, bytes: ByteArray, scene: SceneDocument): ImportOutcome
}

object PluginRegistry {
    private val plugins: List<AssetPlugin> = listOf(
        GlbPlugin(),
        GltfJsonPlugin(),
        ObjPlugin(),
        ArchivePlugin()
    )

    fun importFile(fileName: String, bytes: ByteArray, scene: SceneDocument): ImportOutcome {
        val plugin = plugins.firstOrNull { it.canHandle(fileName) }
            ?: return ImportOutcome(0, 0, "Desteklenmeyen dosya turu: $fileName")
        return plugin.importBytes(fileName, bytes, scene)
    }

    fun exportGlb(scene: SceneDocument): ByteArray = GlbCodec.write(scene)

    fun exportObj(scene: SceneDocument): ByteArray = ObjCodec.write(scene)

    fun exportProjectZip(scene: SceneDocument): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zos ->
            val glb = GlbCodec.write(scene)
            zos.putNextEntry(ZipEntry("scene.glb"))
            zos.write(glb)
            zos.closeEntry()

            val obj = ObjCodec.write(scene)
            zos.putNextEntry(ZipEntry("scene.obj"))
            zos.write(obj)
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("animation_script.txt"))
            zos.write(scene.scriptText.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }
        return out.toByteArray()
    }
}

class GlbPlugin : AssetPlugin {
    override val supportedExtensions = setOf("glb")
    override fun importBytes(fileName: String, bytes: ByteArray, scene: SceneDocument): ImportOutcome {
        val parts = GlbCodec.read(bytes, fileName.substringBeforeLast('.'))
        if (parts.isEmpty()) return ImportOutcome(0, 0, "GLB okunamadi veya bos: $fileName")
        scene.parts.addAll(parts)
        return ImportOutcome(parts.size, 0, "GLB yuklendi: ${parts.size} mesh parcasi.")
    }
}

class GltfJsonPlugin : AssetPlugin {
    override val supportedExtensions = setOf("gltf", "glds")
    override fun importBytes(fileName: String, bytes: ByteArray, scene: SceneDocument): ImportOutcome {
        val parts = GlbCodec.readGltfJson(bytes.toString(Charsets.UTF_8), fileName.substringBeforeLast('.'))
        if (parts.isEmpty()) return ImportOutcome(0, 0, "GLTF/GLDS okunamadi: $fileName")
        scene.parts.addAll(parts)
        return ImportOutcome(parts.size, 0, "GLTF/GLDS yuklendi: ${parts.size} mesh parcasi.")
    }
}

class ObjPlugin : AssetPlugin {
    override val supportedExtensions = setOf("obj")
    override fun importBytes(fileName: String, bytes: ByteArray, scene: SceneDocument): ImportOutcome {
        val part = ObjCodec.read(bytes.toString(Charsets.UTF_8), fileName.substringBeforeLast('.'))
            ?: return ImportOutcome(0, 0, "OBJ icinde gecerli vertex bulunamadi.")
        scene.parts.add(part)
        return ImportOutcome(1, 0, "OBJ yuklendi: ${part.vertexCount} vertex, ${part.triangleCount} ucgen.")
    }
}

class ArchivePlugin : AssetPlugin {
    override val supportedExtensions = setOf("zip", "obb")
    private val maxEntryBytes = 40 * 1024 * 1024

    override fun importBytes(fileName: String, bytes: ByteArray, scene: SceneDocument): ImportOutcome {
        var meshCount = 0
        var imageCount = 0
        val textures = mutableListOf<Pair<String, ByteArray>>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val safeName = entry.name.replace('\\', '/')
                if (!entry.isDirectory && !safeName.contains("..")) {
                    val leaf = safeName.substringAfterLast('/')
                    val ext = leaf.substringAfterLast('.', "").lowercase()
                    val data = readLimited(zis, maxEntryBytes)
                    if (data != null) {
                        when (ext) {
                            "glb" -> {
                                val parts = GlbCodec.read(data, leaf.substringBeforeLast('.'))
                                scene.parts.addAll(parts)
                                meshCount += parts.size
                            }
                            "gltf", "glds" -> {
                                val parts = GlbCodec.readGltfJson(data.toString(Charsets.UTF_8), leaf.substringBeforeLast('.'))
                                scene.parts.addAll(parts)
                                meshCount += parts.size
                            }
                            "obj" -> {
                                val part = ObjCodec.read(data.toString(Charsets.UTF_8), leaf.substringBeforeLast('.'))
                                if (part != null) {
                                    scene.parts.add(part)
                                    meshCount++
                                }
                            }
                            "png", "jpg", "jpeg" -> {
                                textures.add(leaf to data)
                                imageCount++
                            }
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        return ImportOutcome(
            loadedParts = meshCount,
            loadedImages = imageCount,
            summary = "Arsiv ($fileName): $meshCount mesh, $imageCount gorsel islendi.",
            textures = textures
        )
    }

    private fun readLimited(zis: ZipInputStream, maxBytes: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            val n = zis.read(buf)
            if (n <= 0) break
            total += n
            if (total > maxBytes) return null
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }
}

object ObjCodec {
    fun read(text: String, defaultName: String): MeshPart? {
        val rawPos = mutableListOf<Float>()
        val rawNrm = mutableListOf<Float>()
        val rawUv = mutableListOf<Float>()
        val outPos = mutableListOf<Float>()
        val outNrm = mutableListOf<Float>()
        val outUv = mutableListOf<Float>()
        val indices = mutableListOf<Int>()
        val vertexMap = HashMap<String, Int>()

        for (rawLine in text.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            val t = line.split(Regex("\\s+"))
            when (t[0]) {
                "v" -> if (t.size >= 4) {
                    rawPos.add(t[1].toFloat()); rawPos.add(t[2].toFloat()); rawPos.add(t[3].toFloat())
                }
                "vn" -> if (t.size >= 4) {
                    rawNrm.add(t[1].toFloat()); rawNrm.add(t[2].toFloat()); rawNrm.add(t[3].toFloat())
                }
                "vt" -> if (t.size >= 3) {
                    rawUv.add(t[1].toFloat()); rawUv.add(1f - t[2].toFloat())
                }
                "f" -> if (t.size >= 4) {
                    val faceIdx = IntArray(t.size - 1)
                    for (k in 1 until t.size) {
                        val key = t[k]
                        faceIdx[k - 1] = vertexMap.getOrPut(key) {
                            val parts = key.split('/')
                            val vi = resolveIndex(parts[0].toInt(), rawPos.size / 3)
                            outPos.add(rawPos[vi * 3]); outPos.add(rawPos[vi * 3 + 1]); outPos.add(rawPos[vi * 3 + 2])

                            if (parts.size > 1 && parts[1].isNotEmpty() && rawUv.isNotEmpty()) {
                                val ti = resolveIndex(parts[1].toInt(), rawUv.size / 2)
                                outUv.add(rawUv[ti * 2]); outUv.add(rawUv[ti * 2 + 1])
                            } else {
                                outUv.add(0f); outUv.add(0f)
                            }

                            if (parts.size > 2 && parts[2].isNotEmpty() && rawNrm.isNotEmpty()) {
                                val ni = resolveIndex(parts[2].toInt(), rawNrm.size / 3)
                                outNrm.add(rawNrm[ni * 3]); outNrm.add(rawNrm[ni * 3 + 1]); outNrm.add(rawNrm[ni * 3 + 2])
                            } else {
                                outNrm.add(0f); outNrm.add(1f); outNrm.add(0f)
                            }
                            (outPos.size / 3) - 1
                        }
                    }
                    for (k in 1 until faceIdx.size - 1) {
                        indices.add(faceIdx[0])
                        indices.add(faceIdx[k])
                        indices.add(faceIdx[k + 1])
                    }
                }
            }
        }

        if (outPos.isEmpty() || indices.isEmpty()) return null
        val mesh = MeshPart(
            name = defaultName,
            positions = outPos.toFloatArray(),
            normals = outNrm.toFloatArray(),
            uvs = outUv.toFloatArray(),
            indices = indices.toIntArray()
        )
        if (rawNrm.isEmpty()) mesh.recalculateNormals()
        return mesh
    }

    private fun resolveIndex(raw: Int, count: Int): Int {
        val idx = if (raw < 0) count + raw else raw - 1
        return idx.coerceIn(0, (count - 1).coerceAtLeast(0))
    }

    fun write(scene: SceneDocument): ByteArray {
        val sb = StringBuilder()
        sb.append("# ForgeMesh 3D OBJ Export\n")
        var vOffset = 1
        for (part in scene.parts) {
            sb.append("o ").append(part.name).append('\n')
            var i = 0
            while (i + 2 < part.positions.size) {
                sb.append("v ")
                    .append(part.positions[i]).append(' ')
                    .append(part.positions[i + 1]).append(' ')
                    .append(part.positions[i + 2]).append('\n')
                i += 3
            }
            var j = 0
            while (j + 2 < part.normals.size) {
                sb.append("vn ")
                    .append(part.normals[j]).append(' ')
                    .append(part.normals[j + 1]).append(' ')
                    .append(part.normals[j + 2]).append('\n')
                j += 3
            }
            var u = 0
            while (u + 1 < part.uvs.size) {
                sb.append("vt ")
                    .append(part.uvs[u]).append(' ')
                    .append(1f - part.uvs[u + 1]).append('\n')
                u += 2
            }
            var k = 0
            while (k + 2 < part.indices.size) {
                val a = part.indices[k] + vOffset
                val b = part.indices[k + 1] + vOffset
                val c = part.indices[k + 2] + vOffset
                sb.append("f $a/$a/$a $b/$b/$b $c/$c/$c\n")
                k += 3
            }
            vOffset += part.vertexCount
        }
        return sb.toString().toByteArray(Charsets.UTF_8)
    }
}

object GlbCodec {
    private const val GLTF_MAGIC = 0x46546C67
    private const val CHUNK_JSON = 0x4E4F534A
    private const val CHUNK_BIN = 0x004E4942

    fun read(bytes: ByteArray, baseName: String): List<MeshPart> {
        if (bytes.size < 20) return emptyList()
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val magic = bb.int
        val version = bb.int
        if (magic != GLTF_MAGIC || version != 2) return emptyList()
        bb.int // total length

        var jsonText: String? = null
        var binChunk: ByteArray? = null

        while (bb.remaining() >= 8) {
            val chunkLen = bb.int
            val chunkType = bb.int
            if (chunkLen < 0 || chunkLen > bb.remaining()) break
            val chunkData = ByteArray(chunkLen)
            bb.get(chunkData)
            when (chunkType) {
                CHUNK_JSON -> jsonText = chunkData.toString(Charsets.UTF_8).trimEnd('\u0000', ' ')
                CHUNK_BIN -> binChunk = chunkData
            }
        }
        if (jsonText == null || binChunk == null) return emptyList()
        return parseGltfInternal(jsonText, listOf(binChunk), baseName)
    }

    fun readGltfJson(jsonText: String, baseName: String): List<MeshPart> {
        return try {
            val root = org.json.JSONObject(jsonText)
            val buffersArr = root.optJSONArray("buffers") ?: return emptyList()
            val buffers = mutableListOf<ByteArray>()
            for (i in 0 until buffersArr.length()) {
                val uri = buffersArr.getJSONObject(i).optString("uri", "")
                if (uri.startsWith("data:") && uri.contains(",")) {
                    val b64 = uri.substringAfter(",")
                    buffers.add(android.util.Base64.decode(b64, android.util.Base64.DEFAULT))
                } else {
                    buffers.add(ByteArray(0))
                }
            }
            parseGltfInternal(jsonText, buffers, baseName)
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun parseGltfInternal(
        jsonText: String,
        buffers: List<ByteArray>,
        baseName: String
    ): List<MeshPart> {
        val out = mutableListOf<MeshPart>()
        try {
            val root = org.json.JSONObject(jsonText)
            val meshes = root.optJSONArray("meshes") ?: return emptyList()
            val accessors = root.optJSONArray("accessors") ?: return emptyList()
            val bufferViews = root.optJSONArray("bufferViews") ?: return emptyList()

            for (m in 0 until meshes.length()) {
                val meshObj = meshes.getJSONObject(m)
                val meshName = meshObj.optString("name", "${baseName}_$m")
                val prims = meshObj.optJSONArray("primitives") ?: continue
                for (p in 0 until prims.length()) {
                    val prim = prims.getJSONObject(p)
                    val attrs = prim.optJSONObject("attributes") ?: continue
                    if (!attrs.has("POSITION")) continue
                    val positions = readFloatAccessor(attrs.getInt("POSITION"), accessors, bufferViews, buffers, 3)
                        ?: continue
                    val vCount = positions.size / 3
                    val normals = if (attrs.has("NORMAL")) {
                        readFloatAccessor(attrs.getInt("NORMAL"), accessors, bufferViews, buffers, 3)
                            ?: FloatArray(positions.size)
                    } else FloatArray(positions.size)
                    val uvs = if (attrs.has("TEXCOORD_0")) {
                        readFloatAccessor(attrs.getInt("TEXCOORD_0"), accessors, bufferViews, buffers, 2)
                            ?: FloatArray(vCount * 2)
                    } else FloatArray(vCount * 2)
                    val indices = if (prim.has("indices")) {
                        readIndexAccessor(prim.getInt("indices"), accessors, bufferViews, buffers)
                            ?: IntArray(vCount) { it }
                    } else IntArray(vCount) { it }

                    val part = MeshPart(
                        name = if (prims.length() == 1) meshName else "${meshName}_$p",
                        positions = positions,
                        normals = normals,
                        uvs = uvs,
                        indices = indices
                    )
                    if (!attrs.has("NORMAL")) part.recalculateNormals()
                    out.add(part)
                }
            }
        } catch (_: Exception) {
        }
        return out
    }

    private fun readFloatAccessor(
        idx: Int,
        accessors: org.json.JSONArray,
        bufferViews: org.json.JSONArray,
        buffers: List<ByteArray>,
        components: Int
    ): FloatArray? {
        val acc = accessors.getJSONObject(idx)
        val viewIdx = acc.optInt("bufferView", -1)
        if (viewIdx < 0) return null
        val bv = bufferViews.getJSONObject(viewIdx)
        val buf = buffers.getOrNull(bv.optInt("buffer", 0)) ?: return null
        val offset = bv.optInt("byteOffset", 0) + acc.optInt("byteOffset", 0)
        val count = acc.getInt("count")
        val stride = bv.optInt("byteStride", components * 4)
        val bb = ByteBuffer.wrap(buf).order(ByteOrder.LITTLE_ENDIAN)
        val result = FloatArray(count * components)
        for (i in 0 until count) {
            val base = offset + i * stride
            if (base + components * 4 > buf.size) break
            for (c in 0 until components) {
                result[i * components + c] = bb.getFloat(base + c * 4)
            }
        }
        return result
    }

    private fun readIndexAccessor(
        idx: Int,
        accessors: org.json.JSONArray,
        bufferViews: org.json.JSONArray,
        buffers: List<ByteArray>
    ): IntArray? {
        val acc = accessors.getJSONObject(idx)
        val viewIdx = acc.optInt("bufferView", -1)
        if (viewIdx < 0) return null
        val bv = bufferViews.getJSONObject(viewIdx)
        val buf = buffers.getOrNull(bv.optInt("buffer", 0)) ?: return null
        val offset = bv.optInt("byteOffset", 0) + acc.optInt("byteOffset", 0)
        val count = acc.getInt("count")
        val compType = acc.getInt("componentType")
        val bb = ByteBuffer.wrap(buf).order(ByteOrder.LITTLE_ENDIAN)
        val out = IntArray(count)
        for (i in 0 until count) {
            out[i] = when (compType) {
                5121 -> buf[offset + i].toInt() and 0xFF
                5123 -> bb.getShort(offset + i * 2).toInt() and 0xFFFF
                5125 -> bb.getInt(offset + i * 4)
                else -> i
            }
        }
        return out
    }

    fun write(scene: SceneDocument): ByteArray {
        val binStream = ByteArrayOutputStream()
        val bufferViews = org.json.JSONArray()
        val accessors = org.json.JSONArray()
        val meshes = org.json.JSONArray()
        val nodes = org.json.JSONArray()
        val materials = org.json.JSONArray()
        val rootChildren = org.json.JSONArray()

        fun align4() {
            val rem = binStream.size() % 4
            if (rem != 0) {
                repeat(4 - rem) { binStream.write(0) }
            }
        }

        fun appendFloats(arr: FloatArray, target: Int): Int {
            align4()
            val byteOffset = binStream.size()
            val bb = ByteBuffer.allocate(arr.size * 4).order(ByteOrder.LITTLE_ENDIAN)
            arr.forEach { bb.putFloat(it) }
            binStream.write(bb.array())
            val viewIndex = bufferViews.length()
            bufferViews.put(
                org.json.JSONObject()
                    .put("buffer", 0)
                    .put("byteOffset", byteOffset)
                    .put("byteLength", arr.size * 4)
                    .put("target", target)
            )
            return viewIndex
        }

        fun appendIndices(arr: IntArray): Int {
            align4()
            val byteOffset = binStream.size()
            val bb = ByteBuffer.allocate(arr.size * 4).order(ByteOrder.LITTLE_ENDIAN)
            arr.forEach { bb.putInt(it) }
            binStream.write(bb.array())
            val viewIndex = bufferViews.length()
            bufferViews.put(
                org.json.JSONObject()
                    .put("buffer", 0)
                    .put("byteOffset", byteOffset)
                    .put("byteLength", arr.size * 4)
                    .put("target", 34963)
            )
            return viewIndex
        }

        for ((idx, part) in scene.parts.withIndex()) {
            val posView = appendFloats(part.positions, 34962)
            val nrmView = appendFloats(part.normals, 34962)
            val uvView = appendFloats(part.uvs, 34962)
            val indView = appendIndices(part.indices)

            val minPos = floatArrayOf(Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE)
            val maxPos = floatArrayOf(-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE)
            var v = 0
            while (v + 2 < part.positions.size) {
                for (c in 0..2) {
                    val f = part.positions[v + c]
                    if (f < minPos[c]) minPos[c] = f
                    if (f > maxPos[c]) maxPos[c] = f
                }
                v += 3
            }

            val posAcc = accessors.length()
            accessors.put(
                org.json.JSONObject()
                    .put("bufferView", posView)
                    .put("componentType", 5126)
                    .put("count", part.vertexCount)
                    .put("type", "VEC3")
                    .put("min", org.json.JSONArray(minPos.toList()))
                    .put("max", org.json.JSONArray(maxPos.toList()))
            )
            val nrmAcc = accessors.length()
            accessors.put(
                org.json.JSONObject()
                    .put("bufferView", nrmView)
                    .put("componentType", 5126)
                    .put("count", part.vertexCount)
                    .put("type", "VEC3")
            )
            val uvAcc = accessors.length()
            accessors.put(
                org.json.JSONObject()
                    .put("bufferView", uvView)
                    .put("componentType", 5126)
                    .put("count", part.vertexCount)
                    .put("type", "VEC2")
            )
            val indAcc = accessors.length()
            accessors.put(
                org.json.JSONObject()
                    .put("bufferView", indView)
                    .put("componentType", 5125)
                    .put("count", part.indices.size)
                    .put("type", "SCALAR")
            )

            val argb = part.material.colorArgb
            val r = ((argb shr 16) and 0xFF) / 255f
            val g = ((argb shr 8) and 0xFF) / 255f
            val b = (argb and 0xFF) / 255f
            materials.put(
                org.json.JSONObject()
                    .put("name", "${part.name}_mat")
                    .put(
                        "pbrMetallicRoughness",
                        org.json.JSONObject()
                            .put("baseColorFactor", org.json.JSONArray(listOf(r, g, b, 1.0)))
                            .put("metallicFactor", part.material.metallic)
                            .put("roughnessFactor", part.material.roughness)
                    )
            )

            meshes.put(
                org.json.JSONObject()
                    .put("name", part.name)
                    .put(
                        "primitives",
                        org.json.JSONArray().put(
                            org.json.JSONObject()
                                .put(
                                    "attributes",
                                    org.json.JSONObject()
                                        .put("POSITION", posAcc)
                                        .put("NORMAL", nrmAcc)
                                        .put("TEXCOORD_0", uvAcc)
                                )
                                .put("indices", indAcc)
                                .put("material", idx)
                        )
                    )
            )

            nodes.put(
                org.json.JSONObject()
                    .put("name", part.name)
                    .put("mesh", idx)
                    .put("translation", org.json.JSONArray(listOf(part.position.x, part.position.y, part.position.z)))
                    .put("scale", org.json.JSONArray(listOf(part.scale.x, part.scale.y, part.scale.z)))
            )
            rootChildren.put(idx)
        }

        align4()
        val binBytes = binStream.toByteArray()
        val json = org.json.JSONObject()
            .put("asset", org.json.JSONObject().put("version", "2.0").put("generator", "ForgeMesh3D Android"))
            .put("scene", 0)
            .put("scenes", org.json.JSONArray().put(org.json.JSONObject().put("nodes", rootChildren)))
            .put("nodes", nodes)
            .put("meshes", meshes)
            .put("materials", materials)
            .put("accessors", accessors)
            .put("bufferViews", bufferViews)
            .put("buffers", org.json.JSONArray().put(org.json.JSONObject().put("byteLength", binBytes.size)))
            .toString()

        var jsonBytes = json.toByteArray(Charsets.UTF_8)
        val jsonPad = (4 - (jsonBytes.size % 4)) % 4
        if (jsonPad != 0) {
            jsonBytes = jsonBytes + ByteArray(jsonPad) { 0x20 }
        }

        val totalLen = 12 + 8 + jsonBytes.size + 8 + binBytes.size
        val out = ByteBuffer.allocate(totalLen).order(ByteOrder.LITTLE_ENDIAN)
        out.putInt(GLTF_MAGIC)
        out.putInt(2)
        out.putInt(totalLen)
        out.putInt(jsonBytes.size)
        out.putInt(CHUNK_JSON)
        out.put(jsonBytes)
        out.putInt(binBytes.size)
        out.putInt(CHUNK_BIN)
        out.put(binBytes)
        return out.array()
    }
}
