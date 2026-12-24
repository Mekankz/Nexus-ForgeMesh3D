package com.forgemesh.studio.model

import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class Vec3(
    var x: Float = 0f,
    var y: Float = 0f,
    var z: Float = 0f
) {
    fun copyVec(): Vec3 = Vec3(x, y, z)
    operator fun plus(other: Vec3): Vec3 = Vec3(x + other.x, y + other.y, z + other.z)
    operator fun minus(other: Vec3): Vec3 = Vec3(x - other.x, y - other.y, z - other.z)
    operator fun times(s: Float): Vec3 = Vec3(x * s, y * s, z * s)

    fun length(): Float = sqrt(x * x + y * y + z * z)

    fun normalized(): Vec3 {
        val len = length()
        return if (len > 1e-6f) Vec3(x / len, y / len, z / len) else Vec3(0f, 1f, 0f)
    }

    fun cross(other: Vec3): Vec3 = Vec3(
        y * other.z - z * other.y,
        z * other.x - x * other.z,
        x * other.y - y * other.x
    )

    fun dot(other: Vec3): Float = x * other.x + y * other.y + z * other.z
}

data class Vec2(
    var u: Float = 0f,
    var v: Float = 0f
)

data class MaterialProps(
    var colorArgb: Int = 0xFF8AA4C8.toInt(),
    var metallic: Float = 0.2f,
    var roughness: Float = 0.55f,
    var textureId: Int? = null,
    var textureName: String? = null
)

object Mat4 {
    fun identity(): FloatArray = FloatArray(16).apply {
        this[0] = 1f
        this[5] = 1f
        this[10] = 1f
        this[15] = 1f
    }

    fun multiply(a: FloatArray, b: FloatArray): FloatArray {
        val out = FloatArray(16)
        for (col in 0..3) {
            for (row in 0..3) {
                var sum = 0f
                for (k in 0..3) {
                    sum += a[k * 4 + row] * b[col * 4 + k]
                }
                out[col * 4 + row] = sum
            }
        }
        return out
    }

    fun fromTRS(translation: Vec3, rotationDeg: Vec3, scale: Vec3): FloatArray {
        val rx = Math.toRadians(rotationDeg.x.toDouble()).toFloat()
        val ry = Math.toRadians(rotationDeg.y.toDouble()).toFloat()
        val rz = Math.toRadians(rotationDeg.z.toDouble()).toFloat()

        val cx = cos(rx); val sx = sin(rx)
        val cy = cos(ry); val sy = sin(ry)
        val cz = cos(rz); val sz = sin(rz)

        val r00 = cy * cz
        val r01 = cy * sz
        val r02 = -sy

        val r10 = sx * sy * cz - cx * sz
        val r11 = sx * sy * sz + cx * cz
        val r12 = sx * cy

        val r20 = cx * sy * cz + sx * sz
        val r21 = cx * sy * sz - sx * cz
        val r22 = cx * cy

        return floatArrayOf(
            r00 * scale.x, r01 * scale.x, r02 * scale.x, 0f,
            r10 * scale.y, r11 * scale.y, r12 * scale.y, 0f,
            r20 * scale.z, r21 * scale.z, r22 * scale.z, 0f,
            translation.x, translation.y, translation.z, 1f
        )
    }

    fun perspective(fovDeg: Float, aspect: Float, near: Float, far: Float): FloatArray {
        val f = (1.0 / Math.tan(Math.toRadians(fovDeg.toDouble()) * 0.5)).toFloat()
        val nf = 1f / (near - far)
        return floatArrayOf(
            f / aspect, 0f, 0f, 0f,
            0f, f, 0f, 0f,
            0f, 0f, (far + near) * nf, -1f,
            0f, 0f, (2f * far * near) * nf, 0f
        )
    }

    fun lookAt(eye: Vec3, center: Vec3, up: Vec3): FloatArray {
        val f = (center - eye).normalized()
        val s = f.cross(up).normalized()
        val u = s.cross(f)
        return floatArrayOf(
            s.x, u.x, -f.x, 0f,
            s.y, u.y, -f.y, 0f,
            s.z, u.z, -f.z, 0f,
            -s.dot(eye), -u.dot(eye), f.dot(eye), 1f
        )
    }

    fun transformPoint(m: FloatArray, p: Vec3): Vec3 {
        return Vec3(
            m[0] * p.x + m[4] * p.y + m[8] * p.z + m[12],
            m[1] * p.x + m[5] * p.y + m[9] * p.z + m[13],
            m[2] * p.x + m[6] * p.y + m[10] * p.z + m[14]
        )
    }
}
