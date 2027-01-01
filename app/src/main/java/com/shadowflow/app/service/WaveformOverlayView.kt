package com.shadowflow.app.service

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View

class WaveformOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var amplitudes: List<Float> = List(16) { 0.1f }
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val rect = RectF()

    fun updateAmplitudes(values: List<Float>) {
        amplitudes = if (values.isEmpty()) List(16) { 0.1f } else values.takeLast(16)
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0) {
            barPaint.shader = LinearGradient(
                0f,
                0f,
                w.toFloat(),
                0f,
                Color.parseColor("#6366F1"),
                Color.parseColor("#22D3EE"),
                Shader.TileMode.CLAMP
            )
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val count = amplitudes.size
        if (count == 0 || width <= 0 || height <= 0) return

        val spacing = width.toFloat() / count
        val barWidth = (spacing * 0.56f).coerceAtLeast(3f)
        val centerY = height / 2f
        val maxBarHeight = height * 0.88f
        val radius = barWidth / 2f

        for (i in 0 until count) {
            val level = amplitudes[i].coerceIn(0.08f, 1f)
            val barH = (maxBarHeight * level).coerceAtLeast(barWidth)
            val left = i * spacing + (spacing - barWidth) / 2f
            rect.set(left, centerY - barH / 2f, left + barWidth, centerY + barH / 2f)
            canvas.drawRoundRect(rect, radius, radius, barPaint)
        }
    }
}
