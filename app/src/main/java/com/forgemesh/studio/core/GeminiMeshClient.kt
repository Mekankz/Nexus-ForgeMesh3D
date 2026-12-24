package com.forgemesh.studio.core

import android.graphics.Color
import com.forgemesh.studio.model.AnimationTrack
import com.forgemesh.studio.model.BoneNode
import com.forgemesh.studio.model.MeshPart
import com.forgemesh.studio.model.ProceduralGeometry
import com.forgemesh.studio.model.SceneDocument
import com.forgemesh.studio.model.Vec3
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

object GeminiMeshClient {

    sealed class Result {
        data class Success(val message: String, val generatedScript: String) : Result()
        data class Failure(val error: String) : Result()
    }

    suspend fun generateSceneFromPrompt(
        apiKey: String,
        prompt: String,
        scene: SceneDocument
    ): Result = withContext(Dispatchers.IO) {
        if (!GeminiConfig.isConfigured(apiKey)) {
            return@withContext Result.Failure(
                "Gemini API anahtari ayarlanmadi. GeminiConfig.kt icindeki GEMINI_API_KEY satirina veya Ayarlar menusune ucretsiz anahtarinizi girin."
            )
        }

        val systemInstruction = """
            Sen profesyonel bir 3D karakter, mesh ve iskelet animasyon motorusun.
            Asla basit kare/kup kullanma; yalnizca organik veya endustriyel sekiller uret:
            - "ellipsoid": params [rx, ry, rz]
            - "capsule": params [radius, bodyHeight]
            - "torus": params [majorRadius, minorRadius]
            - "lathe": params [[r0,y0], [r1,y1], ...]
            Sadece gecerli JSON dondur (markdown ``` ekleme). Sema:
            {
              "bones": [{"name":"root","parent":null,"pos":[0,0,0],"len":0.3}],
              "parts": [{"name":"body","shape":"lathe","bone":"root","color":"#3B5F8A","metallic":0.3,"roughness":0.45,"pos":[0,0,0],"rot":[0,0,0],"params":[[0.02,-0.2],[0.2,0.0],[0.15,0.4],[0.02,0.5]]}],
              "animations": [{"bone":"root","axis":"y","amp":15,"freq":0.6,"phase":0}],
              "script": "color body #3B5F8A"
            }
        """.trimIndent()

        val requestBody = JSONObject().apply {
            put(
                "contents",
                JSONArray().put(
                    JSONObject().apply {
                        put("role", "user")
                        put(
                            "parts",
                            JSONArray().put(
                                JSONObject().put("text", "$systemInstruction\n\nKullanici istegi: $prompt")
                            )
                        )
                    }
                )
            )
            put(
                "generationConfig",
                JSONObject().apply {
                    put("temperature", 0.4)
                    put("responseMimeType", "application/json")
                }
            )
        }

        val url = URL("${GeminiConfig.ENDPOINT_BASE}/${GeminiConfig.MODEL_NAME}:generateContent?key=$apiKey")
        var conn: HttpURLConnection? = null
        try {
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 20000
                readTimeout = 30000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            }

            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(requestBody.toString())
                writer.flush()
            }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val rawResponse = BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }

            if (code !in 200..299) {
                return@withContext Result.Failure("Gemini HTTP $code: ${rawResponse.take(240)}")
            }

            val rootJson = JSONObject(rawResponse)
            val text = rootJson
                .getJSONArray("candidates")
                .getJSONObject(0)
                .getJSONObject("content")
                .getJSONArray("parts")
                .getJSONObject(0)
                .getString("text")

            val cleanJson = text.trim()
                .removePrefix("```json")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()

            val spec = JSONObject(cleanJson)
            applySceneSpec(spec, scene)
            val outScript = spec.optString("script", SceneDocument.DEFAULT_SCRIPT)
            Result.Success(
                message = "AI sahnesi olusturuldu: ${scene.parts.size} mesh parcasi, ${scene.bones.size} kemik.",
                generatedScript = outScript
            )
        } catch (ex: Exception) {
            Result.Failure("Gemini islem hatasi: ${ex.message}")
        } finally {
            conn?.disconnect()
        }
    }

    private fun applySceneSpec(spec: JSONObject, scene: SceneDocument) {
        val newBones = mutableListOf<BoneNode>()
        val nameToId = mutableMapOf<String, String>()
        val boneArr = spec.optJSONArray("bones") ?: JSONArray()

        for (i in 0 until boneArr.length()) {
            val b = boneArr.getJSONObject(i)
            val bName = b.optString("name", "bone_$i")
            val posArr = b.optJSONArray("pos")
            val pos = if (posArr != null && posArr.length() >= 3) {
                Vec3(posArr.getDouble(0).toFloat(), posArr.getDouble(1).toFloat(), posArr.getDouble(2).toFloat())
            } else Vec3()
            val node = BoneNode(
                name = bName,
                parentId = null,
                localPosition = pos,
                length = b.optDouble("len", 0.3).toFloat()
            )
            nameToId[bName] = node.id
            newBones.add(node)
        }

        for (i in 0 until boneArr.length()) {
            val parentName = boneArr.getJSONObject(i).optString("parent", "")
            if (parentName.isNotBlank() && parentName != "null") {
                newBones[i].parentId = nameToId[parentName]
            }
        }

        val newParts = mutableListOf<MeshPart>()
        val partsArr = spec.optJSONArray("parts") ?: JSONArray()
        for (i in 0 until partsArr.length()) {
            val p = partsArr.getJSONObject(i)
            val name = p.optString("name", "part_$i")
            val shape = p.optString("shape", "ellipsoid").lowercase()
            val colorStr = p.optString("color", "#6489B8")
            val color = try { Color.parseColor(colorStr) } catch (_: Exception) { 0xFF6489B8.toInt() }
            val params = p.optJSONArray("params")

            val mesh = when (shape) {
                "capsule" -> {
                    val rad = params?.optDouble(0, 0.08)?.toFloat() ?: 0.08f
                    val h = params?.optDouble(1, 0.3)?.toFloat() ?: 0.3f
                    ProceduralGeometry.createCapsule(name, rad.coerceIn(0.02f, 0.8f), h.coerceIn(0.05f, 1.5f), colorArgb = color)
                }
                "torus" -> {
                    val maj = params?.optDouble(0, 0.25)?.toFloat() ?: 0.25f
                    val min = params?.optDouble(1, 0.06)?.toFloat() ?: 0.06f
                    ProceduralGeometry.createTorus(name, maj.coerceIn(0.05f, 1.2f), min.coerceIn(0.01f, 0.4f), colorArgb = color)
                }
                "lathe" -> {
                    val prof = mutableListOf<Pair<Float, Float>>()
                    if (params != null && params.length() >= 2) {
                        for (k in 0 until params.length()) {
                            val pt = params.optJSONArray(k)
                            if (pt != null && pt.length() >= 2) {
                                prof.add(pt.getDouble(0).toFloat().coerceAtLeast(0.01f) to pt.getDouble(1).toFloat())
                            }
                        }
                    }
                    if (prof.size < 2) {
                        prof.addAll(listOf(0.02f to -0.2f, 0.2f to 0f, 0.14f to 0.3f, 0.02f to 0.4f))
                    }
                    ProceduralGeometry.createLathedProfile(name, prof, colorArgb = color)
                }
                else -> {
                    val rx = params?.optDouble(0, 0.2)?.toFloat() ?: 0.2f
                    val ry = params?.optDouble(1, 0.22)?.toFloat() ?: 0.22f
                    val rz = params?.optDouble(2, 0.2)?.toFloat() ?: 0.2f
                    ProceduralGeometry.createEllipsoid(name, rx.coerceIn(0.03f, 1.2f), ry.coerceIn(0.03f, 1.2f), rz.coerceIn(0.03f, 1.2f), colorArgb = color)
                }
            }

            p.optJSONArray("pos")?.let {
                if (it.length() >= 3) mesh.position = Vec3(it.getDouble(0).toFloat(), it.getDouble(1).toFloat(), it.getDouble(2).toFloat())
            }
            p.optJSONArray("rot")?.let {
                if (it.length() >= 3) mesh.rotationDeg = Vec3(it.getDouble(0).toFloat(), it.getDouble(1).toFloat(), it.getDouble(2).toFloat())
            }
            mesh.material.metallic = p.optDouble("metallic", 0.25).toFloat().coerceIn(0f, 1f)
            mesh.material.roughness = p.optDouble("roughness", 0.5).toFloat().coerceIn(0.05f, 1f)
            val bRef = p.optString("bone", "")
            if (bRef.isNotBlank()) mesh.boneId = nameToId[bRef]
            newParts.add(mesh)
        }

        val newTracks = mutableListOf<AnimationTrack>()
        val animArr = spec.optJSONArray("animations") ?: JSONArray()
        for (i in 0 until animArr.length()) {
            val a = animArr.getJSONObject(i)
            newTracks.add(
                AnimationTrack(
                    targetName = a.optString("bone", "root"),
                    axis = a.optString("axis", "y"),
                    amplitudeDeg = a.optDouble("amp", 10.0).toFloat(),
                    frequencyHz = a.optDouble("freq", 0.5).toFloat(),
                    phaseDeg = a.optDouble("phase", 0.0).toFloat()
                )
            )
        }

        if (newParts.isNotEmpty()) {
            scene.parts.clear()
            scene.parts.addAll(newParts)
            scene.bones.clear()
            scene.bones.addAll(newBones)
            scene.tracks.clear()
            scene.tracks.addAll(newTracks)
            scene.updateSkeletonWorldMatrices()
        }
    }
}
