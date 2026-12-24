package com.forgemesh.studio.core

import android.graphics.Color
import com.forgemesh.studio.model.AnimationTrack
import com.forgemesh.studio.model.SceneDocument
import com.forgemesh.studio.model.Vec3

object ScriptEngine {

    data class ExecutionReport(
        val appliedCount: Int,
        val errors: List<String>
    )

    fun execute(scene: SceneDocument, script: String): ExecutionReport {
        val errors = mutableListOf<String>()
        val newTracks = mutableListOf<AnimationTrack>()
        var applied = 0
        var clearedAnim = false

        val lines = script.lines()
        for ((index, rawLine) in lines.withIndex()) {
            val line = rawLine.substringBefore("//").trim()
            if (line.isEmpty()) continue
            val tokens = line.split(Regex("\\s+"))
            val cmd = tokens[0].lowercase()
            val lineNo = index + 1

            try {
                when (cmd) {
                    "color" -> {
                        require(tokens.size >= 3) { "color <parca|all> #RRGGBB" }
                        val target = tokens[1]
                        val argb = Color.parseColor(tokens[2])
                        val matched = findParts(scene, target)
                        require(matched.isNotEmpty()) { "Parca bulunamadi: $target" }
                        matched.forEach { it.material.colorArgb = argb }
                        applied++
                    }
                    "metallic" -> {
                        require(tokens.size >= 3) { "metallic <parca|all> <0..1>" }
                        val value = tokens[2].toFloat().coerceIn(0f, 1f)
                        findParts(scene, tokens[1]).forEach { it.material.metallic = value }
                        applied++
                    }
                    "roughness" -> {
                        require(tokens.size >= 3) { "roughness <parca|all> <0..1>" }
                        val value = tokens[2].toFloat().coerceIn(0.05f, 1f)
                        findParts(scene, tokens[1]).forEach { it.material.roughness = value }
                        applied++
                    }
                    "move" -> {
                        require(tokens.size >= 5) { "move <parca|kemik> x y z" }
                        val v = Vec3(tokens[2].toFloat(), tokens[3].toFloat(), tokens[4].toFloat())
                        val bone = scene.bones.firstOrNull { it.name.equals(tokens[1], true) }
                        if (bone != null) {
                            bone.localPosition = v
                            applied++
                        } else {
                            val parts = findParts(scene, tokens[1])
                            require(parts.isNotEmpty()) { "Hedef bulunamadi: ${tokens[1]}" }
                            parts.forEach { it.position = v }
                            applied++
                        }
                    }
                    "rotate" -> {
                        require(tokens.size >= 5) { "rotate <parca|kemik> rx ry rz" }
                        val r = Vec3(tokens[2].toFloat(), tokens[3].toFloat(), tokens[4].toFloat())
                        val bone = scene.bones.firstOrNull { it.name.equals(tokens[1], true) }
                        if (bone != null) {
                            bone.baseRotationDeg = r
                            applied++
                        } else {
                            val parts = findParts(scene, tokens[1])
                            require(parts.isNotEmpty()) { "Hedef bulunamadi: ${tokens[1]}" }
                            parts.forEach { it.rotationDeg = r }
                            applied++
                        }
                    }
                    "scale" -> {
                        require(tokens.size >= 3) { "scale <parca|all> s" }
                        val s = tokens[2].toFloat().coerceIn(0.1f, 5f)
                        findParts(scene, tokens[1]).forEach { it.scale = Vec3(s, s, s) }
                        applied++
                    }
                    "animate" -> {
                        require(tokens.size >= 5) { "animate <kemik> <x|y|z> <aci> <frekans> [faz]" }
                        val phase = if (tokens.size >= 6) tokens[5].toFloat() else 0f
                        newTracks.add(
                            AnimationTrack(
                                targetName = tokens[1],
                                axis = tokens[2].lowercase(),
                                amplitudeDeg = tokens[3].toFloat(),
                                frequencyHz = tokens[4].toFloat(),
                                phaseDeg = phase
                            )
                        )
                        applied++
                    }
                    "sculpt" -> {
                        require(tokens.size >= 4) { "sculpt <parca> <inflate|smooth|pinch|twist|noise> <siddet>" }
                        val brush = SculptBrush.valueOf(tokens[2].uppercase())
                        val strength = tokens[3].toFloat().coerceIn(-3f, 3f)
                        findParts(scene, tokens[1]).forEach {
                            SculptEngine.applyBrush(it, brush, strength)
                        }
                        applied++
                    }
                    "clear_anim" -> {
                        clearedAnim = true
                        newTracks.clear()
                        applied++
                    }
                    else -> errors.add("Satir $lineNo: Bilinmeyen komut '$cmd'")
                }
            } catch (ex: Exception) {
                errors.add("Satir $lineNo: ${ex.message}")
            }
        }

        if (clearedAnim || newTracks.isNotEmpty()) {
            scene.tracks.clear()
            scene.tracks.addAll(newTracks)
        }
        scene.scriptText = script
        scene.updateSkeletonWorldMatrices()
        return ExecutionReport(appliedCount = applied, errors = errors)
    }

    private fun findParts(scene: SceneDocument, target: String) =
        if (target.equals("all", ignoreCase = true)) scene.parts
        else scene.parts.filter { it.name.equals(target, ignoreCase = true) }
}
