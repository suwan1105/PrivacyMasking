package com.example.privacymaskingservice.pipeline

import android.graphics.Bitmap
import android.os.SystemClock

/**
 *
 * 탐지+마스킹 구간만 시간을 재. 디코딩·화면 표시를 빼야 최적화 전후 비교가 공정해져
 *
 * 한 장 처리 결과.
 * elapsedMs 는 "탐지 + 마스킹" 구간만 잰 값이다.
 * 사진 디코딩·화면 표시 시간은 빼야 최적화 전/후 비교가 공정해진다.
 */
data class MaskResult(
    val bitmap: Bitmap,
    val detections: List<Detection>,
    val elapsedMs: Long
)

object Pipeline {

    suspend fun run(
        src: Bitmap,
        useValidator: Boolean = true,
        scale: Float = 1f
    ): MaskResult {
        // 벽시계가 아니라 elapsedRealtime 을 쓰는 이유:
        // 기기 시간이 바뀌어도 영향을 받지 않고, 절전 구간도 포함해 실제 체감 시간을 잰다.
        val t0 = SystemClock.elapsedRealtime()

        val detections = Detector.detect(src, useValidator, scale)
        val masked = Masker.apply(src, detections)

        val elapsed = SystemClock.elapsedRealtime() - t0
        return MaskResult(masked, detections, elapsed)
    }
}