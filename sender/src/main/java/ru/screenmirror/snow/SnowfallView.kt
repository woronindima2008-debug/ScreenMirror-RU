package ru.screenmirror.snow

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import kotlin.random.Random

/**
 * Very low-cost decorative snowfall.
 * A fixed pool of ten dots is drawn at at most 12 fps. The view is never
 * clickable, focusable or accessible, so it cannot take D-pad focus.
 * During mirroring the dots are restricted to the side bands.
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
    private val flakes = List(10) {
        Flake(
            random.nextFloat(),
            random.nextFloat(),
            (1.0f + random.nextFloat() * 0.8f) * density,
            (14f + random.nextFloat() * 18f) * density,
            (-2f + random.nextFloat() * 4f) * density
        )
    }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xAADDF7FF.toInt()
        style = Paint.Style.FILL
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
            canvas.drawCircle(flake.x, flake.y, flake.radius, paint)
        }

        // No animation work while detached or hidden.
        if (isAttachedToWindow && visibility == VISIBLE && windowVisibility == VISIBLE) {
            postInvalidateDelayed(83L)
        }
    }
}
