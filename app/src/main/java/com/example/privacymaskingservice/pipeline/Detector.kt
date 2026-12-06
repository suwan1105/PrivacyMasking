package com.example.privacymaskingservice.pipeline

import android.graphics.Bitmap
import android.graphics.Rect
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.tasks.await

/**
 * 탐지된 영역 하나.
 * rect : 항상 "원본 이미지 좌표계" 기준 (축소 추론을 했어도 환산 후 값)
 * kind : "card" / "rrn" / "digits" / "face"
 */
data class Detection(val rect: Rect, val kind: String)

object Detector {

    // 인식기는 생성 비용이 크므로 한 번만 만들어 재사용한다.
    private val textRecognizer =
        TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build())

    private val faceDetector = FaceDetection.getClient(
        FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
            .build()
    )

    /** ROI 를 잡을 때 블록 둘레에 줄 여유 (원본 픽셀) */
    private const val ROI_PAD = 24

    /**
     * ROI 면적이 원본의 이 비율을 넘으면 2단계로 쪼개는 이득이 없다.
     * 영수증을 화면에 꽉 채워 찍은 사진이 그런 경우로, 잘라 봐야 원본 전체와 같고
     * 자르고 합치는 비용만 더 든다. 그럴 땐 원본 한 번으로 끝낸다.
     */
    private const val ROI_AREA_LIMIT = 0.6f

    suspend fun detect(
        src: Bitmap,
        useValidator: Boolean,
        level: OptLevel = OptLevel.V0_BASELINE
    ): List<Detection> =
        if (level.twoStage) detectTwoStage(src, useValidator, level)
        else detectSingle(src, useValidator, level)

    // ── 한 번에 끝내는 경로 (V0~V3) ──────────────────────────────
    private suspend fun detectSingle(
        src: Bitmap,
        useValidator: Boolean,
        level: OptLevel
    ): List<Detection> {
        val scale = level.scale
        val input = if (scale >= 1f) src else downscale(src, scale)
        val image = InputImage.fromBitmap(input, 0)

        val found = mutableListOf<Detection>()
        if (level.parallel) {
            // 두 작업은 서로의 결과를 쓰지 않으므로 동시에 던져 두고 함께 받는다.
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

        if (scale >= 1f) return found
        // 축소본 좌표를 원본 기준으로 되돌린다. 빠뜨리면 박스가 엉뚱한 자리에 찍힌다.
        val inv = 1f / scale
        return found.map { Detection(scaleRect(it.rect, inv), it.kind) }
    }

    // ── 2단계 경로 (V4) ─────────────────────────────────────────
    /**
     * 1단계는 축소본으로 "글자가 어디 있는지"만 본다. 읽어낸 내용은 쓰지 않는다.
     * 2단계에서 그 영역만 원본에서 잘라 다시 읽고, 판정은 2단계 결과로만 한다.
     * 최종 판정이 항상 원본 화질에서 이뤄지므로 축소로 인한 누락이 생기지 않는다.
     *
     * 얼굴은 OCR 보다 가벼워 쪼갤 이유가 없으므로 처음부터 원본에서 탐지한다.
     */
    private suspend fun detectTwoStage(
        src: Bitmap,
        useValidator: Boolean,
        level: OptLevel
    ): List<Detection> {
        val scale = level.scale
        val small = downscale(src, scale)
        val inv = 1f / scale

        val found = mutableListOf<Detection>()
        var blocks: List<Rect> = emptyList()

        coroutineScope {
            val scanJob = async { textRecognizer.process(InputImage.fromBitmap(small, 0)).await() }
            val faceJob = async { faceDetector.process(InputImage.fromBitmap(src, 0)).await() }

            // 1단계: 줄이 아니라 블록 단위로 받는다. 블록이 줄보다 커서
            // 작은 글씨도 덩어리로는 축소본에 남아 있을 가능성이 높다.
            blocks = scanJob.await().textBlocks
                .mapNotNull { it.boundingBox }
                .map { scaleRect(it, inv) }

            found += faceJob.await().map { Detection(it.boundingBox, "face") }
        }

        if (blocks.isEmpty()) return found      // 글자가 없는 사진

        val rois = mergeRects(blocks, ROI_PAD, src.width, src.height)
        val roiArea = rois.sumOf { it.width().toLong() * it.height().toLong() }
        val fullArea = src.width.toLong() * src.height.toLong()

        if (roiArea > fullArea * ROI_AREA_LIMIT) {
            // 글자가 화면 대부분을 덮고 있어 쪼개는 이득이 없다 → 원본 한 번으로
            val whole = textRecognizer.process(InputImage.fromBitmap(src, 0)).await()
            found += textDetections(whole, useValidator)
            return found
        }

        // 2단계: ROI 만 원본 화질로 다시 읽는다
        for (roi in rois) {
            if (roi.width() < 8 || roi.height() < 8) continue
            val crop = Bitmap.createBitmap(src, roi.left, roi.top, roi.width(), roi.height())
            val text = textRecognizer.process(InputImage.fromBitmap(crop, 0)).await()
            // 잘라낸 조각 안의 좌표이므로 ROI 의 왼쪽 위 좌표를 더해 원본 기준으로 옮긴다
            found += textDetections(text, useValidator).map {
                Detection(
                    Rect(it.rect.left + roi.left, it.rect.top + roi.top,
                        it.rect.right + roi.left, it.rect.bottom + roi.top),
                    it.kind
                )
            }
            crop.recycle()
        }
        small.recycle()
        return found
    }

    // ── 공통 ────────────────────────────────────────────────────
    private fun downscale(src: Bitmap, scale: Float): Bitmap =
        Bitmap.createScaledBitmap(
            src,
            (src.width * scale).toInt().coerceAtLeast(1),
            (src.height * scale).toInt().coerceAtLeast(1),
            true
        )

    private fun scaleRect(r: Rect, f: Float) = Rect(
        (r.left * f).toInt(), (r.top * f).toInt(),
        (r.right * f).toInt(), (r.bottom * f).toInt()
    )

    /** 가까운 사각형끼리 합쳐 재판독할 영역 수를 줄인다 */
    private fun mergeRects(rects: List<Rect>, pad: Int, w: Int, h: Int): List<Rect> {
        val out = mutableListOf<Rect>()
        for (r in rects) {
            val e = Rect(
                (r.left - pad).coerceIn(0, w), (r.top - pad).coerceIn(0, h),
                (r.right + pad).coerceIn(0, w), (r.bottom + pad).coerceIn(0, h)
            )
            if (e.width() <= 0 || e.height() <= 0) continue
            out += e
        }
        // 합치고 나면 또 겹칠 수 있으므로 더 합쳐질 게 없을 때까지 돈다
        var changed = true
        while (changed) {
            changed = false
            outer@ for (i in out.indices) {
                for (j in i + 1 until out.size) {
                    if (Rect.intersects(out[i], out[j])) {
                        out[i].union(out[j])
                        out.removeAt(j)
                        changed = true
                        break@outer
                    }
                }
            }
        }
        return out
    }

    /**
     * 인식된 텍스트를 줄 단위로 훑어 민감정보인 줄만 고른다.
     * 블록 단위로 하면 주변 문장까지 통째로 가려져 과잉 마스킹이 되고,
     * 단어 단위로 하면 카드번호가 토막나 Luhn 검증에 필요한 자릿수가 모이지 않는다.
     */
    private fun textDetections(text: Text, useValidator: Boolean): List<Detection> {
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