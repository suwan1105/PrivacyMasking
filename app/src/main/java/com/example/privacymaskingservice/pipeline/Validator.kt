package com.example.privacymaskingservice.pipeline

/**
 * OCR이 뽑은 텍스트가 실제로 가려야 할 민감정보인지 판별한다.
 * 정규식만 쓰면 형식이 같은 일반 숫자까지 잡히므로, 검증 단계를 따로 둔다.
 */
object Validator {

    // 13~19자리 숫자. OCR이 공백이나 하이픈을 섞어 읽는 경우가 많아 사이에 허용
    private val CARD = Regex("""\b(?:\d[ -]*?){13,19}\b""")

    // 주민등록번호: 앞 6자리 - 뒤 7자리
    private val RRN = Regex("""\b\d{6}[-\s]?\d{7}\b""")

    /**
     * Luhn 검사 : 카드번호의 마지막 자리는 앞자리들로부터 계산되는 검증용 숫자
     * 오른쪽 끝에서 한 칸 걸러 2배 하고, 두 자리가 되면 자릿수를 더한 뒤,
     * 전체 합이 10의 배수인지 확인한다.
     **/
    fun isValidCard(raw: String): Boolean {
        val digits = raw.filter { it.isDigit() }
        if (digits.length !in 13..19) return false

        var sum = 0
        var doubling = false

        for (i in digits.indices.reversed()) {
            var n = digits[i] - '0'
            if (doubling) {
                n *= 2
                if (n > 9) n -= 9   // 두 자리면 자릿수 합과 동일한 효과
            }
            sum += n
            doubling = !doubling
        }
        return sum % 10 == 0
    }

    /**
     * 텍스트 블록이 민감정보인지 판정한다.
     * @return "rrn" | "card" | null(민감정보 아님)
     */

    fun classify(text: String): String? {
        if (RRN.containsMatchIn(text)) return "rrn"

        val candidate = CARD.find(text)?.value
        if (candidate != null && isValidCard(candidate)) return "card"

        return null
    }
}