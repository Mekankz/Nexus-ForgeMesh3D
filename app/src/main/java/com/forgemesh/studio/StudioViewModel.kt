package com.forgemesh.studio

import android.app.Application
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.forgemesh.studio.core.GeminiConfig
import com.forgemesh.studio.core.GeminiMeshClient
import com.forgemesh.studio.core.ScriptEngine
import com.forgemesh.studio.core.SculptBrush
import com.forgemesh.studio.core.SculptEngine
import com.forgemesh.studio.io.PluginRegistry
import com.forgemesh.studio.model.BoneNode
import com.forgemesh.studio.model.ProceduralGeometry
import com.forgemesh.studio.model.SceneDocument
import com.forgemesh.studio.model.Vec3
import com.forgemesh.studio.render.StudioRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class StudioTab(val label: String) {
    AI("AI"),
    SCULPT("Sculpt"),
    RIG("Iskelet"),
    CODE("Kod"),
    PALETTE("Palet"),
    FILES("Dosya")
}

data class StudioUiState(
    val activeTab: StudioTab = StudioTab.AI,
    val statusLine: String = "Hazir - Artikule heykelsi model yuklendi.",
    val isBusy: Boolean = false,
    val isPlaying: Boolean = true,
    val showSkeleton: Boolean = true,
    val showGrid: Boolean = true,
    val wireframe: Boolean = false,
    val partNames: List<String> = emptyList(),
    val boneNames: List<String> = emptyList(),
    val selectedPartName: String = "",
    val selectedBoneName: String = "",
    val scriptText: String = SceneDocument.DEFAULT_SCRIPT,
    val apiKeyInput: String = "",
    val boneRotX: Float = 0f,
    val boneRotY: Float = 0f,
    val boneRotZ: Float = 0f
)

class StudioViewModel(application: Application) : AndroidViewModel(application) {

    val scene = SceneDocument()
    val renderer = StudioRenderer(scene)

    private val _ui = MutableStateFlow(StudioUiState())
    val ui: StateFlow<StudioUiState> = _ui.asStateFlow()

    init {
        ProceduralGeometry.buildArticulatedSculptedFigure(scene)
        ScriptEngine.execute(scene, SceneDocument.DEFAULT_SCRIPT)
        syncLists("Hazir - ${scene.parts.size} organik parca, ${scene.bones.size} kemik.")
        _ui.value = _ui.value.copy(apiKeyInput = GeminiConfig.resolveApiKey(application))
    }

    private fun syncLists(status: String? = null) {
        val parts = scene.parts.map { it.name }
        val bones = scene.bones.map { it.name }
        val selPart = _ui.value.selectedPartName.takeIf { it in parts } ?: parts.firstOrNull().orEmpty()
        val selBone = _ui.value.selectedBoneName.takeIf { it in bones } ?: bones.firstOrNull().orEmpty()
        renderer.selectedPartId = scene.parts.firstOrNull { it.name == selPart }?.id
        val boneObj = scene.bones.firstOrNull { it.name == selBone }
        _ui.value = _ui.value.copy(
            partNames = parts,
            boneNames = bones,
            selectedPartName = selPart,
            selectedBoneName = selBone,
            boneRotX = boneObj?.baseRotationDeg?.x ?: 0f,
            boneRotY = boneObj?.baseRotationDeg?.y ?: 0f,
            boneRotZ = boneObj?.baseRotationDeg?.z ?: 0f,
            statusLine = status ?: _ui.value.statusLine
        )
    }

    fun selectTab(tab: StudioTab) {
        _ui.value = _ui.value.copy(activeTab = tab)
    }

    fun selectPart(name: String) {
        renderer.selectedPartId = scene.parts.firstOrNull { it.name == name }?.id
        _ui.value = _ui.value.copy(selectedPartName = name, statusLine = "Secili parca: $name")
    }

    fun selectBone(name: String) {
        val bone = scene.bones.firstOrNull { it.name == name } ?: return
        _ui.value = _ui.value.copy(
            selectedBoneName = name,
            boneRotX = bone.baseRotationDeg.x,
            boneRotY = bone.baseRotationDeg.y,
            boneRotZ = bone.baseRotationDeg.z,
            statusLine = "Secili kemik: $name"
        )
    }

    fun updateBoneRotation(x: Float, y: Float, z: Float) {
        val bone = scene.bones.firstOrNull { it.name == _ui.value.selectedBoneName } ?: return
        bone.baseRotationDeg = Vec3(x, y, z)
        scene.updateSkeletonWorldMatrices()
        _ui.value = _ui.value.copy(boneRotX = x, boneRotY = y, boneRotZ = z)
    }

    fun addChildBone(newName: String) {
        val clean = newName.trim().ifEmpty { "bone_${scene.bones.size + 1}" }
        val parent = scene.bones.firstOrNull { it.name == _ui.value.selectedBoneName }
        val node = BoneNode(
            name = clean,
            parentId = parent?.id,
            localPosition = Vec3(0f, 0.25f, 0f),
            length = 0.28f
        )
        scene.bones.add(node)
        scene.updateSkeletonWorldMatrices()
        syncLists("Yeni kemik eklendi: $clean")
    }

    fun applySculpt(brush: SculptBrush, strength: Float) {
        val part = scene.parts.firstOrNull { it.name == _ui.value.selectedPartName } ?: return
        SculptEngine.applyBrush(part, brush, strength)
        _ui.value = _ui.value.copy(statusLine = "${part.name} uzerinde ${brush.name} uygulandi.")
    }

    fun setPartColor(argb: Int) {
        val part = scene.parts.firstOrNull { it.name == _ui.value.selectedPartName } ?: return
        part.material.colorArgb = argb
        _ui.value = _ui.value.copy(statusLine = "${part.name} rengi guncellendi.")
    }

    fun togglePlayback() {
        val next = !_ui.value.isPlaying
        scene.isPlaying = next
        _ui.value = _ui.value.copy(isPlaying = next)
    }

    fun toggleSkeleton() {
        val next = !_ui.value.showSkeleton
        renderer.showSkeleton = next
        _ui.value = _ui.value.copy(showSkeleton = next)
    }

    fun toggleGrid() {
        val next = !_ui.value.showGrid
        renderer.showGrid = next
        _ui.value = _ui.value.copy(showGrid = next)
    }

    fun toggleWireframe() {
        val next = !_ui.value.wireframe
        renderer.wireframe = next
        _ui.value = _ui.value.copy(wireframe = next)
    }

    fun saveApiKey(key: String) {
        GeminiConfig.saveApiKeyOverride(getApplication(), key)
        _ui.value = _ui.value.copy(
            apiKeyInput = key.trim(),
            statusLine = if (GeminiConfig.isConfigured(key)) "Gemini API anahtari kaydedildi." else "API anahtari temizlendi."
        )
    }

    fun updateScriptText(text: String) {
        _ui.value = _ui.value.copy(scriptText = text)
    }

    fun runScript() {
        val report = ScriptEngine.execute(scene, _ui.value.scriptText)
        val msg = if (report.errors.isEmpty()) {
            "Betik calisti: ${report.appliedCount} komut uygulandi."
        } else {
            "${report.appliedCount} komut uygulandi, hata: ${report.errors.first()}"
        }
        syncLists(msg)
    }

    fun generateWithGemini(prompt: String) {
        if (prompt.isBlank()) {
            _ui.value = _ui.value.copy(statusLine = "Komut bos olamaz.")
            return
        }
        val key = GeminiConfig.resolveApiKey(getApplication())
        _ui.value = _ui.value.copy(isBusy = true, statusLine = "Gemini mesh uretiyor...")
        viewModelScope.launch {
            val res = GeminiMeshClient.generateSceneFromPrompt(key, prompt, scene)
            when (res) {
                is GeminiMeshClient.Result.Success -> {
                    _ui.value = _ui.value.copy(isBusy = false, scriptText = res.generatedScript)
                    syncLists(res.message)
                }
                is GeminiMeshClient.Result.Failure -> {
                    _ui.value = _ui.value.copy(isBusy = false, statusLine = res.error)
                }
            }
        }
    }

    fun resetDefaultFigure() {
        ProceduralGeometry.buildArticulatedSculptedFigure(scene)
        ScriptEngine.execute(scene, SceneDocument.DEFAULT_SCRIPT)
        _ui.value = _ui.value.copy(scriptText = SceneDocument.DEFAULT_SCRIPT)
        syncLists("Varsayilan artikule figür yeniden yuklendi.")
    }

    fun importFileUri(uri: Uri) {
        viewModelScope.launch {
            val cr = getApplication<Application>().contentResolver
            val name = queryFileName(uri) ?: "imported.glb"
            val bytes = withContext(Dispatchers.IO) {
                cr.openInputStream(uri)?.use { it.readBytes() }
            }
            if (bytes == null) {
                _ui.value = _ui.value.copy(statusLine = "Dosya okunamadi: $name")
                return@launch
            }
            val outcome = withContext(Dispatchers.Default) {
                PluginRegistry.importFile(name, bytes, scene)
            }
            if (outcome.textures.isNotEmpty()) {
                val target = scene.parts.firstOrNull { it.name == _ui.value.selectedPartName }
                    ?: scene.parts.firstOrNull()
                if (target != null) {
                    val bmp = BitmapFactory.decodeByteArray(outcome.textures.first().second, 0, outcome.textures.first().second.size)
                    if (bmp != null) {
                        renderer.enqueueTextureForPart(target.id, bmp)
                    }
                }
            }
            syncLists(outcome.summary)
        }
    }

    fun importTextureUri(uri: Uri) {
        viewModelScope.launch {
            val target = scene.parts.firstOrNull { it.name == _ui.value.selectedPartName }
            if (target == null) {
                _ui.value = _ui.value.copy(statusLine = "Once bir parca secin.")
                return@launch
            }
            val cr = getApplication<Application>().contentResolver
            val bmp = withContext(Dispatchers.IO) {
                cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
            }
            if (bmp == null) {
                _ui.value = _ui.value.copy(statusLine = "Gorsel cozulemedi.")
                return@launch
            }
            renderer.enqueueTextureForPart(target.id, bmp)
            _ui.value = _ui.value.copy(statusLine = "${target.name} parcasina doku uygulandi.")
        }
    }

    fun exportToUri(uri: Uri, format: String) {
        viewModelScope.launch {
            val data = withContext(Dispatchers.Default) {
                when (format.lowercase()) {
                    "obj" -> PluginRegistry.exportObj(scene)
                    "zip" -> PluginRegistry.exportProjectZip(scene)
                    else -> PluginRegistry.exportGlb(scene)
                }
            }
            withContext(Dispatchers.IO) {
                getApplication<Application>().contentResolver.openOutputStream(uri)?.use {
                    it.write(data)
                    it.flush()
                }
            }
            _ui.value = _ui.value.copy(statusLine = "${format.uppercase()} disari aktarildi (${data.size} bayt).")
        }
    }

    private fun queryFileName(uri: Uri): String? {
        val cursor = getApplication<Application>().contentResolver.query(uri, null, null, null, null)
        return cursor?.use { c ->
            val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && c.moveToFirst()) c.getString(idx) else null
        }
    }
}
