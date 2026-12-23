package ru.screenmirror.receiver

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import kotlin.math.ceil

/** Compact TV status chip with a genuinely level-filled battery icon. */
class BatteryStatusView(context: Context, private val label: String) : View(context) {
    private val density = resources.displayMetrics.density
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFE7F7FF.toInt()
        textSize = 14f * density
        typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
    }
    private val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.7f * density
        color = 0xFFE7F7FF.toInt()
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val chipPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = 0xE8173554.toInt() }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = density
        color = 0xFF38C8FF.toInt()
    }
    private var level: Int? = null
    private val corner = 14f * density
    private val heightPx = 42f * density
    private val iconWidth = 25f * density
    private val iconHeight = 13f * density
    private val leftPad = 13f * density
    private val gap = 8f * density
    private val rightPad = 13f * density

    init {
        isFocusable = false
        isClickable = false
        contentDescription = "$label: ожидаем данные"
        setLevel(null)
    }

    fun setLevel(value: Int?) {
        level = value?.coerceIn(0, 100)
        val state = level?.let { "$it%" } ?: "нет данных"
        contentDescription = "$label: $state"
        requestLayout()
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val percent = level?.let { "$it%" } ?: "нет данных"
        val width = ceil(leftPad + iconWidth + gap + textPaint.measureText(label) +
            7f * density + textPaint.measureText(percent) + rightPad).toInt()
        setMeasuredDimension(resolveSize(width, widthMeasureSpec), resolveSize(heightPx.toInt(), heightMeasureSpec))
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        canvas.drawRoundRect(RectF(0f, 0f, w, h), corner, corner, chipPaint)
        canvas.drawRoundRect(RectF(density / 2f, density / 2f, w - density / 2f, h - density / 2f),
            corner, corner, borderPaint)

        val iconLeft = leftPad
        val iconTop = (h - iconHeight) / 2f
        val body = RectF(iconLeft, iconTop, iconLeft + iconWidth - 3f * density, iconTop + iconHeight)
        val terminal = RectF(body.right + density, iconTop + 3.8f * density,
            body.right + 3.5f * density, iconTop + 9.2f * density)
        canvas.drawRoundRect(body, 2f * density, 2f * density, outlinePaint)
        canvas.drawRoundRect(terminal, density, density, outlinePaint)

        val current = level
        if (current != null && current > 0) {
            fillPaint.color = when {
                current >= 100 -> 0xFF35E27B.toInt()
                current <= 15 -> 0xFFFF5B61.toInt()
                current <= 30 -> 0xFFFFC45B.toInt()
                else -> 0xFF38C8FF.toInt()
            }
            val innerLeft = body.left + 2.5f * density
            val innerTop = body.top + 2.5f * density
            val innerRight = innerLeft + (body.width() - 5f * density) * (current / 100f)
            val innerBottom = body.bottom - 2.5f * density
            if (innerRight > innerLeft) canvas.drawRoundRect(
                RectF(innerLeft, innerTop, innerRight, innerBottom), density, density, fillPaint
            )
        }

        val baseline = h / 2f - (textPaint.ascent() + textPaint.descent()) / 2f
        var x = iconLeft + iconWidth + gap
        canvas.drawText(label, x, baseline, textPaint)
        x += textPaint.measureText(label) + 7f * density
        canvas.drawText(current?.let { "$it%" } ?: "нет данных", x, baseline, textPaint)
    }
}
