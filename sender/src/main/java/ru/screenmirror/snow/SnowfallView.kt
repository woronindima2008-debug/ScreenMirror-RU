package ru.screenmirror.snow

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import kotlin.random.Random

/**
 * Lightweight decorative snowfall.
 * Draws a small fixed set of soft dots at 20 fps; it does not intercept input.
 * During mirroring flakes stay inside the side bands.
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
            (1.2f + random.nextFloat() * 1.0f) * density,
            (18f + random.nextFloat() * 24f) * density,
            (-3f + random.nextFloat() * 6f) * density
        )
    }
    private val paint = Paint().apply {
        color = 0xDDEAFBFF.toInt()
        style = Paint.Style.FILL
    }
    private var previousFrame = 0L
    private var initialized = false
    var sideBandWidthDp: Int = 0

    init {
        isClickable = false
        isFocusable = false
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
        else ((now - previousFrame) / 1_000_000_000f).coerceIn(0f, 0.05f)
        previousFrame = now

        val side = (sideBandWidthDp * density).coerceAtMost(width / 2f)
        flakes.forEach { flake ->
            flake.y += flake.speed * dt
            flake.x += flake.drift * dt

            if (flake.y > height + flake.radius) {
                flake.y = -flake.radius
                flake.x = if (side > 0f && random.nextBoolean()) {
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

            canvas.drawCircle(flake.x, flake.y, flake.radius, paint)
        }

        // 20 fps is enough for a subtle decorative effect and reduces TV CPU/GPU work.
        postInvalidateDelayed(50L)
    }
}
