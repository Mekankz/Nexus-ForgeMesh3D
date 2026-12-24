package com.forgemesh.studio.model

import java.util.UUID

class MeshPart(
    val id: String = UUID.randomUUID().toString(),
    var name: String,
    var positions: FloatArray,
    var normals: FloatArray,
    var uvs: FloatArray,
    var indices: IntArray,
    var material: MaterialProps = MaterialProps(),
    var position: Vec3 = Vec3(),
    var rotationDeg: Vec3 = Vec3(),
    var scale: Vec3 = Vec3(1f, 1f, 1f),
    var boneId: String? = null,
    var dirtyGpu: Boolean = true
) {
    val vertexCount: Int get() = positions.size / 3
    val triangleCount: Int get() = indices.size / 3

    fun recalculateNormals() {
        val out = FloatArray(positions.size)
        var i = 0
        while (i + 2 < indices.size) {
            val i0 = indices[i] * 3
            val i1 = indices[i + 1] * 3
            val i2 = indices[i + 2] * 3
            if (i0 + 2 >= positions.size || i1 + 2 >= positions.size || i2 + 2 >= positions.size) {
                i += 3
                continue
            }
            val ax = positions[i1] - positions[i0]
            val ay = positions[i1 + 1] - positions[i0 + 1]
            val az = positions[i1 + 2] - positions[i0 + 2]
            val bx = positions[i2] - positions[i0]
            val by = positions[i2 + 1] - positions[i0 + 1]
            val bz = positions[i2 + 2] - positions[i0 + 2]

            val nx = ay * bz - az * by
            val ny = az * bx - ax * bz
            val nz = ax * by - ay * bx

            out[i0] += nx; out[i0 + 1] += ny; out[i0 + 2] += nz
            out[i1] += nx; out[i1 + 1] += ny; out[i1 + 2] += nz
            out[i2] += nx; out[i2 + 1] += ny; out[i2 + 2] += nz
            i += 3
        }
        var v = 0
        while (v + 2 < out.size) {
            val len = kotlin.math.sqrt(out[v] * out[v] + out[v + 1] * out[v + 1] + out[v + 2] * out[v + 2])
            if (len > 1e-6f) {
                out[v] /= len
                out[v + 1] /= len
                out[v + 2] /= len
            } else {
                out[v] = 0f; out[v + 1] = 1f; out[v + 2] = 0f
            }
            v += 3
        }
        normals = out
        dirtyGpu = true
    }
}

class BoneNode(
    val id: String = UUID.randomUUID().toString(),
    var name: String,
    var parentId: String? = null,
    var localPosition: Vec3 = Vec3(),
    var baseRotationDeg: Vec3 = Vec3(),
    var animOffsetDeg: Vec3 = Vec3(),
    var length: Float = 0.35f,
    var worldMatrix: FloatArray = Mat4.identity()
) {
    fun effectiveRotation(): Vec3 = baseRotationDeg + animOffsetDeg
}

data class AnimationTrack(
    val targetName: String,
    val axis: String,
    val amplitudeDeg: Float,
    val frequencyHz: Float,
    val phaseDeg: Float = 0f
)

class SceneDocument {
    val parts: MutableList<MeshPart> = mutableListOf()
    val bones: MutableList<BoneNode> = mutableListOf()
    val tracks: MutableList<AnimationTrack> = mutableListOf()
    var scriptText: String = DEFAULT_SCRIPT

    @Volatile
    var isPlaying: Boolean = true

    @Volatile
    var animTimeSec: Float = 0f

    fun updateSkeletonWorldMatrices() {
        val byId = bones.associateBy { it.id }
        val resolved = HashSet<String>()

        fun compute(bone: BoneNode): FloatArray {
            if (resolved.contains(bone.id)) return bone.worldMatrix
            val local = Mat4.fromTRS(bone.localPosition, bone.effectiveRotation(), Vec3(1f, 1f, 1f))
            val parent = bone.parentId?.let { byId[it] }
            bone.worldMatrix = if (parent != null) {
                Mat4.multiply(compute(parent), local)
            } else {
                local
            }
            resolved.add(bone.id)
            return bone.worldMatrix
        }

        for (b in bones) {
            compute(b)
        }
    }

    fun stepAnimation(dtSec: Float) {
        if (!isPlaying) {
            updateSkeletonWorldMatrices()
            return
        }
        animTimeSec += dtSec
        for (b in bones) {
            b.animOffsetDeg = Vec3(0f, 0f, 0f)
        }
        for (track in tracks) {
            val bone = bones.firstOrNull { it.name.equals(track.targetName, ignoreCase = true) }
                ?: continue
            val angle = Math.toRadians((track.phaseDeg.toDouble())).toFloat() +
                (2f * Math.PI.toFloat() * track.frequencyHz * animTimeSec)
            val delta = kotlin.math.sin(angle) * track.amplitudeDeg
            when (track.axis.lowercase()) {
                "x" -> bone.animOffsetDeg.x += delta
                "y" -> bone.animOffsetDeg.y += delta
                "z" -> bone.animOffsetDeg.z += delta
            }
        }
        updateSkeletonWorldMatrices()
    }

    companion object {
        const val DEFAULT_SCRIPT: String =
            "// Canli renk ve iskelet hareket betigi\n" +
            "color torso #3B5F8A\n" +
            "color head #D6C3B3\n" +
            "color left_arm #5176A3\n" +
            "color right_arm #5176A3\n" +
            "metallic torso 0.35\n" +
            "roughness head 0.48\n" +
            "animate spine z 4 0.45 0\n" +
            "animate head y 14 0.35 30\n" +
            "animate left_shoulder x 22 0.7 0\n" +
            "animate right_shoulder x 22 0.7 180\n" +
            "animate left_forearm x 14 0.7 90\n" +
            "animate right_forearm x 14 0.7 270\n"
    }
}
