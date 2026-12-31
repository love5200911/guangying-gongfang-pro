package com.guangying.studio

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Contrast
import androidx.media3.effect.HslAdjustment
import androidx.media3.effect.RgbAdjustment
import androidx.media3.effect.SingleColorLut
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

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

private data class SavedWork(val name: String, val uri: String, val kind: String)

@OptIn(ExperimentalMaterial3Api::class, UnstableApi::class)
@Composable
private fun StudioApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var mediaUri by remember { mutableStateOf<Uri?>(null) }
    var mediaKind by remember { mutableStateOf("") }
    var mediaName by remember { mutableStateOf("") }
    var lut by remember { mutableStateOf<CubeLut?>(null) }
    var lutName by remember { mutableStateOf("") }
    var activeTab by remember { mutableStateOf("编辑") }
    var exposure by remember { mutableFloatStateOf(0f) }
    var contrast by remember { mutableFloatStateOf(0f) }
    var saturation by remember { mutableFloatStateOf(0f) }
    var temperature by remember { mutableFloatStateOf(0f) }
    var status by remember { mutableStateOf("导入照片或视频开始编辑") }
    var isExporting by remember { mutableStateOf(false) }
    var works by remember { mutableStateOf(loadSavedWorks(context)) }
    var sourcePreview by remember { mutableStateOf<Bitmap?>(null) }
    var editedPreview by remember { mutableStateOf<Bitmap?>(null) }

    val player = remember { ExoPlayer.Builder(context).build() }
    val previewLut = remember(lut) { lut?.let { SingleColorLut.createFromCube(it.toMedia3Cube()) } }
    val videoEffects = remember(exposure, contrast, saturation, temperature, previewLut) {
        makeVideoEffects(exposure, contrast, saturation, temperature, previewLut)
    }

    DisposableEffect(player) {
        onDispose { player.release() }
    }
    DisposableEffect(previewLut) {
        onDispose { try { previewLut?.release() } catch (_: Exception) { } }
    }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            mediaUri = uri
            mediaKind = "image"
            mediaName = queryDisplayName(context, uri)
            activeTab = "编辑"
            status = "照片已导入，调节参数或选择 LUT"
            exposure = 0f
            contrast = 0f
            saturation = 0f
            temperature = 0f
        }
    }
    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            keepReadPermission(context, uri)
            mediaUri = uri
            mediaKind = "video"
            mediaName = queryDisplayName(context, uri)
            activeTab = "编辑"
            status = "视频已播放；调整下方滑块可实时预览调色"
            exposure = 0f
            contrast = 0f
            saturation = 0f
            temperature = 0f
        }
    }
    val lutPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            keepReadPermission(context, uri)
            scope.launch {
                status = "正在读取并解析 LUT…"
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use {
                            CubeLut.parse(it.readText())
                        } ?: error("无法读取所选文件")
                    }
                }
                result.onSuccess { loaded ->
                    lut = loaded
                    lutName = queryDisplayName(context, uri)
                    status = "LUT 已加载：${loaded.title}（${loaded.size}³），已应用到当前素材"
                }.onFailure {
                    status = "LUT 导入失败：${it.message ?: "文件格式不正确"}"
                }
            }
        }
    }

    LaunchedEffect(mediaUri, mediaKind) {
        sourcePreview = null
        editedPreview = null
        player.pause()
        if (mediaKind == "video" && mediaUri != null) {
            player.setVideoEffects(videoEffects)
            player.setMediaItem(MediaItem.fromUri(mediaUri!!))
            player.playWhenReady = true
            player.prepare()
        } else {
            player.clearMediaItems()
        }
        if (mediaKind == "image" && mediaUri != null) {
            val decodedResult = withContext(Dispatchers.IO) {
                runCatching { decodeSampledBitmap(context, mediaUri!!, 1200) }
            }
            decodedResult.onSuccess { sourcePreview = it }
            decodedResult.onFailure {
                sourcePreview = null
                status = "照片导入失败：${it.localizedMessage ?: it.javaClass.simpleName}"
            }
        }
    }

    LaunchedEffect(sourcePreview, exposure, contrast, saturation, temperature, lut) {
        val original = sourcePreview ?: return@LaunchedEffect
        val rendered = withContext(Dispatchers.Default) {
            checkNotNull(original.copy(Bitmap.Config.ARGB_8888, true)).also {
                applyColorAdjustments(it, exposure, contrast, saturation, temperature, lut)
            }
        }
        editedPreview = rendered
    }

    LaunchedEffect(videoEffects) {
        if (mediaKind == "video" && mediaUri != null) {
            runCatching { player.setVideoEffects(videoEffects) }
                .onFailure {
                    status = "视频调色更新失败：${it.localizedMessage ?: it.javaClass.simpleName}"
                }
        }
    }
    LaunchedEffect(activeTab) {
        if (activeTab != "编辑") player.pause()
    }

    fun addWork(work: SavedWork) {
        works = (listOf(work) + works.filterNot { it.uri == work.uri }).take(40)
        saveSavedWorks(context, works)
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
                modifier = Modifier.fillMaxSize().padding(padding)
                    .verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 16.dp),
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
                            ActionButton("导入照片", Icons.Default.AddPhotoAlternate, Modifier.weight(1f)) {
                                imagePicker.launch("image/*")
                            }
                            ActionButton("导入视频", Icons.Default.VideoLibrary, Modifier.weight(1f)) {
                                videoPicker.launch(arrayOf("video/*"))
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Box(
                            modifier = Modifier.fillMaxWidth().height(250.dp)
                                .background(Panel, RoundedCornerShape(18.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            when {
                                mediaKind == "image" && editedPreview != null -> {
                                    Image(
                                        bitmap = editedPreview!!.asImageBitmap(),
                                        contentDescription = "照片调色预览",
                                        modifier = Modifier.fillMaxSize().padding(8.dp),
                                        contentScale = ContentScale.Fit
                                    )
                                }
                                mediaKind == "image" -> CircularProgressIndicator(color = Accent)
                                mediaKind == "video" && mediaUri != null -> {
                                    AndroidView(
                                        factory = { viewContext ->
                                            PlayerView(viewContext).also { playerView ->
                                                playerView.player = player
                                                playerView.useController = true
                                            }
                                        },
                                        update = { it.player = player },
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                                else -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(Icons.Default.AddPhotoAlternate, contentDescription = null, tint = Accent, modifier = Modifier.size(54.dp))
                                    Spacer(Modifier.height(10.dp))
                                    Text("导入照片或视频", color = Color.White, fontWeight = FontWeight.SemiBold)
                                    Text("支持使用本机媒体文件", color = Muted, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        if (mediaName.isNotBlank()) {
                            Text(mediaName, color = Muted, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                        }
                        Text(status, color = Muted, style = MaterialTheme.typography.bodySmall)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            if (mediaKind == "image" && mediaUri != null) {
                                Button(
                                    enabled = !isExporting && editedPreview != null,
                                    onClick = {
                                        val uri = mediaUri ?: return@Button
                                        isExporting = true
                                        status = "正在导出照片…"
                                        scope.launch {
                                            val result = withContext(Dispatchers.IO) {
                                                runCatching {
                                                    exportEditedPhoto(context, uri, exposure, contrast, saturation, temperature, lut)
                                                }
                                            }
                                            result.onSuccess {
                                                addWork(it)
                                                status = "照片已保存到相册：${it.name}"
                                            }.onFailure {
                                                status = "照片导出失败：${it.message ?: "请重试"}"
                                            }
                                            isExporting = false
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = Accent)
                                ) {
                                    Icon(Icons.Default.SaveAlt, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (isExporting) "正在保存…" else "保存调色照片")
                                }
                            } else if (mediaKind == "video" && mediaUri != null) {
                                Button(
                                    enabled = !isExporting,
                                    onClick = {
                                        val uri = mediaUri ?: return@Button
                                        isExporting = true
                                        status = "正在导出视频，请保持应用打开…"
                                        startVideoExport(
                                            context, scope, uri, exposure, contrast, saturation, temperature, lut,
                                            onStatus = { status = it },
                                            onComplete = { saved, message ->
                                                isExporting = false
                                                status = message
                                                if (saved != null) addWork(saved)
                                            }
                                        )
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = Accent)
                                ) {
                                    Icon(Icons.Default.Movie, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (isExporting) "正在导出…" else "导出调色视频")
                                }
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text("基础调整", fontWeight = FontWeight.Bold)
                        SliderRow("曝光", exposure, { exposure = it }, -1f, 1f)
                        SliderRow("对比度", contrast, { contrast = it }, -1f, 1f)
                        SliderRow("饱和度", saturation, { saturation = it }, -1f, 1f)
                        SliderRow("色温", temperature, { temperature = it }, -1f, 1f)
                        if (lut != null) {
                            Text("当前已套用 LUT：${lutName.ifBlank { lut!!.title }}", color = Accent, style = MaterialTheme.typography.bodySmall)
                        }
                        Spacer(Modifier.height(16.dp))
                    }
                    "LUT" -> {
                        Text("专业 LUT 调色库", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text("导入 .CUBE 3D LUT，照片与视频预览/导出共用。", color = Muted)
                        Spacer(Modifier.height(16.dp))
                        Button(
                            onClick = { lutPicker.launch(arrayOf("*/*")) },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = Accent)
                        ) {
                            Icon(Icons.Default.FileOpen, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("从手机导入 .CUBE 文件")
                        }
                        Spacer(Modifier.height(12.dp))
                        InfoCard("当前 LUT", if (lut == null) "尚未导入" else "${lutName}\n${lut!!.title} · ${lut!!.size} × ${lut!!.size} × ${lut!!.size}")
                        InfoCard("应用方式", "导入成功后会自动作用于当前照片预览、视频预览和导出。")
                        InfoCard("格式范围", "支持标准 .CUBE 3D LUT，尺寸 2–64；支持 DOMAIN_MIN / DOMAIN_MAX。")
                        if (lut != null) {
                            OutlinedButton(
                                onClick = {
                                    lut = null
                                    lutName = ""
                                    status = "已移除 LUT，恢复基础调色"
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("移除当前 LUT")
                            }
                        }
                        Spacer(Modifier.height(18.dp))
                    }
                    else -> {
                        Text("我的作品", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text("已导出的照片和视频记录保存在这里。", color = Muted)
                        Spacer(Modifier.height(10.dp))
                        if (works.isEmpty()) {
                            InfoCard("暂无作品", "完成照片或视频导出后，会自动添加到此列表。")
                        } else {
                            works.forEach { work ->
                                Card(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
                                    colors = CardDefaults.cardColors(containerColor = Panel),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            if (work.kind == "video") Icons.Default.Movie else Icons.Default.Image,
                                            contentDescription = null, tint = Accent, modifier = Modifier.size(30.dp)
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(work.name, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                            Text(if (work.kind == "video") "视频作品" else "照片作品", color = Muted, style = MaterialTheme.typography.bodySmall)
                                        }
                                        IconButton(onClick = {
                                            runCatching {
                                                val itemUri = Uri.parse(work.uri)
                                                val mime = if (work.kind == "video") "video/*" else "image/*"
                                                context.startActivity(
                                                    Intent(Intent.ACTION_VIEW).setDataAndType(itemUri, mime)
                                                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                )
                                            }.onFailure { status = "无法打开作品：${it.message}" }
                                        }) {
                                            Icon(Icons.Default.OpenInNew, contentDescription = "打开作品", tint = Accent)
                                        }
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(18.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun ActionButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick, modifier = modifier.height(52.dp),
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
            Text((value * 100).toInt().toString(), color = Accent, style = MaterialTheme.typography.bodySmall)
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

private fun keepReadPermission(context: Context, uri: Uri) {
    runCatching {
        context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}

private fun queryDisplayName(context: Context, uri: Uri): String {
    return runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull()?.takeIf { it.isNotBlank() } ?: (uri.lastPathSegment ?: "未命名素材")
}

private fun decodeSampledBitmap(context: Context, uri: Uri, maxDimension: Int): Bitmap {
    require(maxDimension > 0) { "图片尺寸参数无效" }

    // ImageDecoder supports modern formats such as HEIF/HEIC and WebP on Android 9+.
    if (Build.VERSION.SDK_INT >= 28) {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val width = info.size.width.coerceAtLeast(1)
            val height = info.size.height.coerceAtLeast(1)
            val scale = minOf(1f, maxDimension.toFloat() / maxOf(width, height).toFloat())
            decoder.setTargetSize(
                (width * scale).toInt().coerceAtLeast(1),
                (height * scale).toInt().coerceAtLeast(1)
            )
            decoder.isMutableRequired = true
        }
    }

    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        ?: error("无法打开图片文件")
    require(bounds.outWidth > 0 && bounds.outHeight > 0) { "图片格式无法识别或文件已损坏" }
    var sample = 1
    while (bounds.outWidth / sample > maxDimension || bounds.outHeight / sample > maxDimension) sample *= 2
    val options = BitmapFactory.Options().apply {
        inSampleSize = sample
        inPreferredConfig = Bitmap.Config.ARGB_8888
        inMutable = true
    }
    return context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
        ?: error("图片解码失败，请尝试 JPG、PNG 或 WebP 文件")
}

private fun exportEditedPhoto(
    context: Context, uri: Uri, exposure: Float, contrast: Float,
    saturation: Float, temperature: Float, lut: CubeLut?
): SavedWork {
    val bitmap = decodeSampledBitmap(context, uri, 4096)
    try {
        applyColorAdjustments(bitmap, exposure, contrast, saturation, temperature, lut)
        val name = "Guangying_${System.currentTimeMillis()}.jpg"
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, name)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/GuangyingStudio")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val outputUri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: error("无法创建相册文件")
            try {
                val wrote = context.contentResolver.openOutputStream(outputUri)?.use {
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 96, it)
                } ?: false
                check(wrote) { "照片写入失败" }
                context.contentResolver.update(
                    outputUri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null
                )
                return SavedWork(name, outputUri.toString(), "image")
            } catch (error: Exception) {
                context.contentResolver.delete(outputUri, null, null)
                throw error
            }
        }
        val directory = File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES), "GuangyingStudio")
        check(directory.exists() || directory.mkdirs()) { "无法创建图片目录" }
        val file = File(directory, name)
        FileOutputStream(file).use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 96, it)) { "照片写入失败" } }
        return SavedWork(name, Uri.fromFile(file).toString(), "image")
    } finally {
        bitmap.recycle()
    }
}

@OptIn(UnstableApi::class)
private fun makeVideoEffects(
    exposure: Float, contrast: Float, saturation: Float, temperature: Float, lut: SingleColorLut?
): List<Effect> {
    val effects = ArrayList<Effect>()
    if (exposure != 0f) {
        // Exposure is measured in EV: +1 EV doubles the linear channel values.
        val exposureScale = Math.pow(2.0, exposure.toDouble()).toFloat()
        effects.add(
            RgbAdjustment.Builder()
                .setRedScale(exposureScale)
                .setGreenScale(exposureScale)
                .setBlueScale(exposureScale)
                .build()
        )
    }
    if (contrast != 0f) effects.add(Contrast(contrast))
    if (saturation != 0f) effects.add(HslAdjustment.Builder().adjustSaturation(saturation * 100f).build())
    if (temperature != 0f) {
        val warmth = temperature * 0.18f
        effects.add(
            RgbAdjustment.Builder().setRedScale(1f + warmth).setGreenScale(1f).setBlueScale(1f - warmth).build()
        )
    }
    if (lut != null) effects.add(lut)
    return effects
}

@OptIn(UnstableApi::class)
private fun startVideoExport(
    context: Context,
    scope: CoroutineScope,
    uri: Uri,
    exposure: Float,
    contrast: Float,
    saturation: Float,
    temperature: Float,
    lut: CubeLut?,
    onStatus: (String) -> Unit,
    onComplete: (SavedWork?, String) -> Unit
) {
    val output = File(context.cacheDir, "guangying_${System.currentTimeMillis()}.mp4")
    val exportLut = lut?.let { SingleColorLut.createFromCube(it.toMedia3Cube()) }
    val effects = makeVideoEffects(exposure, contrast, saturation, temperature, exportLut)
    val item = EditedMediaItem.Builder(MediaItem.fromUri(uri))
        .setEffects(Effects(emptyList(), effects))
        .build()

    val listener = object : Transformer.Listener {
        override fun onCompleted(composition: Composition, exportResult: ExportResult) {
            scope.launch {
                onStatus("视频处理完成，正在保存到手机…")
                val result = withContext(Dispatchers.IO) { runCatching { publishVideo(context, output) } }
                try { exportLut?.release() } catch (_: Exception) { }
                output.delete()
                result.onSuccess { onComplete(it, "视频已导出到手机相册：${it.name}") }
                    .onFailure { onComplete(null, "视频处理完成，但保存失败：${it.message ?: "请重试"}") }
            }
        }

        override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
            scope.launch {
                try { exportLut?.release() } catch (_: Exception) { }
                withContext(Dispatchers.IO) { output.delete() }
                onComplete(null, "视频导出失败：${exportException.message ?: "设备可能不支持该视频编码"}")
            }
        }
    }

    try {
        onStatus("视频正在调色和编码，请保持应用打开…")
        Transformer.Builder(context).addListener(listener).build().start(item, output.absolutePath)
    } catch (error: Exception) {
        try { exportLut?.release() } catch (_: Exception) { }
        output.delete()
        onComplete(null, "无法开始视频导出：${error.message ?: "请重试"}")
    }
}

private fun publishVideo(context: Context, source: File): SavedWork {
    check(source.exists() && source.length() > 0L) { "没有生成有效的视频文件" }
    val name = "Guangying_${System.currentTimeMillis()}.mp4"
    if (Build.VERSION.SDK_INT >= 29) {
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, name)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/GuangyingStudio")
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val outputUri = context.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            ?: error("无法创建视频文件")
        try {
            val stream = context.contentResolver.openOutputStream(outputUri) ?: error("无法打开视频输出流")
            stream.use { output -> source.inputStream().use { input -> input.copyTo(output) } }
            context.contentResolver.update(
                outputUri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null
            )
            return SavedWork(name, outputUri.toString(), "video")
        } catch (error: Exception) {
            context.contentResolver.delete(outputUri, null, null)
            throw error
        }
    }
    val directory = File(context.getExternalFilesDir(Environment.DIRECTORY_MOVIES), "GuangyingStudio")
    check(directory.exists() || directory.mkdirs()) { "无法创建视频目录" }
    val destination = File(directory, name)
    source.copyTo(destination, overwrite = true)
    return SavedWork(name, Uri.fromFile(destination).toString(), "video")
}

private fun loadSavedWorks(context: Context): List<SavedWork> = runCatching {
    val raw = context.getSharedPreferences("guangying_works", Context.MODE_PRIVATE)
        .getString("items", "[]") ?: "[]"
    val array = JSONArray(raw)
    (0 until array.length()).mapNotNull { i ->
        val item = array.optJSONObject(i) ?: return@mapNotNull null
        SavedWork(item.optString("name"), item.optString("uri"), item.optString("kind"))
    }
}.getOrDefault(emptyList())

private fun saveSavedWorks(context: Context, works: List<SavedWork>) {
    val array = JSONArray()
    works.forEach { work ->
        array.put(JSONObject().put("name", work.name).put("uri", work.uri).put("kind", work.kind))
    }
    context.getSharedPreferences("guangying_works", Context.MODE_PRIVATE)
        .edit().putString("items", array.toString()).apply()
}
