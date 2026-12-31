package com.guangying.studio

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage

private val Background = Color(0xFF101116)
private val Panel = Color(0xFF1B1D25)
private val Accent = Color(0xFF9B87F5)
private val Muted = Color(0xFF9A9CAA)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { StudioApp() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StudioApp() {
    var selectedMedia by remember { mutableStateOf<Uri?>(null) }
    var mediaKind by remember { mutableStateOf("尚未导入素材") }
    var lutName by remember { mutableStateOf<String?>(null) }
    var activeTab by remember { mutableStateOf("编辑") }
    var exposure by remember { mutableFloatStateOf(0f) }
    var contrast by remember { mutableFloatStateOf(0f) }
    var saturation by remember { mutableFloatStateOf(0f) }
    var temperature by remember { mutableFloatStateOf(0f) }

    val imagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            selectedMedia = uri
            mediaKind = "已导入图片"
            activeTab = "编辑"
        }
    }
    val videoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            selectedMedia = uri
            mediaKind = "已导入视频"
            activeTab = "编辑"
        }
    }
    val lutPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            lutName = uri.lastPathSegment?.substringAfterLast('/') ?: "已导入 LUT"
        }
    }

    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Accent,
            background = Background,
            surface = Panel,
            onBackground = Color.White,
            onSurface = Color.White
        )
    ) {
        Scaffold(
            containerColor = Background,
            bottomBar = {
                NavigationBar(containerColor = Panel) {
                    listOf("编辑", "LUT", "作品").forEach { tab ->
                        NavigationBarItem(
                            selected = activeTab == tab,
                            onClick = { activeTab = tab },
                            icon = {
                                Icon(
                                    when (tab) {
                                        "编辑" -> Icons.Default.Tune
                                        "LUT" -> Icons.Default.FilterVintage
                                        else -> Icons.Default.Collections
                                    },
                                    contentDescription = tab
                                )
                            },
                            label = { Text(tab) }
                        )
                    }
                }
            }
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = 16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text("光影工坊 Pro", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Text("移动影像 · 专业调色工作台", color = Muted, style = MaterialTheme.typography.labelMedium)
                    }
                    Icon(Icons.Default.WbSunny, contentDescription = null, tint = Accent, modifier = Modifier.size(30.dp))
                }

                when (activeTab) {
                    "编辑" -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            ActionButton("导入照片", Icons.Default.AddPhotoAlternate, Modifier.weight(1f)) { imagePicker.launch("image/*") }
                            ActionButton("导入视频", Icons.Default.VideoLibrary, Modifier.weight(1f)) { videoPicker.launch("video/*") }
                        }
                        Spacer(Modifier.height(14.dp))
                        Box(
                            modifier = Modifier.fillMaxWidth().weight(1f)
                                .background(Panel, RoundedCornerShape(18.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (selectedMedia != null && mediaKind == "已导入图片") {
                                AsyncImage(
                                    model = selectedMedia,
                                    contentDescription = "待编辑图片",
                                    modifier = Modifier.fillMaxWidth().padding(8.dp)
                                )
                            } else {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(
                                        if (mediaKind == "已导入视频") Icons.Default.Movie else Icons.Default.AddPhotoAlternate,
                                        contentDescription = null,
                                        tint = Accent,
                                        modifier = Modifier.size(54.dp)
                                    )
                                    Spacer(Modifier.height(10.dp))
                                    Text(mediaKind, color = Color.White, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        if (mediaKind == "已导入视频") "视频已选中；视频预览与导出将在后续版本接入" else "导入照片或视频，开始你的创作",
                                        color = Muted,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        Text("基础调整", fontWeight = FontWeight.Bold)
                        SliderRow("曝光", exposure, { exposure = it }, -1f, 1f)
                        SliderRow("对比度", contrast, { contrast = it }, -1f, 1f)
                        SliderRow("饱和度", saturation, { saturation = it }, -1f, 1f)
                        SliderRow("色温", temperature, { temperature = it }, -1f, 1f)
                    }
                    "LUT" -> {
                        Text("LUT 调色库", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text("导入 .CUBE 文件，建立你的个人色彩预设库。", color = Muted)
                        Spacer(Modifier.height(18.dp))
                        Button(
                            onClick = { lutPicker.launch(arrayOf("*/*")) },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = Accent)
                        ) {
                            Icon(Icons.Default.FileOpen, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("从手机导入 LUT 文件")
                        }
                        Spacer(Modifier.height(12.dp))
                        InfoCard("当前导入", lutName ?: "还没有导入 LUT")
                        InfoCard("支持格式", ".CUBE（首版建立导入入口；解析和实时套用将在下一阶段完成）")
                        InfoCard("资源说明", "请使用自己制作或获得合法授权的 LUT 文件。")
                    }
                    else -> {
                        Text("我的作品", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(12.dp))
                        InfoCard("作品管理", "作品保存、历史项目和导出记录将在后续版本加入。")
                    }
                }
            }
        }
    }
}

@Composable
private fun ActionButton(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = modifier.height(52.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Accent),
        shape = RoundedCornerShape(14.dp)
    ) {
        Icon(icon, contentDescription = null)
        Spacer(Modifier.width(6.dp))
        Text(label)
    }
}

@Composable
private fun SliderRow(label: String, value: Float, onChange: (Float) -> Unit, min: Float, max: Float) {
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = Color.White, style = MaterialTheme.typography.bodySmall)
            Text("${(value * 100).toInt()}", color = Accent, style = MaterialTheme.typography.bodySmall)
        }
        Slider(value = value, onValueChange = onChange, valueRange = min..max)
    }
}

@Composable
private fun InfoCard(title: String, body: String) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
        colors = CardDefaults.cardColors(containerColor = Panel),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(title, color = Accent, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(5.dp))
            Text(body, color = Color.White)
        }
    }
}
