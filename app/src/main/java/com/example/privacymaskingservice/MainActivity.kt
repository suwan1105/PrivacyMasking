package com.example.privacymaskingservice

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.example.privacymaskingservice.pipeline.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

// ── 글꼴 ────────────────────────────────────────────────────────
private val Pretendard = FontFamily(
    Font(R.font.pretendard_regular, FontWeight.Normal),
    Font(R.font.pretendard_medium,  FontWeight.Medium),
    Font(R.font.pretendard_bold,    FontWeight.Bold),
)

private val AppType = Typography().let { d ->
    Typography(
        displayLarge = d.displayLarge.copy(fontFamily = Pretendard),
        displayMedium = d.displayMedium.copy(fontFamily = Pretendard),
        displaySmall = d.displaySmall.copy(fontFamily = Pretendard),
        headlineLarge = d.headlineLarge.copy(fontFamily = Pretendard),
        headlineMedium = d.headlineMedium.copy(fontFamily = Pretendard),
        headlineSmall = d.headlineSmall.copy(fontFamily = Pretendard),
        titleLarge = d.titleLarge.copy(fontFamily = Pretendard),
        titleMedium = d.titleMedium.copy(fontFamily = Pretendard),
        titleSmall = d.titleSmall.copy(fontFamily = Pretendard),
        bodyLarge = d.bodyLarge.copy(fontFamily = Pretendard),
        bodyMedium = d.bodyMedium.copy(fontFamily = Pretendard),
        bodySmall = d.bodySmall.copy(fontFamily = Pretendard),
        labelLarge = d.labelLarge.copy(fontFamily = Pretendard),
        labelMedium = d.labelMedium.copy(fontFamily = Pretendard),
        labelSmall = d.labelSmall.copy(fontFamily = Pretendard),
    )
}

private val AppColors = lightColorScheme(
    primary = Color(0xFF8FC97A), onPrimary = Color(0xFF13300F),
    primaryContainer = Color(0xFFDCEFD0), onPrimaryContainer = Color(0xFF26421C),
    inversePrimary = Color(0xFF6E8F62),
    secondary = Color(0xFF6E8F62), onSecondary = Color.White,
    secondaryContainer = Color(0xFFDCEFD0), onSecondaryContainer = Color(0xFF26421C),
    tertiary = Color(0xFF7BA88C), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFD6EADC), onTertiaryContainer = Color(0xFF1F3A2A),
    background = Color(0xFFF4F7F0), onBackground = Color(0xFF1B2418),
    surface = Color(0xFFFBFDF8), onSurface = Color(0xFF1B2418),
    surfaceVariant = Color(0xFFE6EDE0), onSurfaceVariant = Color(0xFF586450),
    surfaceTint = Color(0xFF8FC97A),
    inverseSurface = Color(0xFF2F362C), inverseOnSurface = Color(0xFFF0F4EC),
    outline = Color(0xFFC3D1BA), outlineVariant = Color(0xFFDDE6D7),
    error = Color(0xFFB3261E), onError = Color.White,
    errorContainer = Color(0xFFF9DEDC), onErrorContainer = Color(0xFF410E0B),
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = AppColors, typography = AppType) { MaskingScreen() }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MaskingScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current

    var original by remember { mutableStateOf<Bitmap?>(null) }
    var result by remember { mutableStateOf<MaskResult?>(null) }
    var batch by remember { mutableStateOf<BatchMaskResult?>(null) }
    var bench by remember { mutableStateOf<BenchReport?>(null) }
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf("") }
    var showOriginal by remember { mutableStateOf(false) }

    // 제품 설정
    var style by remember { mutableStateOf(MaskStyle.BOX) }
    // 실험 설정 — 기본적으로 접어 둔다
    var showDev by remember { mutableStateOf(false) }
    var useValidator by remember { mutableStateOf(true) }
    var level by remember { mutableStateOf(OptLevel.recommended) }

    var pendingCaptureUri by remember { mutableStateOf<Uri?>(null) }

    fun runOne(bitmap: Bitmap) {
        original = bitmap; batch = null; bench = null; showOriginal = false
        scope.launch {
            busy = true
            result = withContext(Dispatchers.Default) {
                Pipeline.run(bitmap, useValidator, level, style)
            }
            busy = false
        }
    }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true
            val bmp = withContext(Dispatchers.IO) { decode(context, uri) }
            busy = false
            runOne(bmp)
        }
    }

    val camera = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { ok ->
        val uri = pendingCaptureUri
        if (!ok || uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true
            val bmp = withContext(Dispatchers.IO) { decode(context, uri) }
            busy = false
            runOne(bmp)
        }
    }

    // 여러 장을 한 번에 가리고 저장한다 — 선택 이후 사용자 개입 없음
    val batchPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(50)
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        original = null; result = null; bench = null
        scope.launch {
            busy = true
            val r = withContext(Dispatchers.Default) {
                BatchMask.run(
                    context = context, items = uris,
                    useValidator = useValidator, level = level, style = style,
                    decode = { decode(context, it) },
                    onProgress = { d, t -> progress = "$d / $t" }
                )
            }
            batch = r; progress = ""; busy = false
        }
    }

    // 최적화 단계별 비교 측정 (실험용)
    val benchPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(50)
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        original = null; result = null; batch = null
        scope.launch {
            busy = true
            val report = withContext(Dispatchers.Default) {
                Benchmark.run(
                    items = uris, useValidator = useValidator, repeats = 3,
                    decode = { decode(context, it) },
                    onProgress = { d, t, label -> progress = "$label  ($d/$t)" }
                )
            }
            bench = report; progress = ""; busy = false
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text("민감정보 자동 마스킹", fontWeight = FontWeight.Bold, fontSize = 17.sp) },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { inset ->
        Column(Modifier.padding(inset).fillMaxSize()) {

            // ── 결과 영역 ────────────────────────────────────────
            Box(
                Modifier.weight(1f).fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                val shown = when {
                    showOriginal -> original
                    result != null -> result!!.bitmap
                    batch != null -> batch!!.preview
                    else -> original
                }
                when {
                    busy -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.secondary)
                        if (progress.isNotEmpty()) {
                            Spacer(Modifier.height(12.dp))
                            Text(progress, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                    bench != null -> BenchPanel(bench!!)
                    shown != null -> Image(
                        bitmap = shown.asImageBitmap(),
                        contentDescription = if (showOriginal) "원본" else "마스킹 결과",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().padding(8.dp)
                    )
                    else -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("사진을 선택하거나 촬영하세요",
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(4.dp))
                        Text("카드번호 · 주민등록번호 · 얼굴을 자동으로 가립니다",
                            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            // ── 한 장 결과 ──────────────────────────────────────
            result?.let { r ->
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val counts = r.detections.groupingBy { it.kind }.eachCount()
                    Text(
                        if (counts.isEmpty()) "가릴 정보 없음"
                        else counts.entries.joinToString(" · ") { "${label(it.key)} ${it.value}" },
                        fontSize = 15.sp, fontWeight = FontWeight.Medium
                    )
                    Spacer(Modifier.weight(1f))
                    Text("${r.elapsedMs} ms", fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(!showOriginal, { showOriginal = false }, { Text("결과") })
                    FilterChip(showOriginal, { showOriginal = true }, { Text("원본") })
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = {
                        val uri = Saver.saveToGallery(context, r.bitmap,
                            "masked_${System.currentTimeMillis()}")
                        Toast.makeText(context,
                            if (uri != null) "갤러리에 저장했습니다" else "저장 실패",
                            Toast.LENGTH_SHORT).show()
                    }) { Text("저장") }
                    // 이 서비스가 막으려는 건 공유 시점의 노출이므로 마스킹에서 공유로 바로 잇는다
                    Button(
                        onClick = { Saver.share(context, r.bitmap) },
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp)
                    ) { Text("공유") }
                }
            }

            // ── 여러 장 결과 ────────────────────────────────────
            batch?.let { b ->
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp)) {
                    Text("${b.total}장 처리 · ${b.saved}장 저장",
                        fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        (if (b.detections.isEmpty()) "가린 항목 없음"
                        else b.detections.entries.joinToString(" · ") { "${label(it.key)} ${it.value}" }) +
                                "  ·  ${b.elapsedMs} ms",
                        fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // ── 조작부 ──────────────────────────────────────────
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                tonalElevation = 2.dp,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
            ) {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {

                    // 가리는 방식 — 제품 설정
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("가리는 방식", fontSize = 12.sp, fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(12.dp))
                        MaskStyle.values().forEach { s ->
                            FilterChip(
                                selected = style == s,
                                onClick = { style = s },
                                label = { Text(s.label, fontSize = 12.sp) },
                                modifier = Modifier.padding(end = 6.dp)
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { picker.launch(PickVisualMediaRequest(
                                ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                            modifier = Modifier.weight(1f)
                        ) { Text("사진 선택") }
                        OutlinedButton(
                            onClick = {
                                val uri = newCaptureUri(context)
                                pendingCaptureUri = uri
                                camera.launch(uri)
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("촬영") }
                    }

                    Spacer(Modifier.height(8.dp))

                    Button(
                        onClick = { batchPicker.launch(PickVisualMediaRequest(
                            ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth().height(50.dp)
                    ) { Text("여러 장 한 번에 가리기", fontSize = 15.sp,
                        fontWeight = FontWeight.Medium) }

                    if (original != null && result != null) {
                        Spacer(Modifier.height(4.dp))
                        TextButton(
                            onClick = { original?.let { runOne(it) } },
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("다시 검사") }
                    }

                    // ── 실험 설정 (평소에는 접어 둔다) ──────────────
                    TextButton(
                        onClick = { showDev = !showDev },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (showDev) "성능 측정 도구 닫기" else "성능 측정 도구",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }

                    if (showDev) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Spacer(Modifier.height(10.dp))

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("검증 적용", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                Text("Luhn · 형식 검증으로 오탐을 줄입니다",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(checked = useValidator, onCheckedChange = { useValidator = it })
                        }

                        Spacer(Modifier.height(10.dp))
                        Text("최적화 단계", fontSize = 11.sp, fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(6.dp))
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            OptLevel.values().forEach { lv ->
                                FilterChip(
                                    selected = level == lv,
                                    onClick = { level = lv },
                                    label = { Text(lv.label, fontSize = 11.sp) }
                                )
                            }
                        }
                        Text(level.note, fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 6.dp))

                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = { benchPicker.launch(PickVisualMediaRequest(
                                ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("단계별 성능 측정", fontSize = 13.sp) }

                        bench?.let { b ->
                            TextButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(b.asText()))
                                    Toast.makeText(context, "측정표를 복사했습니다",
                                        Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("측정표 복사", fontSize = 13.sp) }
                        }
                    }
                }
            }
        }
    }
}

/** 단계별 측정 결과 표 */
@Composable
private fun BenchPanel(b: BenchReport) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("단계별 성능 측정", fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Text("이미지 ${b.imageCount}장 · 유효 ${b.repeats}회 (첫 회 제외)",
            fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(12.dp))

        b.stats.forEach { s ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(s.level.label, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Text("장당 ${b.perImageMs(s)} ms · 탐지 ${s.detections}건",
                        fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("${s.avgMs} ms", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    val g = b.gainPercent(s)
                    Text(
                        if (s.level == OptLevel.baseline) "기준선"
                        else "${if (g >= 0) "-" else "+"}${kotlin.math.abs(g)}%",
                        fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
        }
    }
}

private fun label(kind: String) = when (kind) {
    "card" -> "카드번호"
    "rrn" -> "주민번호"
    "face" -> "얼굴"
    "digits" -> "숫자열"
    else -> kind
}

/**
 * 촬영 결과를 저장할 임시 파일의 Uri.
 * 캐시 폴더에 두어 갤러리를 더럽히지 않고, FileProvider 로 감싸야
 * 카메라 앱에 쓰기 권한을 넘길 수 있다.
 */
private fun newCaptureUri(context: Context): Uri {
    val dir = File(context.cacheDir, "captures").apply { mkdirs() }
    val file = File(dir, "capture_${System.currentTimeMillis()}.jpg")
    return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
}

/**
 * ML Kit 는 하드웨어 비트맵의 픽셀을 읽지 못하므로 반드시 SOFTWARE 로 디코딩해야 한다.
 * ImageDecoder 는 API 28 부터라 그 아래에서는 예전 방식으로 떨어뜨린다.
 */
private fun decode(context: Context, uri: Uri): Bitmap {
    val resolver = context.contentResolver
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        val source = ImageDecoder.createSource(resolver, uri)
        ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
            decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE)
            decoder.setMutableRequired(true)
        }
    } else {
        @Suppress("DEPRECATION")
        MediaStore.Images.Media.getBitmap(resolver, uri)
            .copy(Bitmap.Config.ARGB_8888, true)
    }
}