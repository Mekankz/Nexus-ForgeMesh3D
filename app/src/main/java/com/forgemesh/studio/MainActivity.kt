package com.forgemesh.studio

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.viewmodel.compose.viewModel
import com.forgemesh.studio.core.SculptBrush
import com.forgemesh.studio.render.ViewportSurfaceView

private val BgCanvas = Color(0xFF111318)
private val BgPanel = Color(0xFF181C24)
private val BorderHair = Color(0xFF283040)
private val AccentBlue = Color(0xFF3B82F6)
private val TextMain = Color(0xFFE5E9F0)
private val TextMuted = Color(0xFF94A3B8)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = AccentBlue,
                    background = BgCanvas,
                    surface = BgPanel,
                    onBackground = TextMain,
                    onSurface = TextMain
                )
            ) {
                Surface(modifier = Modifier.fillMaxSize(), color = BgCanvas) {
                    ForgeMeshApp()
                }
            }
        }
    }
}

@Composable
fun ForgeMeshApp(vm: StudioViewModel = viewModel()) {
    val state by vm.ui.collectAsState()

    val openAsset = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importFileUri(uri)
    }
    val openImage = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) vm.importTextureUri(uri)
    }
    val saveGlb = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("model/gltf-binary")) { uri ->
        if (uri != null) vm.exportToUri(uri, "glb")
    }
    val saveObj = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) vm.exportToUri(uri, "obj")
    }
    val saveZip = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) vm.exportToUri(uri, "zip")
    }

    Column(modifier = Modifier.fillMaxSize().background(BgCanvas)) {
        // Top Utility Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(BgPanel)
                .border(0.5.dp, BorderHair)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "ForgeMesh 3D",
                color = TextMain,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MiniToggle("Oynat", state.isPlaying) { vm.togglePlayback() }
                MiniToggle("Iskelet", state.showSkeleton) { vm.toggleSkeleton() }
                MiniToggle("Izgara", state.showGrid) { vm.toggleGrid() }
                MiniToggle("Tel", state.wireframe) { vm.toggleWireframe() }
            }
        }

        // 3D OpenGL ES 3.0 Viewport
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx -> ViewportSurfaceView(ctx, vm.renderer) }
            )
            Text(
                text = state.statusLine,
                color = TextMain,
                fontSize = 11.sp,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(10.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xBB111318))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }

        if (state.isBusy) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(2.dp),
                color = AccentBlue
            )
        }

        // Tab Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(BgPanel)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            StudioTab.entries.forEach { tab ->
                val selected = tab == state.activeTab
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (selected) AccentBlue else Color(0xFF232936))
                        .clickable { vm.selectTab(tab) }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = tab.label,
                        color = if (selected) Color.White else TextMuted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        // Active Tool Drawer
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(250.dp)
                .background(BgPanel)
                .border(0.5.dp, BorderHair)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            when (state.activeTab) {
                StudioTab.AI -> AiPanel(state, vm)
                StudioTab.SCULPT -> SculptPanel(state, vm)
                StudioTab.RIG -> RigPanel(state, vm)
                StudioTab.CODE -> CodePanel(state, vm)
                StudioTab.PALETTE -> PalettePanel(state, vm) { openImage.launch("image/*") }
                StudioTab.FILES -> FilesPanel(
                    onImport = { openAsset.launch(arrayOf("*/*")) },
                    onExportGlb = { saveGlb.launch("forgemesh_scene.glb") },
                    onExportObj = { saveObj.launch("forgemesh_scene.obj") },
                    onExportZip = { saveZip.launch("forgemesh_project.zip") },
                    onReset = { vm.resetDefaultFigure() }
                )
            }
        }
    }
}

@Composable
private fun MiniToggle(label: String, active: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(if (active) AccentBlue else Color(0xFF232936))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(text = label, color = if (active) Color.White else TextMuted, fontSize = 10.sp)
    }
}

@Composable
private fun AiPanel(state: StudioUiState, vm: StudioViewModel) {
    var prompt by remember { mutableStateOf("") }
    var apiKey by remember(state.apiKeyInput) { mutableStateOf(state.apiKeyInput) }

    OutlinedTextField(
        value = apiKey,
        onValueChange = { apiKey = it },
        label = { Text("Gemini API Anahtari", fontSize = 11.sp) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
        colors = fieldColors()
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { vm.saveApiKey(apiKey) }) {
            Text("Anahtari Kaydet", fontSize = 11.sp)
        }
        Text(
            text = "Sabit satir: GeminiConfig.kt",
            color = TextMuted,
            fontSize = 10.sp,
            modifier = Modifier.align(Alignment.CenterVertically)
        )
    }
    OutlinedTextField(
        value = prompt,
        onValueChange = { prompt = it },
        label = { Text("3D model ve hareket komutu", fontSize = 11.sp) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
        colors = fieldColors()
    )
    Button(
        onClick = { vm.generateWithGemini(prompt) },
        enabled = !state.isBusy,
        colors = ButtonDefaults.buttonColors(containerColor = AccentBlue),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text("Gemini ile Mesh ve Iskelet Uret", fontSize = 12.sp)
    }
}

@Composable
private fun SculptPanel(state: StudioUiState, vm: StudioViewModel) {
    var strength by remember { mutableStateOf(0.8f) }
    PartSelectorRow(state.partNames, state.selectedPartName) { vm.selectPart(it) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Siddet", color = TextMuted, fontSize = 11.sp, modifier = Modifier.width(56.dp))
        Slider(
            value = strength,
            onValueChange = { strength = it },
            valueRange = -2.0f..2.0f,
            colors = SliderDefaults.colors(thumbColor = AccentBlue, activeTrackColor = AccentBlue),
            modifier = Modifier.weight(1f)
        )
        Text(String.format("%.2f", strength), color = TextMain, fontSize = 11.sp)
    }
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        SculptBrush.entries.forEach { brush ->
            OutlinedButton(onClick = { vm.applySculpt(brush, strength) }) {
                Text(brush.name, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun RigPanel(state: StudioUiState, vm: StudioViewModel) {
    var newBone by remember { mutableStateOf("") }
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        state.boneNames.forEach { name ->
            val sel = name == state.selectedBoneName
            MiniToggle(name, sel) { vm.selectBone(name) }
        }
    }
    AxisSlider("X", state.boneRotX) { vm.updateBoneRotation(it, state.boneRotY, state.boneRotZ) }
    AxisSlider("Y", state.boneRotY) { vm.updateBoneRotation(state.boneRotX, it, state.boneRotZ) }
    AxisSlider("Z", state.boneRotZ) { vm.updateBoneRotation(state.boneRotX, state.boneRotY, it) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = newBone,
            onValueChange = { newBone = it },
            label = { Text("Yeni kemik adi", fontSize = 10.sp) },
            singleLine = true,
            modifier = Modifier.weight(1f),
            colors = fieldColors()
        )
        Button(onClick = { vm.addChildBone(newBone); newBone = "" }) {
            Text("Ekle", fontSize = 11.sp)
        }
    }
}

@Composable
private fun AxisSlider(axis: String, value: Float, onChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(28.dp)) {
        Text(axis, color = TextMuted, fontSize = 11.sp, modifier = Modifier.width(22.dp))
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = -120f..120f,
            colors = SliderDefaults.colors(thumbColor = AccentBlue, activeTrackColor = AccentBlue),
            modifier = Modifier.weight(1f)
        )
        Text("${value.toInt()} deg", color = TextMain, fontSize = 10.sp, modifier = Modifier.width(44.dp))
    }
}

@Composable
private fun CodePanel(state: StudioUiState, vm: StudioViewModel) {
    OutlinedTextField(
        value = state.scriptText,
        onValueChange = { vm.updateScriptText(it) },
        modifier = Modifier.fillMaxWidth().height(168.dp),
        textStyle = androidx.compose.ui.text.TextStyle(
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            color = TextMain
        ),
        colors = fieldColors()
    )
    Button(
        onClick = { vm.runScript() },
        colors = ButtonDefaults.buttonColors(containerColor = AccentBlue),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text("Kodu Uygula (Renk + Hareket + Sculpt)", fontSize = 12.sp)
    }
}

@Composable
private fun PalettePanel(state: StudioUiState, vm: StudioViewModel, onPickImage: () -> Unit) {
    val swatches = listOf(
        0xFF3B5F8A.toInt(), 0xFF1E3A5F.toInt(), 0xFF5176A3.toInt(),
        0xFFD6C3B3.toInt(), 0xFFB07D62.toInt(), 0xFF475569.toInt(),
        0xFF1F2937.toInt(), 0xFF2D6A4F.toInt(), 0xFF9B2226.toInt(),
        0xFFC9A227.toInt()
    )
    PartSelectorRow(state.partNames, state.selectedPartName) { vm.selectPart(it) }
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        swatches.forEach { argb ->
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Color(argb))
                    .border(1.dp, Color(0x66FFFFFF), CircleShape)
                    .clickable { vm.setPartColor(argb) }
            )
        }
    }
    Spacer(modifier = Modifier.height(6.dp))
    Button(
        onClick = onPickImage,
        colors = ButtonDefaults.buttonColors(containerColor = AccentBlue),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text("Galeriden Doku Gorseli Ekle (PNG / JPG)", fontSize = 12.sp)
    }
}

@Composable
private fun FilesPanel(
    onImport: () -> Unit,
    onExportGlb: () -> Unit,
    onExportObj: () -> Unit,
    onExportZip: () -> Unit,
    onReset: () -> Unit
) {
    Button(
        onClick = onImport,
        colors = ButtonDefaults.buttonColors(containerColor = AccentBlue),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text("Iceri Aktar (GLB / GLTF / GLDS / OBJ / OBB / ZIP)", fontSize = 11.sp)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
        OutlinedButton(onClick = onExportGlb, modifier = Modifier.weight(1f)) { Text("GLB Kaydet", fontSize = 11.sp) }
        OutlinedButton(onClick = onExportObj, modifier = Modifier.weight(1f)) { Text("OBJ Kaydet", fontSize = 11.sp) }
        OutlinedButton(onClick = onExportZip, modifier = Modifier.weight(1f)) { Text("ZIP Paket", fontSize = 11.sp) }
    }
    OutlinedButton(onClick = onReset, modifier = Modifier.fillMaxWidth()) {
        Text("Varsayilan Artikule Modeli Yukle", fontSize = 11.sp)
    }
}

@Composable
private fun PartSelectorRow(parts: List<String>, selected: String, onSelect: (String) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        parts.forEach { name -> MiniToggle(name, name == selected) { onSelect(name) } }
    }
}

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = AccentBlue,
    unfocusedBorderColor = BorderHair,
    focusedTextColor = TextMain,
    unfocusedTextColor = TextMain,
    focusedLabelColor = AccentBlue,
    unfocusedLabelColor = TextMuted
)
