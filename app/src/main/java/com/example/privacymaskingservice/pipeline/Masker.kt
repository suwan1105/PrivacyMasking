package com.example.privacymaskingservice.pipeline

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect

/**
 * 가리는 방식.
 *
 * BOX 가 기본값인 이유: 픽셀을 완전히 덮어 되돌릴 여지가 없다.
 * MOSAIC 은 사진의 분위기를 덜 해쳐 공유용으로 선호되지만,
 * 블록이 작으면 원래 글자가 유추될 수 있어 블록 크기를 충분히 크게 잡는다.
 */
enum class MaskStyle(val label: String) {
    BOX("검은 박스"),
    MOSAIC("모자이크")
}

object Masker {

    private val fill = Paint().apply {
        color = Color.BLACK
        style = Paint.Style.FILL
        isAntiAlias = true
    }

    /** 모자이크 한 칸이 대략 이 픽셀 수가 되도록 축소 배율을 정한다 */
    private const val MOSAIC_BLOCK = 12

    /**
     * 원본은 건드리지 않고 복사본 위에 마스킹한다.
     * 원본을 직접 수정하면 같은 사진을 최적화 단계별로 다시 돌릴 수 없다.
     */
    fun apply(
        src: Bitmap,
        detections: List<Detection>,
        style: MaskStyle = MaskStyle.BOX
    ): Bitmap {
        val out = src.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(out)

        for (d in detections) {
            // ML Kit 의 얼굴 상자는 이목구비 기준이라 머리카락·턱선이 밖으로 새어나온다.
            // 얼굴은 여유를 넉넉히, 텍스트는 글자 끝만 덮을 정도로 준다.
            val pad = if (d.kind == "face") 0.18f else 0.06f
            val dx = (d.rect.width() * pad).toInt()
            val dy = (d.rect.height() * pad).toInt()
            val r = Rect(
                (d.rect.left - dx).coerceAtLeast(0),
                (d.rect.top - dy).coerceAtLeast(0),
                (d.rect.right + dx).coerceAtMost(out.width),
                (d.rect.bottom + dy).coerceAtMost(out.height)
            )
            if (r.width() <= 0 || r.height() <= 0) continue

            when (style) {
                MaskStyle.BOX -> canvas.drawRect(r, fill)
                MaskStyle.MOSAIC -> mosaic(out, canvas, r)
            }
        }
        return out
    }

    /**
     * 해당 영역만 아주 작게 줄였다가 다시 키워 그린다.
     * 줄이는 과정에서 픽셀이 평균으로 뭉개지므로 원래 값이 사라진다.
     */
    private fun mosaic(bmp: Bitmap, canvas: Canvas, r: Rect) {
        val w = (r.width() / MOSAIC_BLOCK).coerceAtLeast(1)
        val h = (r.height() / MOSAIC_BLOCK).coerceAtLeast(1)
        val region = Bitmap.createBitmap(bmp, r.left, r.top, r.width(), r.height())
        val small = Bitmap.createScaledBitmap(region, w, h, true)   // 뭉개기
        val back = Bitmap.createScaledBitmap(small, r.width(), r.height(), false) // 계단 모양 유지
        canvas.drawBitmap(back, r.left.toFloat(), r.top.toFloat(), null)
        region.recycle(); small.recycle(); back.recycle()
    }
}