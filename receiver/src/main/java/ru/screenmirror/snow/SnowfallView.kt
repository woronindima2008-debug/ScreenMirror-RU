package ru.screenmirror.snow

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import kotlin.random.Random

/**
 * Lightweight decorative snowfall. Flakes are non-interactive and never take
 * focus. During mirroring they remain inside the reserved side bands.
 */
class SnowfallView(context: Context) : View(context) {
    private data class Flake(
        var x: Float,
        var y: Float,
        val radius: Float,
        val speed: Float,
        val drift: Float
    )

    private val density = resources.displayMetrics.density
    private val random = Random(7319)
    private val flakes = List(14) {
        Flake(
            random.nextFloat(),
            random.nextFloat(),
            (2.0f + random.nextFloat() * 1.0f) * density,
            (34f + random.nextFloat() * 22f) * density,
            (-2f + random.nextFloat() * 4f) * density
        )
    }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xAADDF7FF.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 0.85f * density
        strokeCap = Paint.Cap.ROUND
    }
    private var previousFrame = 0L
    private var initialized = false
    var sideBandWidthDp: Int = 0

    init {
        isClickable = false
        isLongClickable = false
        isFocusable = false
        isFocusableInTouchMode = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return

        if (!initialized) {
            flakes.forEach { flake ->
                flake.x *= width.toFloat()
                flake.y *= height.toFloat()
            }
            initialized = true
        }

        val now = System.nanoTime()
        val dt = if (previousFrame == 0L) 0f
        else ((now - previousFrame) / 1_000_000_000f).coerceIn(0f, 0.08f)
        previousFrame = now

        val side = (sideBandWidthDp * density).coerceAtMost(width / 2f)
        for (flake in flakes) {
            flake.y += flake.speed * dt
            flake.x += flake.drift * dt

            if (flake.y > height + flake.radius) {
                flake.y = -flake.radius
                flake.x = if (side > 0f) {
                    if (random.nextBoolean()) random.nextFloat() * side
                    else width - random.nextFloat() * side
                } else random.nextFloat() * width
            }

            if (side > 0f) {
                flake.x = when {
                    flake.x < side -> flake.x.coerceIn(0f, side)
                    flake.x > width - side -> flake.x.coerceIn(width - side, width.toFloat())
                    flake.x < width / 2f -> side
                    else -> width - side
                }
            } else {
                if (flake.x < 0f) flake.x = width.toFloat()
                if (flake.x > width) flake.x = 0f
            }

            val r = flake.radius
            canvas.save()
            canvas.rotate((flake.x + flake.y) % 60f, flake.x, flake.y)
            // Three intersecting axes form a crisp six-armed snowflake.
            canvas.drawLine(flake.x - r, flake.y, flake.x + r, flake.y, paint)
            canvas.drawLine(flake.x - r * 0.5f, flake.y - r * 0.866f,
                flake.x + r * 0.5f, flake.y + r * 0.866f, paint)
            canvas.drawLine(flake.x - r * 0.5f, flake.y + r * 0.866f,
                flake.x + r * 0.5f, flake.y - r * 0.866f, paint)
            canvas.restore()
        }

        if (isAttachedToWindow && visibility == VISIBLE && windowVisibility == VISIBLE) {
            postInvalidateDelayed(66L)
        }
    }
}