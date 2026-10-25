package com.example.privacymaskingservice.pipeline

import android.graphics.Bitmap
import android.graphics.Rect
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import kotlinx.coroutines.tasks.await

/**
 *
 * 텍스트는 줄 단위로 판정해. 블록 단위로 하면 민감정보 옆 문장까지 통째로 가려져서 과잉 마스킹이 돼. useValidator=false면
 * "숫자 6개 이상인 줄"을 전부 가리는 대조군으로 동작하고, 이게 9쪽 오탐 비교표의 "검증 미적용" 열
 *
 * 탐지된 영역 하나.
 * rect : 항상 "원본 이미지 좌표계" 기준 (축소 추론을 했어도 환산 후 값)
 * kind : "card" / "rrn" / "digits" / "face" — 통계와 로그에 쓴다
 */
data class Detection(val rect: Rect, val kind: String)

object Detector {

    // 인식기는 생성 비용이 크므로 한 번만 만들어 재사용한다.
    private val textRecognizer =
        TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build())

    private val faceDetector = FaceDetection.getClient(
        FaceDetectorOptions.Builder()
            // 시연에서는 랜드마크·표정 분류가 필요 없고 속도가 중요하므로 FAST
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
            .build()
    )

    /**
     * @param useValidator true  = Luhn/주민번호 규칙으로 검증한 줄만 마스킹 (오탐 억제 ON)
     *                     false = 숫자가 6개 이상인 줄은 전부 마스킹 (검증 미적용 — 비교용 대조군)
     * @param scale        1f 미만이면 축소본으로 추론해 속도를 번다. 좌표는 원본 기준으로 되돌린다.
     */
    suspend fun detect(
        src: Bitmap,
        useValidator: Boolean,
        scale: Float = 1f
    ): List<Detection> {

        // 1) 추론 입력 만들기 — scale<1 이면 축소본을 쓴다
        val input = if (scale >= 1f) src else Bitmap.createScaledBitmap(
            src,
            (src.width * scale).toInt().coerceAtLeast(1),
            (src.height * scale).toInt().coerceAtLeast(1),
            true
        )
        // rotationDegrees = 0 : 이미 정방향으로 디코딩된 비트맵을 넣기 때문
        val image = InputImage.fromBitmap(input, 0)

        val found = mutableListOf<Detection>()

        // 2) 텍스트 인식 — 줄(line) 단위로 판정한다.
        //    블록 단위로 하면 민감정보가 아닌 주변 문장까지 통째로 가려져 과잉 마스킹이 된다.
        val text = textRecognizer.process(image).await()
        for (block in text.textBlocks) {
            for (line in block.lines) {
                val box = line.boundingBox ?: continue
                val kind = if (useValidator) {
                    // Validator 가 null 을 주면 민감정보가 아니라고 본다
                    Validator.classify(line.text)
                } else {
                    // 대조군: 자릿수만 보고 판단 → 주문번호·금액 같은 것도 걸린다(= 오탐)
                    if (line.text.count { it.isDigit() } >= 6) "digits" else null
                }
                if (kind != null) found += Detection(box, kind)
            }
        }

        // 3) 얼굴 탐지 — 같은 입력 이미지를 재사용
        val faces = faceDetector.process(image).await()
        for (face in faces) {
            found += Detection(face.boundingBox, "face")
        }


        /*
        * Detector의 scale — 축소본으로 추론하고 좌표를 다시 원본 기준으로 환산해.
        * 이 환산 빠뜨리면 박스가 엉뚱한 데 찍히는데, 그게 제일 흔한 버그야
        * */

        // 4) 축소본에서 나온 좌표를 원본 좌표로 환산.
        //    이 환산을 빠뜨리면 마스킹이 엉뚱한 자리에 찍힌다.
        if (scale >= 1f) return found
        val inv = 1f / scale
        return found.map { d ->
            Detection(
                Rect(
                    (d.rect.left * inv).toInt(),
                    (d.rect.top * inv).toInt(),
                    (d.rect.right * inv).toInt(),
                    (d.rect.bottom * inv).toInt()
                ),
                d.kind
            )
        }
    }
}