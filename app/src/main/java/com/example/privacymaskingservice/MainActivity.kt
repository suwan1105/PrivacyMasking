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
import com.example.privacymaskingservice.pipeline.BenchReport
import com.example.privacymaskingservice.pipeline.Benchmark
import com.example.privacymaskingservice.pipeline.MaskResult
import com.example.privacymaskingservice.pipeline.OptLevel
import com.example.privacymaskingservice.pipeline.Pipeline
import com.example.privacymaskingservice.pipeline.Saver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

// ── 글꼴 ────────────────────────────────────────────────────────
// res/font 에 넣은 Pretendard 세 굵기를 하나의 패밀리로 묶는다.
// 파일명은 소문자와 밑줄만 쓸 수 있어 원본 이름을 바꿔 두었다.
private val Pretendard = FontFamily(
    Font(R.font.pretendard_regular, FontWeight.Normal),
    Font(R.font.pretendard_medium,  FontWeight.Medium),
    Font(R.font.pretendard_bold,    FontWeight.Bold),
)

/** Material 기본 타이포그래피의 크기·자간은 그대로 두고 글꼴만 교체한다 */
private val AppType = Typography().let { d ->
    Typography(
        displayLarge  = d.displayLarge.copy(fontFamily = Pretendard),
        displayMedium = d.displayMedium.copy(fontFamily = Pretendard),
        displaySmall  = d.displaySmall.copy(fontFamily = Pretendard),
        headlineLarge = d.headlineLarge.copy(fontFamily = Pretendard),
        headlineMedium= d.headlineMedium.copy(fontFamily = Pretendard),
        headlineSmall = d.headlineSmall.copy(fontFamily = Pretendard),
        titleLarge    = d.titleLarge.copy(fontFamily = Pretendard),
        titleMedium   = d.titleMedium.copy(fontFamily = Pretendard),
        titleSmall    = d.titleSmall.copy(fontFamily = Pretendard),
        bodyLarge     = d.bodyLarge.copy(fontFamily = Pretendard),
        bodyMedium    = d.bodyMedium.copy(fontFamily = Pretendard),
        bodySmall     = d.bodySmall.copy(fontFamily = Pretendard),
        labelLarge    = d.labelLarge.copy(fontFamily = Pretendard),
        labelMedium   = d.labelMedium.copy(fontFamily = Pretendard),
        labelSmall    = d.labelSmall.copy(fontFamily = Pretendard),
    )
}

// ── 색 ──────────────────────────────────────────────────────────
// 기본 Material 색을 그대로 두면 지정하지 않은 자리(칩 선택 상태 등)에
// 보라색이 새어 나온다. 쓰이는 자리를 전부 채워 톤을 통일한다.
private val AppColors = lightColorScheme(
    primary              = Color(0xFF8FC97A),  // 버튼 배경 — 연한 초록
    onPrimary            = Color(0xFF13300F),  // 그 위의 글자 — 진한 녹색
    primaryContainer     = Color(0xFFDCEFD0),
    onPrimaryContainer   = Color(0xFF26421C),
    inversePrimary       = Color(0xFF6E8F62),

    secondary            = Color(0xFF6E8F62),
    onSecondary          = Color(0xFFFFFFFF),
    secondaryContainer   = Color(0xFFDCEFD0),  // 칩 선택 상태
    onSecondaryContainer = Color(0xFF26421C),

    tertiary             = Color(0xFF7BA88C),
    onTertiary           = Color(0xFFFFFFFF),
    tertiaryContainer    = Color(0xFFD6EADC),
    onTertiaryContainer  = Color(0xFF1F3A2A),

    background           = Color(0xFFF4F7F0),  // 흰색이 아닌 연한 녹색 기운
    onBackground         = Color(0xFF1B2418),
    surface              = Color(0xFFFBFDF8),
    onSurface            = Color(0xFF1B2418),
    surfaceVariant       = Color(0xFFE6EDE0),
    onSurfaceVariant     = Color(0xFF586450),
    surfaceTint          = Color(0xFF8FC97A),
    inverseSurface       = Color(0xFF2F362C),
    inverseOnSurface     = Color(0xFFF0F4EC),

    outline              = Color(0xFFC3D1BA),
    outlineVariant       = Color(0xFFDDE6D7),

    error                = Color(0xFFB3261E),
    onError              = Color(0xFFFFFFFF),
    errorContainer       = Color(0xFFF9DEDC),
    onErrorContainer     = Color(0xFF410E0B),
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
    var bench by remember { mutableStateOf<BenchReport?>(null) }
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf("") }
    var showOriginal by remember { mutableStateOf(false) }

    var useValidator by remember { mutableStateOf(true) }
    var level by remember { mutableStateOf(OptLevel.V0_BASELINE) }

    var pendingCaptureUri by remember { mutableStateOf<Uri?>(null) }

    fun runOne(bitmap: Bitmap) {
        original = bitmap; bench = null; showOriginal = false
        scope.launch {
            busy = true
            result = withContext(Dispatchers.Default) { Pipeline.run(bitmap, useValidator, level) }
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

    // 최적화 단계별 비교 측정 — 개선율의 근거가 되는 숫자를 여기서 만든다
    val benchPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(50)
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        original = null; result = null
        scope.launch {
            busy = true
            val report = withContext(Dispatchers.Default) {
                Benchmark.run(
                    items = uris,
                    useValidator = useValidator,
                    repeats = 3,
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

            // ── 결과 영역 ────────────────────────────────────────────
            Box(
                Modifier.weight(1f).fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                val shown = if (showOriginal) original else (result?.bitmap ?: original)
                when {
                    busy -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        // 연한 초록은 배경과 대비가 약해 조금 진한 쪽을 쓴다
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.secondary)
                        if (progress.isNotEmpty()) {
                            Spacer(Modifier.height(12.dp))
                            Text(progress, fontSize = 13.sp, fontWeight = FontWeight.Medium)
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

            // ── 한 장 결과 요약 ──────────────────────────────────────
            result?.let { r ->
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("${r.elapsedMs}", fontSize = 28.sp, fontWeight = FontWeight.Bold)
                    Text(" ms", fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 3.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(r.level.label, fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = {
                        val uri = Saver.saveToGallery(context, r.bitmap,
                            "masked_${System.currentTimeMillis()}")
                        Toast.makeText(context,
                            if (uri != null) "갤러리에 저장했습니다" else "저장 실패",
                            Toast.LENGTH_SHORT).show()
                    }) { Text("저장") }
                }
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val counts = r.detections.groupingBy { it.kind }.eachCount()
                    if (counts.isEmpty()) {
                        AssistChip(onClick = {}, label = { Text("탐지 없음") })
                    } else {
                        counts.forEach { (k, v) ->
                            AssistChip(onClick = {}, label = { Text("${label(k)} $v") })
                        }
                    }
                    Spacer(Modifier.width(4.dp))
                    FilterChip(!showOriginal, { showOriginal = false }, { Text("결과") })
                    FilterChip(showOriginal, { showOriginal = true }, { Text("원본") })
                }
            }

            // ── 조작부 ──────────────────────────────────────────────
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                tonalElevation = 2.dp,
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
            ) {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("검증 적용", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            Text("Luhn · 형식 검증으로 오탐을 줄입니다",
                                fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = useValidator, onCheckedChange = { useValidator = it })
                    }

                    Spacer(Modifier.height(12.dp))
                    Text("최적화 단계", fontSize = 12.sp, fontWeight = FontWeight.Medium,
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
                                label = { Text(lv.label, fontSize = 12.sp) }
                            )
                        }
                    }
                    Text(level.note, fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp))

                    Spacer(Modifier.height(16.dp))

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
                        onClick = { benchPicker.launch(PickVisualMediaRequest(
                            ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth().height(50.dp)
                    ) { Text("단계별 성능 측정", fontSize = 15.sp, fontWeight = FontWeight.Medium) }

                    bench?.let { b ->
                        Spacer(Modifier.height(6.dp))
                        TextButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(b.asText()))
                                Toast.makeText(context, "측정표를 복사했습니다",
                                    Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("측정표 복사") }
                    }

                    if (original != null && bench == null) {
                        Spacer(Modifier.height(6.dp))
                        TextButton(
                            onClick = { original?.let { runOne(it) } },
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("다시 검사") }
                    }
                }
            }
        }
    }
}

/** 단계별 측정 결과 표 */
@Composable
private fun BenchPanel(b: BenchReport) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)
    ) {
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
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
        }
    }
}

private fun label(kind: String) = when (kind) {
    "card"   -> "카드번호"
    "rrn"    -> "주민번호"
    "face"   -> "얼굴"
    "digits" -> "숫자열"
    else     -> kind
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