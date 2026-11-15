package com.example.privacymaskingservice.pipeline

import android.graphics.Bitmap

/** 한 최적화 단계의 측정 결과 */
data class LevelStat(
    val level: OptLevel,
    val samples: List<Long>,      // 회차별 "전체 이미지 추론 시간 합계"
    val detections: Int           // 마지막 회차의 탐지 건수 (정확도 유지 확인용)
) {
    val avgMs: Long get() = if (samples.isEmpty()) 0 else samples.sum() / samples.size
    val minMs: Long get() = samples.minOrNull() ?: 0
    val maxMs: Long get() = samples.maxOrNull() ?: 0
}

/** 단계별 비교 보고 */
data class BenchReport(
    val imageCount: Int,
    val repeats: Int,
    val stats: List<LevelStat>
) {
    private val baseMs: Long =
        stats.firstOrNull { it.level == OptLevel.baseline }?.avgMs ?: 0

    /** 기준선 대비 몇 퍼센트 줄었는지. 음수면 오히려 느려진 것. */
    fun gainPercent(s: LevelStat): Int =
        if (baseMs == 0L) 0 else (((baseMs - s.avgMs) * 100.0) / baseMs).toInt()

    /** 장당 평균 — 이미지 수가 다른 측정끼리 비교할 때 쓴다 */
    fun perImageMs(s: LevelStat): Long =
        if (imageCount == 0) 0 else s.avgMs / imageCount

    /** 보고서에 그대로 붙여넣을 수 있는 표 */
    fun asText(): String = buildString {
        appendLine("평가 이미지 ${imageCount}장 · 유효 회차 ${repeats}회 (첫 회 제외)")
        appendLine()
        appendLine("단계 | 합계(ms) | 장당(ms) | 개선율 | 탐지")
        for (s in stats) {
            val gain = gainPercent(s)
            val g = if (s.level == OptLevel.baseline) "기준" else "${gain}%"
            appendLine("${s.level.label} | ${s.avgMs} | ${perImageMs(s)} | $g | ${s.detections}건")
        }
        appendLine()
        for (s in stats) appendLine("${s.level.label}: ${s.level.note}")
    }
}

object Benchmark {

    /**
     * 같은 이미지 묶음을 최적화 단계별로 돌려 시간을 비교한다.
     *
     * 첫 회차를 버리는 이유: 첫 실행에는 ML Kit 모델 초기화 시간이 섞여
     * 기준선만 과장되게 느려지고, 그러면 개선율이 실제보다 좋게 나온다.
     *
     * @param repeats    버릴 첫 회를 뺀 유효 측정 횟수
     * @param decode     Uri 등을 비트맵으로 바꾸는 함수 (디코딩은 화면 쪽 관심사)
     */
    suspend fun <T> run(
        items: List<T>,
        useValidator: Boolean,
        repeats: Int = 3,
        levels: List<OptLevel> = OptLevel.values().toList(),
        decode: (T) -> Bitmap,
        onProgress: (done: Int, total: Int, label: String) -> Unit = { _, _, _ -> }
    ): BenchReport {

        val total = levels.size * (repeats + 1)
        var done = 0
        val stats = mutableListOf<LevelStat>()

        for (level in levels) {
            val samples = mutableListOf<Long>()
            var lastDetections = 0

            // 0회차는 워밍업이라 버린다
            for (pass in 0..repeats) {
                var sum = 0L
                var count = 0
                for (item in items) {
                    val bitmap = decode(item)
                    val r = Pipeline.run(bitmap, useValidator, level)
                    sum += r.elapsedMs
                    count += r.detections.size
                    // 다음 장을 위해 바로 놓아준다. 수십 장을 들고 있으면 메모리가 터진다.
                    if (bitmap != r.bitmap) bitmap.recycle()
                    r.bitmap.recycle()
                }
                if (pass > 0) {
                    samples += sum
                    lastDetections = count
                }
                done++
                onProgress(done, total, "${level.label} ${pass}/${repeats}")
            }
            stats += LevelStat(level, samples, lastDetections)
        }
        return BenchReport(items.size, repeats, stats)
    }
}