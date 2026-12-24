package com.forgemesh.studio.model

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

object ProceduralGeometry {

    fun createEllipsoid(
        name: String,
        rx: Float,
        ry: Float,
        rz: Float,
        rings: Int = 24,
        segments: Int = 32,
        colorArgb: Int = 0xFF8AA4C8.toInt()
    ): MeshPart {
        val vCount = (rings + 1) * (segments + 1)
        val positions = FloatArray(vCount * 3)
        val normals = FloatArray(vCount * 3)
        val uvs = FloatArray(vCount * 2)
        val indices = IntArray(rings * segments * 6)

        var vp = 0
        var up = 0
        for (r in 0..rings) {
            val phi = PI.toFloat() * r / rings
            val sinPhi = sin(phi)
            val cosPhi = cos(phi)
            for (s in 0..segments) {
                val theta = (2.0 * PI).toFloat() * s / segments
                val sinTheta = sin(theta)
                val cosTheta = cos(theta)

                val nx = sinPhi * cosTheta
                val ny = cosPhi
                val nz = sinPhi * sinTheta

                positions[vp] = nx * rx
                positions[vp + 1] = ny * ry
                positions[vp + 2] = nz * rz

                val nLen = sqrt((nx / rx) * (nx / rx) + (ny / ry) * (ny / ry) + (nz / rz) * (nz / rz))
                normals[vp] = (nx / rx) / nLen
                normals[vp + 1] = (ny / ry) / nLen
                normals[vp + 2] = (nz / rz) / nLen

                uvs[up] = s.toFloat() / segments
                uvs[up + 1] = r.toFloat() / rings
                vp += 3
                up += 2
            }
        }

        var ip = 0
        for (r in 0 until rings) {
            for (s in 0 until segments) {
                val a = r * (segments + 1) + s
                val b = a + segments + 1
                indices[ip++] = a
                indices[ip++] = b
                indices[ip++] = a + 1

                indices[ip++] = b
                indices[ip++] = b + 1
                indices[ip++] = a + 1
            }
        }

        return MeshPart(
            name = name,
            positions = positions,
            normals = normals,
            uvs = uvs,
            indices = indices,
            material = MaterialProps(colorArgb = colorArgb)
        )
    }

    fun createCapsule(
        name: String,
        radius: Float,
        bodyHeight: Float,
        segments: Int = 28,
        hemiRings: Int = 10,
        colorArgb: Int = 0xFF5176A3.toInt()
    ): MeshPart {
        val totalRings = hemiRings * 2 + 1
        val vCount = (totalRings + 1) * (segments + 1)
        val positions = FloatArray(vCount * 3)
        val normals = FloatArray(vCount * 3)
        val uvs = FloatArray(vCount * 2)
        val indices = IntArray(totalRings * segments * 6)
        val halfH = bodyHeight * 0.5f

        var vp = 0
        var up = 0
        for (r in 0..totalRings) {
            val yCenter: Float
            val sinPhi: Float
            val cosPhi: Float
            when {
                r <= hemiRings -> {
                    val phi = (PI * 0.5).toFloat() * r / hemiRings
                    sinPhi = sin(phi)
                    cosPhi = cos(phi)
                    yCenter = halfH
                }
                else -> {
                    val lr = r - hemiRings - 1
                    val phi = (PI * 0.5).toFloat() + (PI * 0.5).toFloat() * lr / hemiRings
                    sinPhi = sin(phi)
                    cosPhi = cos(phi)
                    yCenter = -halfH
                }
            }
            for (s in 0..segments) {
                val theta = (2.0 * PI).toFloat() * s / segments
                val nx = sinPhi * cos(theta)
                val ny = cosPhi
                val nz = sinPhi * sin(theta)
                positions[vp] = nx * radius
                positions[vp + 1] = ny * radius + yCenter
                positions[vp + 2] = nz * radius
                normals[vp] = nx
                normals[vp + 1] = ny
                normals[vp + 2] = nz
                uvs[up] = s.toFloat() / segments
                uvs[up + 1] = r.toFloat() / totalRings
                vp += 3
                up += 2
            }
        }

        var ip = 0
        for (r in 0 until totalRings) {
            for (s in 0 until segments) {
                val a = r * (segments + 1) + s
                val b = a + segments + 1
                indices[ip++] = a
                indices[ip++] = b
                indices[ip++] = a + 1
                indices[ip++] = b
                indices[ip++] = b + 1
                indices[ip++] = a + 1
            }
        }

        return MeshPart(
            name = name,
            positions = positions,
            normals = normals,
            uvs = uvs,
            indices = indices,
            material = MaterialProps(colorArgb = colorArgb)
        )
    }

    fun createLathedProfile(
        name: String,
        profile: List<Pair<Float, Float>>,
        segments: Int = 32,
        colorArgb: Int = 0xFF3B5F8A.toInt()
    ): MeshPart {
        val rings = profile.size - 1
        val vCount = (rings + 1) * (segments + 1)
        val positions = FloatArray(vCount * 3)
        val normals = FloatArray(vCount * 3)
        val uvs = FloatArray(vCount * 2)
        val indices = IntArray(rings * segments * 6)

        var vp = 0
        var up = 0
        for (r in 0..rings) {
            val (rad, y) = profile[r]
            for (s in 0..segments) {
                val theta = (2.0 * PI).toFloat() * s / segments
                val c = cos(theta)
                val sn = sin(theta)
                positions[vp] = rad * c
                positions[vp + 1] = y
                positions[vp + 2] = rad * sn
                normals[vp] = c
                normals[vp + 1] = 0f
                normals[vp + 2] = sn
                uvs[up] = s.toFloat() / segments
                uvs[up + 1] = r.toFloat() / rings
                vp += 3
                up += 2
            }
        }

        var ip = 0
        for (r in 0 until rings) {
            for (s in 0 until segments) {
                val a = r * (segments + 1) + s
                val b = a + segments + 1
                indices[ip++] = a
                indices[ip++] = b
                indices[ip++] = a + 1
                indices[ip++] = b
                indices[ip++] = b + 1
                indices[ip++] = a + 1
            }
        }

        return MeshPart(
            name = name,
            positions = positions,
            normals = normals,
            uvs = uvs,
            indices = indices,
            material = MaterialProps(colorArgb = colorArgb)
        ).apply { recalculateNormals() }
    }

    fun createTorus(
        name: String,
        majorRadius: Float,
        minorRadius: Float,
        majorSegments: Int = 36,
        minorSegments: Int = 18,
        colorArgb: Int = 0xFF64748B.toInt()
    ): MeshPart {
        val vCount = (majorSegments + 1) * (minorSegments + 1)
        val positions = FloatArray(vCount * 3)
        val normals = FloatArray(vCount * 3)
        val uvs = FloatArray(vCount * 2)
        val indices = IntArray(majorSegments * minorSegments * 6)

        var vp = 0
        var up = 0
        for (i in 0..majorSegments) {
            val u = (2.0 * PI).toFloat() * i / majorSegments
            val cu = cos(u); val su = sin(u)
            for (j in 0..minorSegments) {
                val v = (2.0 * PI).toFloat() * j / minorSegments
                val cv = cos(v); val sv = sin(v)
                val x = (majorRadius + minorRadius * cv) * cu
                val y = minorRadius * sv
                val z = (majorRadius + minorRadius * cv) * su
                positions[vp] = x; positions[vp + 1] = y; positions[vp + 2] = z
                normals[vp] = cv * cu; normals[vp + 1] = sv; normals[vp + 2] = cv * su
                uvs[up] = i.toFloat() / majorSegments
                uvs[up + 1] = j.toFloat() / minorSegments
                vp += 3; up += 2
            }
        }
        var ip = 0
        for (i in 0 until majorSegments) {
            for (j in 0 until minorSegments) {
                val a = i * (minorSegments + 1) + j
                val b = a + minorSegments + 1
                indices[ip++] = a; indices[ip++] = b; indices[ip++] = a + 1
                indices[ip++] = b; indices[ip++] = b + 1; indices[ip++] = a + 1
            }
        }
        return MeshPart(
            name = name,
            positions = positions,
            normals = normals,
            uvs = uvs,
            indices = indices,
            material = MaterialProps(colorArgb = colorArgb)
        )
    }

    fun buildArticulatedSculptedFigure(scene: SceneDocument) {
        scene.parts.clear()
        scene.bones.clear()

        val root = BoneNode(name = "root", parentId = null, localPosition = Vec3(0f, -0.25f, 0f), length = 0.25f)
        val spine = BoneNode(name = "spine", parentId = root.id, localPosition = Vec3(0f, 0.35f, 0f), length = 0.55f)
        val headBone = BoneNode(name = "head", parentId = spine.id, localPosition = Vec3(0f, 0.65f, 0f), length = 0.35f)
        val leftShoulder = BoneNode(name = "left_shoulder", parentId = spine.id, localPosition = Vec3(-0.34f, 0.42f, 0f), length = 0.32f)
        val leftForearm = BoneNode(name = "left_forearm", parentId = leftShoulder.id, localPosition = Vec3(-0.08f, -0.34f, 0f), length = 0.30f)
        val rightShoulder = BoneNode(name = "right_shoulder", parentId = spine.id, localPosition = Vec3(0.34f, 0.42f, 0f), length = 0.32f)
        val rightForearm = BoneNode(name = "right_forearm", parentId = rightShoulder.id, localPosition = Vec3(0.08f, -0.34f, 0f), length = 0.30f)
        val leftHip = BoneNode(name = "left_hip", parentId = root.id, localPosition = Vec3(-0.16f, 0.12f, 0f), length = 0.48f)
        val rightHip = BoneNode(name = "right_hip", parentId = root.id, localPosition = Vec3(0.16f, 0.12f, 0f), length = 0.48f)

        scene.bones.addAll(
            listOf(root, spine, headBone, leftShoulder, leftForearm, rightShoulder, rightForearm, leftHip, rightHip)
        )

        val torsoProfile = listOf(
            0.02f to -0.18f,
            0.16f to -0.10f,
            0.19f to 0.04f,
            0.22f to 0.22f,
            0.28f to 0.38f,
            0.24f to 0.48f,
            0.10f to 0.56f,
            0.02f to 0.59f
        )

        val torso = createLathedProfile("torso", torsoProfile, segments = 36, colorArgb = 0xFF3B5F8A.toInt()).apply {
            boneId = spine.id
            material.metallic = 0.32f
            material.roughness = 0.45f
        }

        val head = createEllipsoid("head", rx = 0.17f, ry = 0.22f, rz = 0.19f, rings = 26, segments = 32, colorArgb = 0xFFD6C3B3.toInt()).apply {
            boneId = headBone.id
            position = Vec3(0f, 0.14f, 0f)
            material.roughness = 0.52f
        }

        val collar = createTorus("collar", majorRadius = 0.17f, minorRadius = 0.032f, colorArgb = 0xFF475569.toInt()).apply {
            boneId = spine.id
            position = Vec3(0f, 0.51f, 0f)
            material.metallic = 0.7f
            material.roughness = 0.3f
        }

        val lUpperArm = createCapsule("left_arm", radius = 0.068f, bodyHeight = 0.24f, colorArgb = 0xFF5176A3.toInt()).apply {
            boneId = leftShoulder.id
            position = Vec3(-0.04f, -0.17f, 0f)
        }
        val lFore = createCapsule("left_forearm", radius = 0.056f, bodyHeight = 0.24f, colorArgb = 0xFFD6C3B3.toInt()).apply {
            boneId = leftForearm.id
            position = Vec3(-0.02f, -0.16f, 0f)
        }

        val rUpperArm = createCapsule("right_arm", radius = 0.068f, bodyHeight = 0.24f, colorArgb = 0xFF5176A3.toInt()).apply {
            boneId = rightShoulder.id
            position = Vec3(0.04f, -0.17f, 0f)
        }
        val rFore = createCapsule("right_forearm", radius = 0.056f, bodyHeight = 0.24f, colorArgb = 0xFFD6C3B3.toInt()).apply {
            boneId = rightForearm.id
            position = Vec3(0.02f, -0.16f, 0f)
        }

        val lLeg = createCapsule("left_leg", radius = 0.085f, bodyHeight = 0.44f, colorArgb = 0xFF283548.toInt()).apply {
            boneId = leftHip.id
            position = Vec3(0f, -0.30f, 0f)
        }
        val rLeg = createCapsule("right_leg", radius = 0.085f, bodyHeight = 0.44f, colorArgb = 0xFF283548.toInt()).apply {
            boneId = rightHip.id
            position = Vec3(0f, -0.30f, 0f)
        }

        val baseDisc = createLathedProfile(
            "pedestal",
            listOf(0.02f to -0.06f, 0.56f to -0.06f, 0.58f to -0.02f, 0.52f to 0.0f, 0.02f to 0.0f),
            segments = 48,
            colorArgb = 0xFF1F2633.toInt()
        ).apply {
            position = Vec3(0f, -0.72f, 0f)
            material.metallic = 0.45f
            material.roughness = 0.35f
        }

        scene.parts.addAll(listOf(torso, head, collar, lUpperArm, lFore, rUpperArm, rFore, lLeg, rLeg, baseDisc))
        scene.updateSkeletonWorldMatrices()
    }
}
