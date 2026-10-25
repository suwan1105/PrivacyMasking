package com.example.privacymaskingservice.pipeline

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect

object Masker {

    private val fill = Paint().apply {
        color = Color.BLACK
        style = Paint.Style.FILL
        isAntiAlias = true
    }

    /**
     *
     * 얼굴 박스에 18% 여유를 줘. ML Kit 얼굴 박스는 이목구비 기준이라 머리카락·턱이 밖으로 새어나와
     *
     * 원본은 건드리지 않고, 복사본 위에 검은 박스를 그려 돌려준다.
     * (원본을 직접 수정하면 "최적화 전/후" 를 같은 사진으로 두 번 돌릴 수 없다)
     */
    fun apply(src: Bitmap, detections: List<Detection>): Bitmap {
        val out = src.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(out)

        for (d in detections) {
            // ML Kit 의 얼굴 박스는 이목구비 기준이라 머리카락·턱선이 밖으로 새어나온다.
            // 얼굴은 여유를 넉넉히, 텍스트는 글자 끝만 살짝 덮을 정도로 준다.
            val pad = if (d.kind == "face") 0.18f else 0.06f
            val dx = (d.rect.width() * pad).toInt()
            val dy = (d.rect.height() * pad).toInt()

            // 여유를 준 뒤 이미지 밖으로 나가지 않도록 잘라낸다
            val r = Rect(
                (d.rect.left - dx).coerceAtLeast(0),
                (d.rect.top - dy).coerceAtLeast(0),
                (d.rect.right + dx).coerceAtMost(out.width),
                (d.rect.bottom + dy).coerceAtMost(out.height)
            )
            canvas.drawRect(r, fill)
        }
        return out
    }
}