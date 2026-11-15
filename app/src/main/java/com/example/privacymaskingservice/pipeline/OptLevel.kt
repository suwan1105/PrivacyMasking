package com.example.privacymaskingservice.pipeline

/**
 * 최적화
 *
 * 성능 개선을 "했다"가 아니라 "어느 단계에서 몇 퍼센트 줄었다"로 남기기 위해,
 * 개선 항목을 하나씩 켤 수 있는 단계로 쪼개 두었다.
 * V0 를 기준선으로 두고 나머지 단계를 같은 입력으로 돌려 비교한다.
 *
 * - scale    : 1.0 이면 원본 해상도로 추론, 1.0 미만이면 축소본으로 추론 후 좌표를 환산
 * - parallel : 문자 인식과 얼굴 탐지를 동시에 실행할지 여부
 */
enum class OptLevel(
    val label: String,
    val scale: Float,
    val parallel: Boolean,
    val note: String
) {
    V0_BASELINE(
        label = "V0 기준",
        scale = 1.0f,
        parallel = false,
        note = "원본 해상도, 문자 인식 후 얼굴 탐지를 순차 실행"
    ),
    V1_DOWNSCALE(
        label = "V1 축소",
        scale = 0.5f,
        parallel = false,
        note = "0.5배 축소본으로 추론하고 좌표를 원본 기준으로 환산"
    ),
    V2_PARALLEL(
        label = "V2 병렬",
        scale = 1.0f,
        parallel = true,
        note = "원본 해상도, 두 모델을 동시에 실행"
    ),
    V3_BOTH(
        label = "V3 축소+병렬",
        scale = 0.5f,
        parallel = true,
        note = "축소 추론과 병렬 실행을 함께 적용"
    );

    companion object {
        /** 비교의 기준이 되는 단계 */
        val baseline = V0_BASELINE
    }
}