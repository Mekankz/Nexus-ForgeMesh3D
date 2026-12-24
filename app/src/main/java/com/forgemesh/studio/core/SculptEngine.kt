package com.forgemesh.studio.core

import com.forgemesh.studio.model.MeshPart
import com.forgemesh.studio.model.Vec3
import kotlin.math.exp

enum class SculptBrush {
    INFLATE,
    SMOOTH,
    PINCH,
    TWIST,
    NOISE
}

object SculptEngine {

    fun applyBrush(
        part: MeshPart,
        brush: SculptBrush,
        strength: Float,
        center: Vec3 = Vec3(0f, 0f, 0f),
        radius: Float = 0.85f
    ) {
        val pos = part.positions
        val nrm = part.normals
        val r2 = radius * radius

        when (brush) {
            SculptBrush.INFLATE -> {
                var i = 0
                while (i + 2 < pos.size) {
                    val dx = pos[i] - center.x
                    val dy = pos[i + 1] - center.y
                    val dz = pos[i + 2] - center.z
                    val d2 = dx * dx + dy * dy + dz * dz
                    if (d2 <= r2) {
                        val w = exp(-d2 / (r2 * 0.45f)) * strength * 0.04f
                        pos[i] += nrm[i] * w
                        pos[i + 1] += nrm[i + 1] * w
                        pos[i + 2] += nrm[i + 2] * w
                    }
                    i += 3
                }
            }
            SculptBrush.PINCH -> {
                var i = 0
                while (i + 2 < pos.size) {
                    val dx = pos[i] - center.x
                    val dy = pos[i + 1] - center.y
                    val dz = pos[i + 2] - center.z
                    val d2 = dx * dx + dy * dy + dz * dz
                    if (d2 <= r2) {
                        val w = exp(-d2 / (r2 * 0.5f)) * strength * 0.08f
                        pos[i] -= dx * w
                        pos[i + 1] -= dy * w
                        pos[i + 2] -= dz * w
                    }
                    i += 3
                }
            }
            SculptBrush.SMOOTH -> {
                val copy = pos.clone()
                val counts = IntArray(part.vertexCount)
                val sum = FloatArray(pos.size)
                var k = 0
                while (k + 2 < part.indices.size) {
                    val a = part.indices[k]
                    val b = part.indices[k + 1]
                    val c = part.indices[k + 2]
                    accumulateEdge(sum, counts, copy, a, b)
                    accumulateEdge(sum, counts, copy, b, c)
                    accumulateEdge(sum, counts, copy, c, a)
                    k += 3
                }
                val factor = (strength * 0.45f).coerceIn(0f, 0.85f)
                for (v in 0 until part.vertexCount) {
                    if (counts[v] > 0) {
                        val o = v * 3
                        val ax = sum[o] / counts[v]
                        val ay = sum[o + 1] / counts[v]
                        val az = sum[o + 2] / counts[v]
                        pos[o] = copy[o] + (ax - copy[o]) * factor
                        pos[o + 1] = copy[o + 1] + (ay - copy[o + 1]) * factor
                        pos[o + 2] = copy[o + 2] + (az - copy[o + 2]) * factor
                    }
                }
            }
            SculptBrush.TWIST -> {
                var i = 0
                while (i + 2 < pos.size) {
                    val x = pos[i]
                    val y = pos[i + 1]
                    val z = pos[i + 2]
                    val angle = y * strength * 0.35f
                    val c = kotlin.math.cos(angle)
                    val s = kotlin.math.sin(angle)
                    pos[i] = x * c - z * s
                    pos[i + 2] = x * s + z * c
                    i += 3
                }
            }
            SculptBrush.NOISE -> {
                var i = 0
                while (i + 2 < pos.size) {
                    val phase = pos[i] * 9.3f + pos[i + 1] * 13.7f + pos[i + 2] * 7.1f
                    val amt = kotlin.math.sin(phase) * strength * 0.015f
                    pos[i] += nrm[i] * amt
                    pos[i + 1] += nrm[i + 1] * amt
                    pos[i + 2] += nrm[i + 2] * amt
                    i += 3
                }
            }
        }
        part.recalculateNormals()
    }

    private fun accumulateEdge(sum: FloatArray, counts: IntArray, src: FloatArray, a: Int, b: Int) {
        if (a * 3 + 2 >= src.size || b * 3 + 2 >= src.size) return
        val ao = a * 3
        val bo = b * 3
        sum[ao] += src[bo]; sum[ao + 1] += src[bo + 1]; sum[ao + 2] += src[bo + 2]
        counts[a]++
        sum[bo] += src[ao]; sum[bo + 1] += src[ao + 1]; sum[bo + 2] += src[ao + 2]
        counts[b]++
    }
}
