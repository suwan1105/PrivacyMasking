package com.example.privacymaskingservice.pipeline  // ← 네 패키지명으로

import org.junit.Test

class ValidatorTest {

    @Test
    fun 민감정보_판별_확인() {
        // 전부 테스트용 더미 번호 — 실제 카드/주민번호 아님
        val cases = listOf(
            "4539148803436467",            // Luhn 통과 형식 → card
            "4539 1488 0343 6467",         // 공백이 섞여도 잡혀야 함
            "1234567890123456",            // 16자리지만 Luhn 실패 → 없음
            "주문번호 2024031500012345",    // 일반 번호 → 없음
            "901010-1234567",              // 주민번호 형식 → rrn
            "결제금액 15,000원",            // 민감정보 없음 → 없음
        )

        cases.forEach { t ->
            println("${Validator.classify(t) ?: "없음"}  ←  $t")
        }
    }

    @Test
    fun 정규식만_vs_Luhn추가_비교() {
        // 카드번호 자릿수에만 맞는 숫자들 — 실제 카드는 하나도 없음
        val 비카드번호 = listOf(
            "1234567890123456",          // 단순 연속 숫자
            "주문번호 2024031500012345",  // 주문번호
            "9999888877776666",          // 임의 숫자
        )

        val 정규식 = Regex("""\b(?:\d[ -]*?){13,19}\b""")

        비카드번호.forEach { t ->
            // 정규식만 적용했을 때 — 형식만 맞으면 전부 카드로 판정된다
            val 정규식판정 = 정규식.containsMatchIn(t)
            // Luhn까지 적용했을 때 — 검증식을 통과한 것만 남는다
            val 최종판정 = Validator.classify(t) == "card"

            println("정규식만: $정규식판정 / Luhn추가: $최종판정  ←  $t")
        }
    }
}