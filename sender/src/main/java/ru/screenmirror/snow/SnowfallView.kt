package ru.screenmirror.snow

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Decorative, touch-transparent snowfall. It never participates in input or layout.
 * Set sideBandWidthDp while mirroring to keep the centre video image unobstructed.
 */
class SnowfallView(context: Context) : View(context) {
    private data class Flake(
        var x: Float,
        var y: Float,
        val radius: Float,
        val speed: Float,
        val drift: Float,
        var phase: Float
    )

    private val density = resources.displayMetrics.density
    private val random = Random(7319)
    private val flakes = List(54) {
        Flake(
            random.nextFloat(),
            random.nextFloat(),
            (1.1f + random.nextFloat() * 2.2f) * density,
            (24f + random.nextFloat() * 54f) * density,
            (5f + random.nextFloat() * 15f) * density,
            random.nextFloat() * 6.28f
        )
    }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xDDEAFBFF.toInt()
        strokeWidth = 1.15f * density
        strokeCap = Paint.Cap.ROUND
        style = Paint.Style.STROKE
    }
    private var previousFrame = 0L
    var sideBandWidthDp: Int = 0
    private var initialized = false

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        setLayerType(LAYER_TYPE_HARDWARE, null)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!isShown || width == 0 || height == 0) return
        if (!initialized) {
            flakes.forEach { it.x *= width.toFloat(); it.y *= height.toFloat() }
            initialized = true
        }
        val now = System.nanoTime()
        val dt = if (previousFrame == 0L) 0f else ((now - previousFrame) / 1_000_000_000f).coerceIn(0f, 0.05f)
        previousFrame = now
        val side = sideBandWidthDp * density
        flakes.forEach { flake ->
            flake.y += flake.speed * dt
            flake.phase += dt * 1.25f
            flake.x += sin(flake.phase) * flake.drift * dt
            if (flake.y > height + 8f * density) {
                flake.y = -8f * density
                flake.x = if (side > 0f && random.nextBoolean()) {
                    if (random.nextBoolean()) random.nextFloat() * side
                    else width - random.nextFloat() * side
                } else random.nextFloat() * width
            }
            if (side > 0f) {
                if (flake.x < side) flake.x = flake.x.coerceIn(0f, side - 1f)
                else if (flake.x > width - side) flake.x = flake.x.coerceIn(width - side + 1f, width.toFloat())
                else {
                    flake.x = if (flake.x < width / 2f) side - 1f else width - side + 1f
                }
            } else {
                if (flake.x < 0f) flake.x = width.toFloat()
                if (flake.x > width) flake.x = 0f
            }
            val alpha = (150 + 85 * (0.5 + 0.5 * sin(flake.phase * 1.7f))).toInt().coerceIn(0, 235)
            paint.alpha = alpha
            val arm = flake.radius
            canvas.drawCircle(flake.x, flake.y, arm * 0.22f, paint)
            for (i in 0 until 6) {
                val angle = i * (Math.PI / 3.0)
                val dx = cos(angle).toFloat() * arm
                val dy = sin(angle).toFloat() * arm
                canvas.drawLine(flake.x - dx, flake.y - dy, flake.x + dx, flake.y + dy, paint)
                val branchX = cos(angle + Math.PI / 3.0).toFloat() * arm * 0.38f
                val branchY = sin(angle + Math.PI / 3.0).toFloat() * arm * 0.38f
                canvas.drawLine(flake.x + dx * 0.55f, flake.y + dy * 0.55f,
                    flake.x + dx * 0.55f - branchX, flake.y + dy * 0.55f - branchY, paint)
                canvas.drawLine(flake.x + dx * 0.55f, flake.y + dy * 0.55f,
                    flake.x + dx * 0.55f + branchX, flake.y + dy * 0.55f + branchY, paint)
            }
        }
        postInvalidateOnAnimation()
    }
}