package com.example.privacymaskingservice.pipeline

/**
 * 최적화 단계.
 *
 * 성능 개선을 "했다"가 아니라 "어느 단계에서 몇 퍼센트 줄었다"로 남기기 위해,
 * 개선 항목을 하나씩 켤 수 있는 단계로 쪼개 두었다.
 * V0 를 기준선으로 두고 나머지 단계를 같은 입력으로 돌려 비교한다.
 *
 * 중요: V1·V3 의 축소 추론은 최종 판정까지 축소본으로 하므로 작은 글씨를 놓칠 수 있다.
 * 민감정보를 가리는 것이 목적인 이상 이 손실은 유출과 같으므로, 축소 단독 적용은
 * 비교를 위한 대조군으로만 두고 실제 사용 경로는 V4 를 기본으로 한다.
 *
 * - scale    : 1.0 이면 원본 해상도로 추론, 1.0 미만이면 축소본으로 추론
 * - parallel : 문자 인식과 얼굴 탐지를 동시에 실행할지 여부
 * - twoStage : 축소본으로 글자 위치만 찾고, 그 영역만 원본 화질로 다시 읽을지 여부
 */
enum class OptLevel(
    val label: String,
    val scale: Float,
    val parallel: Boolean,
    val twoStage: Boolean,
    val note: String
) {
    V0_BASELINE(
        label = "V0 기준",
        scale = 1.0f, parallel = false, twoStage = false,
        note = "원본 해상도, 문자 인식 후 얼굴 탐지를 순차 실행"
    ),
    V1_DOWNSCALE(
        label = "V1 축소",
        scale = 0.5f, parallel = false, twoStage = false,
        note = "0.5배 축소본으로 추론. 빠르지만 작은 글씨를 놓칠 수 있다"
    ),
    V2_PARALLEL(
        label = "V2 병렬",
        scale = 1.0f, parallel = true, twoStage = false,
        note = "원본 해상도, 두 모델을 동시에 실행. 정확도 손실 없음"
    ),
    V3_BOTH(
        label = "V3 축소+병렬",
        scale = 0.5f, parallel = true, twoStage = false,
        note = "축소와 병렬을 함께 적용. 축소의 손실은 그대로 남는다"
    ),
    V4_ROI(
        label = "V4 2단계",
        scale = 0.5f, parallel = true, twoStage = true,
        note = "축소본으로 글자 위치만 찾고 그 영역만 원본 화질로 재판독. 얼굴은 원본에서 탐지"
    );

    companion object {
        /** 비교의 기준이 되는 단계 */
        val baseline = V0_BASELINE

        /** 실제 사용 경로 — 측정에서 가장 빨랐고 탐지 건수도 기준선과 같았던 조합 */
        val recommended = V3_BOTH
    }
}
