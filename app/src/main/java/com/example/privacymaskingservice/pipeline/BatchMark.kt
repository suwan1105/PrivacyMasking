package com.example.privacymaskingservice.pipeline

import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock

/** 여러 장 마스킹 결과 요약 */
data class BatchMaskResult(
    val total: Int,
    val saved: Int,
    val detections: Map<String, Int>,
    val elapsedMs: Long,
    val preview: Bitmap?        // 마지막 장 — 화면에 보여줄 용도
) {
    val totalDetections: Int get() = detections.values.sum()
}

/**
 * 고른 사진을 한 번에 마스킹해 갤러리에 저장한다.
 *
 * 수동 편집 방식의 가장 큰 비용은 사진마다 확대하고 칠하는 과정을 반복하는 데 있다.
 * 장수에 비례해 사람의 작업 시간이 늘어나는 구조를 없애는 것이 이 기능의 목적이므로,
 * 선택 이후에는 사용자의 개입 없이 끝까지 진행한다.
 */
object BatchMask {

    suspend fun <T> run(
        context: Context,
        items: List<T>,
        useValidator: Boolean,
        level: OptLevel,
        style: MaskStyle,
        decode: (T) -> Bitmap,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): BatchMaskResult {

        val t0 = SystemClock.elapsedRealtime()
        val counts = mutableMapOf<String, Int>()
        var saved = 0
        var preview: Bitmap? = null

        for ((i, item) in items.withIndex()) {
            val src = decode(item)
            val r = Pipeline.run(src, useValidator, level, style)

            for (d in r.detections) counts[d.kind] = (counts[d.kind] ?: 0) + 1
            if (Saver.saveToGallery(context, r.bitmap, "masked_${System.currentTimeMillis()}_$i") != null) {
                saved++
            }

            // 마지막 장만 화면에 남기고 나머지는 즉시 놓아준다.
            // 수십 장을 들고 있으면 메모리가 터진다.
            preview?.recycle()
            preview = r.bitmap
            src.recycle()

            onProgress(i + 1, items.size)
        }

        return BatchMaskResult(
            total = items.size,
            saved = saved,
            detections = counts,
            elapsedMs = SystemClock.elapsedRealtime() - t0,
            preview = preview
        )
    }
}