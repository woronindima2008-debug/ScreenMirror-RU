package ru.screenmirror.receiver

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Industrial Metro 2033-inspired Nixie clock.
 * Each numeral sits inside its own warm glass tube on a worn steel instrument panel.
 */
class MetroNixieClockView(context: Context) : View(context) {
    private val density = resources.displayMetrics.density
    private var timeText = "00:00:00"
    private var dateText = "СРЕДА • 23 ДЕКАБРЯ 2026"

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val body = RectF()
    private val tube = RectF()
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    fun update(now: Date) {
        timeText = SimpleDateFormat("HH:mm:ss", Locale("ru")).format(now)
        dateText = SimpleDateFormat("EEEE • d MMMM yyyy", Locale("ru"))
            .format(now).uppercase(Locale("ru"))
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val desiredWidth = (230f * density).toInt()
        val desiredHeight = (76f * density).toInt()
        setMeasuredDimension(
            resolveSize(desiredWidth, widthMeasureSpec),
            resolveSize(desiredHeight, heightMeasureSpec)
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val sx = width / 330f
        val sy = height / 104f
        canvas.save()
        canvas.scale(sx, sy)

        body.set(1f, 1f, 329f, 103f)
        paint.shader = LinearGradient(
            0f, 0f, 330f, 104f,
            intArrayOf(0xFF59636A.toInt(), 0xFF171D22.toInt(), 0xFF343C42.toInt(), 0xFF0B1014.toInt()),
            null, Shader.TileMode.CLAMP
        )
        paint.style = Paint.Style.FILL
        paint.clearShadowLayer()
        canvas.drawRoundRect(body, 13f, 13f, paint)

        paint.shader = null
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f
        paint.color = 0xFF879198.toInt()
        canvas.drawRoundRect(body, 13f, 13f, paint)
        paint.style = Paint.Style.FILL

        // Recessed black instrument face.
        val inner = RectF(7f, 7f, 323f, 97f)
        paint.shader = LinearGradient(0f, 7f, 0f, 97f,
            intArrayOf(0xFF10171C.toInt(), 0xFF05090C.toInt(), 0xFF20272B.toInt()),
            null, Shader.TileMode.CLAMP)
        canvas.drawRoundRect(inner, 9f, 9f, paint)
        paint.shader = null

        // Four visible case screws.
        val screwPoints = arrayOf(14f to 14f, 316f to 14f, 14f to 90f, 316f to 90f)
        for ((x, y) in screwPoints) {
            paint.color = 0xFF8A9296.toInt()
            canvas.drawCircle(x, y, 3.2f, paint)
            paint.color = 0xFF252C30.toInt()
            canvas.drawCircle(x, y, 1.8f, paint)
            paint.color = 0xFFB4BDC1.toInt()
            canvas.drawLine(x - 1.2f, y + 1.2f, x + 1.2f, y - 1.2f, paint)
        }

        paint.color = 0xFFB5A18A.toInt()
        paint.textSize = 7.5f
        paint.typeface = android.graphics.Typeface.create("sans-serif-condensed", android.graphics.Typeface.BOLD)
        canvas.drawText("METRO  •  CHRONOMETER  /  DMT-2033", 25f, 15f, paint)

        // Six Nixie tubes, separated by two glowing colon lamps.
        var x = 22f
        for (character in timeText) {
            if (character == ':') {
                paint.shader = RadialGradient(x + 5f, 43f, 8f,
                    intArrayOf(0xFFFFC16B.toInt(), 0xFFFF7A24.toInt(), 0x00FF7A24),
                    null, Shader.TileMode.CLAMP)
                canvas.drawCircle(x + 5f, 43f, 7f, paint)
                paint.shader = null
                paint.color = 0xFFFFB45C.toInt()
                paint.setShadowLayer(8f, 0f, 0f, 0xFFFF7A24.toInt())
                canvas.drawCircle(x + 5f, 36f, 1.8f, paint)
                canvas.drawCircle(x + 5f, 50f, 1.8f, paint)
                paint.clearShadowLayer()
                x += 17f
                continue
            }

            tube.set(x, 21f, x + 33f, 66f)
            paint.color = 0xFF69757B.toInt()
            canvas.drawRoundRect(tube, 9f, 9f, paint)
            val glass = RectF(x + 2f, 23f, x + 31f, 64f)
            paint.shader = LinearGradient(x, 22f, x + 33f, 64f,
                intArrayOf(0xFF3B2920.toInt(), 0xFF120E0C.toInt(), 0xFF291910.toInt()),
                null, Shader.TileMode.CLAMP)
            canvas.drawRoundRect(glass, 8f, 8f, paint)
            paint.shader = null
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1f
            paint.color = 0xFFB2A18E.toInt()
            canvas.drawRoundRect(glass, 8f, 8f, paint)
            paint.style = Paint.Style.FILL

            paint.shader = RadialGradient(x + 16f, 43f, 24f,
                intArrayOf(0x55FF9A42, 0x22FF7628, 0x00FF7628),
                null, Shader.TileMode.CLAMP)
            canvas.drawRoundRect(glass, 8f, 8f, paint)
            paint.shader = null

            textPaint.textSize = 29f
            textPaint.typeface = android.graphics.Typeface.create("monospace", android.graphics.Typeface.BOLD)
            textPaint.textAlign = Paint.Align.CENTER
            textPaint.color = 0xFFFFA34B.toInt()
            textPaint.setShadowLayer(13f, 0f, 0f, 0xFFFF6B20.toInt())
            // Center the glyph inside the actual glass tube (21f..66f), not near its lower edge.
            val tubeCenterY = (21f + 66f) / 2f
            val baseline = tubeCenterY - (textPaint.ascent() + textPaint.descent()) / 2f
            canvas.drawText(character.toString(), x + 16.5f, baseline, textPaint)
            textPaint.clearShadowLayer()

            // Small warm reflection at the top of the glass.
            paint.color = 0x66FFE0B4
            canvas.drawRoundRect(RectF(x + 7f, 25f, x + 13f, 27f), 1f, 1f, paint)
            x += 37f
        }

        // Engraved date plate beneath the tubes.
        val datePlate = RectF(25f, 73f, 305f, 93f)
        paint.color = 0xFF0A0E11.toInt()
        canvas.drawRoundRect(datePlate, 4f, 4f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 0.8f
        paint.color = 0xFF80664D.toInt()
        canvas.drawRoundRect(datePlate, 4f, 4f, paint)
        paint.style = Paint.Style.FILL
        paint.color = 0xFFE7C59B.toInt()
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = 9f
        paint.typeface = android.graphics.Typeface.create("sans-serif-condensed", android.graphics.Typeface.BOLD)
        canvas.drawText(dateText, 165f, 86.5f, paint)

        paint.color = 0xFFFF9A42.toInt()
        canvas.drawCircle(20f, 83f, 2f, paint)
        paint.color = 0xFF5C4634.toInt()
        canvas.drawCircle(310f, 83f, 2f, paint)
        canvas.restore()
    }
}
