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
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.example.privacymaskingservice.pipeline.MaskResult
import com.example.privacymaskingservice.pipeline.Pipeline
import com.example.privacymaskingservice.pipeline.Saver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** 발표 자료(흑백 톤)와 맞춘 색. 기본 보라색 테마를 덮어쓴다. */
private val AppColors = lightColorScheme(
    primary          = Color(0xFF111111),
    onPrimary        = Color.White,
    secondary        = Color(0xFF444444),
    background       = Color(0xFFF7F7F7),
    onBackground     = Color(0xFF111111),
    surface          = Color.White,
    onSurface        = Color(0xFF111111),
    surfaceVariant   = Color(0xFFEFEFEF),
    onSurfaceVariant = Color(0xFF5A5A5A),
    outline          = Color(0xFFDDDDDD),
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = AppColors) { MaskingScreen() }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MaskingScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var original by remember { mutableStateOf<Bitmap?>(null) }
    var result by remember { mutableStateOf<MaskResult?>(null) }
    var busy by remember { mutableStateOf(false) }
    var showOriginal by remember { mutableStateOf(false) }   // 원본/결과 전환

    // 시연용 토글 2개
    var useValidator by remember { mutableStateOf(true) }
    var optimize by remember { mutableStateOf(false) }

    // 촬영 결과를 받을 임시 파일의 Uri. 촬영 직전에 만든다.
    var pendingCaptureUri by remember { mutableStateOf<Uri?>(null) }

    /** 비트맵을 받아 바로 파이프라인까지 돌린다 — "찍자마자 가려지는" 동작의 핵심 */
    fun runOn(bitmap: Bitmap) {
        original = bitmap
        showOriginal = false
        scope.launch {
            busy = true
            result = withContext(Dispatchers.Default) {
                Pipeline.run(bitmap, useValidator, if (optimize) 0.5f else 1f)
            }
            busy = false
        }
    }

    // 갤러리에서 고르기
    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true
            val bmp = withContext(Dispatchers.IO) { decode(context, uri) }
            busy = false
            runOn(bmp)
        }
    }

    // 카메라로 촬영 — 시스템 카메라 앱을 띄우므로 CAMERA 권한이 필요 없다
    val camera = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCaptureUri
        if (!success || uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true
            val bmp = withContext(Dispatchers.IO) { decode(context, uri) }
            busy = false
            runOn(bmp)   // 촬영이 끝나면 버튼을 누르지 않아도 바로 검사
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        "민감정보 자동 마스킹",
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp
                    )
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { inset ->
        Column(Modifier.padding(inset).fillMaxSize()) {

            // ── 이미지 영역: 남는 공간을 전부 차지해 위쏠림을 없앤다 ──────────────
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                val shown = if (showOriginal) original else (result?.bitmap ?: original)
                when {
                    busy -> CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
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
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            // ── 결과 요약 ────────────────────────────────────────────────
            result?.let { r ->
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("${r.elapsedMs} ms",
                            fontSize = 26.sp, fontWeight = FontWeight.Bold)
                        Text("처리 시간", fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("${r.detections.size}건",
                            fontSize = 26.sp, fontWeight = FontWeight.Bold)
                        // 종류별 개수 — 오탐 비교할 때 이 줄을 읽어주면 된다
                        val detail = r.detections.groupingBy { it.kind }.eachCount()
                            .entries.joinToString(" · ") { "${label(it.key)} ${it.value}" }
                        Text(if (detail.isEmpty()) "탐지 없음" else detail,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

                // 원본 / 결과 전환 — 시연에서 전후를 비교해 보여주는 용도
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = !showOriginal,
                        onClick = { showOriginal = false },
                        label = { Text("마스킹 결과") }
                    )
                    FilterChip(
                        selected = showOriginal,
                        onClick = { showOriginal = true },
                        label = { Text("원본") }
                    )
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = {
                        val uri = Saver.saveToGallery(
                            context, r.bitmap, "masked_${System.currentTimeMillis()}"
                        )
                        Toast.makeText(context,
                            if (uri != null) "갤러리에 저장했습니다" else "저장 실패",
                            Toast.LENGTH_SHORT).show()
                    }) { Text("저장") }
                }
            }

            // ── 조작부: 아래에 고정해 화면이 위로 쏠리지 않게 한다 ──────────────
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                tonalElevation = 2.dp,
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
            ) {
                Column(Modifier.padding(20.dp)) {

                    ToggleRow("검증 적용", "Luhn·형식 검증으로 오탐을 줄입니다",
                        useValidator) { useValidator = it }
                    Spacer(Modifier.height(4.dp))
                    ToggleRow("최적화", "축소 추론으로 처리 시간을 줄입니다",
                        optimize) { optimize = it }

                    Spacer(Modifier.height(16.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = {
                                picker.launch(PickVisualMediaRequest(
                                    ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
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

                    // 사진이 들어오면 자동으로 한 번 검사되므로, 이 버튼은 토글을 바꾼 뒤 다시 돌릴 때 쓴다
                    if (original != null) {
                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = { original?.let { runOn(it) } },
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth().height(52.dp)
                        ) { Text("다시 검사", fontSize = 16.sp) }
                    }
                }
            }
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    desc: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text(desc, fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

/** 내부 라벨을 화면에 보여줄 한국어로 바꾼다 */
private fun label(kind: String) = when (kind) {
    "card"   -> "카드번호"
    "rrn"    -> "주민번호"
    "face"   -> "얼굴"
    "digits" -> "숫자열"
    else     -> kind
}

/**
 * 촬영 결과를 저장할 임시 파일의 Uri 를 만든다.
 * 캐시 폴더에 두기 때문에 갤러리를 더럽히지 않고, FileProvider 로 감싸야
 * 카메라 앱에 쓰기 권한을 넘길 수 있다.
 */
private fun newCaptureUri(context: Context): Uri {
    val dir = File(context.cacheDir, "captures").apply { mkdirs() }
    val file = File(dir, "capture_${System.currentTimeMillis()}.jpg")
    return FileProvider.getUriForFile(
        context, "${context.packageName}.fileprovider", file
    )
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