package com.guangying.studio

import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.ColorMatrix as AndroidColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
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
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedMedia by remember { mutableStateOf<Uri?>(null) }
    var mediaKind by remember { mutableStateOf("尚未导入素材") }
    var lutName by remember { mutableStateOf<String?>(null) }
    var activeTab by remember { mutableStateOf("编辑") }
    var exposure by remember { mutableFloatStateOf(0f) }
    var contrast by remember { mutableFloatStateOf(0f) }
    var saturation by remember { mutableFloatStateOf(0f) }
    var temperature by remember { mutableFloatStateOf(0f) }
    var status by remember { mutableStateOf("导入照片后可调整参数并保存") }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            selectedMedia = uri
            mediaKind = "已导入图片"
            activeTab = "编辑"
            status = "照片已导入，可以开始调色"
            exposure = 0f; contrast = 0f; saturation = 0f; temperature = 0f
        }
    }
    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            selectedMedia = uri
            mediaKind = "已导入视频"
            activeTab = "编辑"
            status = "视频已选中；当前版本暂不支持视频调色和导出"
        }
    }
    val lutPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            lutName = uri.lastPathSegment?.substringAfterLast('/') ?: "已导入 LUT"
            status = "LUT 文件已选中；当前版本暂未解析和套用 .cube"
        }
    }

    val colorMatrix = remember(exposure, contrast, saturation, temperature) {
        buildColorMatrix(exposure, contrast, saturation, temperature)
    }

    MaterialTheme(colorScheme = darkColorScheme(
        primary = Accent, background = Background, surface = Panel,
        onBackground = Color.White, onSurface = Color.White
    )) {
        Scaffold(
            containerColor = Background,
            bottomBar = {
                NavigationBar(containerColor = Panel) {
                    listOf("编辑", "LUT", "作品").forEach { tab ->
                        NavigationBarItem(
                            selected = activeTab == tab,
                            onClick = { activeTab = tab },
                            icon = {
                                Icon(when (tab) {
                                    "编辑" -> Icons.Default.Tune
                                    "LUT" -> Icons.Default.FilterVintage
                                    else -> Icons.Default.Collections
                                }, contentDescription = tab)
                            },
                            label = { Text(tab) }
                        )
                    }
                }
            }
        ) { padding ->
            Column(
                modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)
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
                        Spacer(Modifier.height(12.dp))
                        Box(
                            modifier = Modifier.fillMaxWidth().weight(1f).background(Panel, RoundedCornerShape(18.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (selectedMedia != null && mediaKind == "已导入图片") {
                                AsyncImage(
                                    model = selectedMedia,
                                    contentDescription = "调色预览",
                                    modifier = Modifier.fillMaxSize().padding(8.dp),
                                    colorFilter = ColorFilter.colorMatrix(ColorMatrix(colorMatrix))
                                )
                            } else {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(
                                        if (mediaKind == "已导入视频") Icons.Default.Movie else Icons.Default.AddPhotoAlternate,
                                        contentDescription = null, tint = Accent, modifier = Modifier.size(54.dp)
                                    )
                                    Spacer(Modifier.height(10.dp))
                                    Text(mediaKind, color = Color.White, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        if (mediaKind == "已导入视频") "当前版本暂不支持视频调色和导出" else "导入照片，开始你的创作",
                                        color = Muted, style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(status, color = Muted, style = MaterialTheme.typography.bodySmall)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            Button(
                                enabled = selectedMedia != null && mediaKind == "已导入图片",
                                onClick = {
                                    val uri = selectedMedia
                                    if (uri != null) {
                                        status = "正在导出照片…"
                                        scope.launch {
                                            val result = withContext(Dispatchers.IO) {
                                                exportEditedImage(context, uri, colorMatrix)
                                            }
                                            status = result
                                        }
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = Accent)
                            ) {
                                Icon(Icons.Default.SaveAlt, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("保存调色照片")
                            }
                        }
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
                        InfoCard("支持格式", ".CUBE 文件可选择导入；解析和实时套用尚未实现")
                        InfoCard("资源说明", "请使用自己制作或获得合法授权的 LUT 文件。")
                    }
                    else -> {
                        Text("我的作品", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(12.dp))
                        InfoCard("作品管理", "调色照片会保存到手机相册；项目历史管理尚未实现。")
                    }
                }
            }
        }
    }
}

private fun buildColorMatrix(exposure: Float, contrast: Float, saturation: Float, temperature: Float): FloatArray {
    val exposureFactor = Math.pow(2.0, exposure.toDouble()).toFloat()
    val c = 1f + contrast
    val offset = 128f * (1f - c)
    val warm = temperature * 35f
    val matrix = AndroidColorMatrix()
    matrix.setSaturation((1f + saturation).coerceIn(0f, 2f))
    val adjustments = AndroidColorMatrix(floatArrayOf(
        c * exposureFactor, 0f, 0f, 0f, offset + warm,
        0f, c * exposureFactor, 0f, 0f, offset,
        0f, 0f, c * exposureFactor, 0f, offset - warm,
        0f, 0f, 0f, 1f, 0f
    ))
    matrix.postConcat(adjustments)
    return matrix.array.copyOf()
}

private fun exportEditedImage(context: android.content.Context, uri: Uri, values: FloatArray): String {
    return try {
        val source = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
            ?: return "读取照片失败，请重新导入"
        val output = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(AndroidColorMatrix(values))
        }
        canvas.drawBitmap(source, 0f, 0f, paint)
        if (output !== source) source.recycle()

        val name = "Guangying_${System.currentTimeMillis()}.jpg"
        val valuesToInsert = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= 29) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/GuangyingStudio")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val savedUri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, valuesToInsert)
            ?: run { output.recycle(); return "创建相册文件失败" }
        val wrote = context.contentResolver.openOutputStream(savedUri)?.use { stream ->
            output.compress(Bitmap.CompressFormat.JPEG, 95, stream)
        } ?: false
        output.recycle()
        if (!wrote) {
            context.contentResolver.delete(savedUri, null, null)
            return "照片保存失败，请重试"
        }
        if (Build.VERSION.SDK_INT >= 29) {
            val finish = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
            context.contentResolver.update(savedUri, finish, null, null)
        }
        "导出成功：已保存到手机相册的 GuangyingStudio 文件夹"
    } catch (e: Exception) {
        "导出失败：${e.message ?: "请重试"}"
    }
}

@Composable
private fun ActionButton(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier, onClick: () -> Unit) {
    Button(onClick = onClick, modifier = modifier.height(52.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Accent), shape = RoundedCornerShape(14.dp)) {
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
    Card(modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
        colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(14.dp)) {
        Column(Modifier.padding(16.dp)) {
            Text(title, color = Accent, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(5.dp))
            Text(body, color = Color.White)
        }
    }
}
