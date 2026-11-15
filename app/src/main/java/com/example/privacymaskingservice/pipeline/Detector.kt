package com.example.privacymaskingservice.pipeline

import android.graphics.Bitmap
import android.graphics.Rect
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.tasks.await

/**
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
     * @param useValidator true  = Luhn·형식 검증을 통과한 줄만 마스킹 (오탐 억제 ON)
     *                     false = 숫자가 6개 이상인 줄은 전부 마스킹 (검증 미적용 대조군)
     * @param level        최적화 단계. 축소 비율과 병렬 실행 여부가 여기서 결정된다.
     */
    suspend fun detect(
        src: Bitmap,
        useValidator: Boolean,
        level: OptLevel = OptLevel.V0_BASELINE
    ): List<Detection> {

        val scale = level.scale

        // 1) 추론 입력 만들기 — scale<1 이면 축소본을 쓴다
        val input = if (scale >= 1f) src else Bitmap.createScaledBitmap(
            src,
            (src.width * scale).toInt().coerceAtLeast(1),
            (src.height * scale).toInt().coerceAtLeast(1),
            true
        )
        // rotationDegrees = 0 : 이미 정방향으로 디코딩된 비트맵을 넣기 때문
        val image = InputImage.fromBitmap(input, 0)

        // 2) 두 모델 실행.
        //    순차 실행에서는 문자 인식이 끝나야 얼굴 탐지가 시작되지만,
        //    두 작업은 서로의 결과를 쓰지 않으므로 기다릴 이유가 없다.
        //    ML Kit 은 각자 자기 스레드에서 돌기 때문에 동시에 던져 두고 함께 받으면
        //    둘 중 긴 쪽의 시간만 들게 된다.
        val found = mutableListOf<Detection>()
        if (level.parallel) {
            coroutineScope {
                val textJob = async { textRecognizer.process(image).await() }
                val faceJob = async { faceDetector.process(image).await() }
                found += textDetections(textJob.await(), useValidator)
                found += faceJob.await().map { Detection(it.boundingBox, "face") }
            }
        } else {
            found += textDetections(textRecognizer.process(image).await(), useValidator)
            found += faceDetector.process(image).await().map { Detection(it.boundingBox, "face") }
        }

        // 3) 축소본에서 나온 좌표를 원본 좌표로 환산.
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

    /**
     * 인식된 텍스트를 줄 단위로 훑어 민감정보인 줄만 고른다.
     * 블록 단위로 하면 주변 문장까지 통째로 가려져 과잉 마스킹이 되고,
     * 단어 단위로 하면 카드번호가 토막나 Luhn 검증에 필요한 자릿수가 모이지 않는다.
     */
    private fun textDetections(
        text: com.google.mlkit.vision.text.Text,
        useValidator: Boolean
    ): List<Detection> {
        val out = mutableListOf<Detection>()
        for (block in text.textBlocks) {
            for (line in block.lines) {
                val box = line.boundingBox ?: continue
                val kind = if (useValidator) {
                    Validator.classify(line.text)
                } else {
                    // 대조군: 자릿수만 보고 판단 → 주문번호·금액 같은 것도 걸린다(= 오탐)
                    if (line.text.count { it.isDigit() } >= 6) "digits" else null
                }
                if (kind != null) out += Detection(box, kind)
            }
        }
        return out
    }
}