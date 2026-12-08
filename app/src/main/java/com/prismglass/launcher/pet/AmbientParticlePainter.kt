package com.prismglass.launcher.pet

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Draws the same particle field in the launcher's Compose windows and in the Android overlay. */
internal class AmbientParticlePainter {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private val fireflies = intArrayOf(0xFFFFDF87.toInt(), 0xFFB3EF88.toInt(), 0xFF95F3D4.toInt())
    private val sparkles = intArrayOf(0xFFD9A7FF.toInt(), 0xFF74EFE8.toInt(), 0xFFFDA1D3.toInt())

    fun draw(canvas: Canvas, field: ParticleField, settings: PetSettings, density: Float,
        animationSeconds: Float, opacityScale: Float = 1f) {
        val alpha = settings.effectOpacity * opacityScale
        if (alpha <= 0f || field.effect == PetWeather.NONE) return
        val unit = settings.effectSize * density
        repeat(field.activeCount) { i ->
            val x = field.x[i]
            val y = field.y[i]
            val radius = (1.3f + i % 3 * .6f) * unit
            when (field.effect) {
                PetWeather.RAIN -> {
                    val tailX = x - 2 * unit
                    val tailY = y - (8 + i % 9) * unit
                    ink(0xFF345E83.toInt(), alpha * .50f, 2.3f * unit)
                    canvas.drawLine(tailX, tailY, x, y, paint)
                    ink(0xFFC2EBFF.toInt(), alpha * .92f, unit)
                    canvas.drawLine(tailX, tailY, x, y, paint)
                    if (field.splash[i] > 0f) {
                        ink(0xFF99D9FA.toInt(), alpha * field.splash[i], .65f * unit)
                        paint.style = Paint.Style.STROKE
                        canvas.drawCircle(field.splashX[i], field.splashY[i], (1f - field.splash[i] / .4f) * 9 * unit, paint)
                        paint.style = Paint.Style.FILL
                    }
                }
                PetWeather.SNOW -> {
                    ink(Color.WHITE, alpha * .08f)
                    canvas.drawCircle(x, y, radius * 3, paint)
                    ink(0xFF60697A.toInt(), alpha * .44f)
                    canvas.drawCircle(x, y, radius * .83f, paint)
                    ink(Color.WHITE, alpha * .9f, .6f * unit)
                    canvas.drawCircle(x, y, radius * .6f, paint)
                    if (i % 3 == 0) repeat(3) { arm ->
                        val angle = arm * PI.toFloat() / 3 + animationSeconds * .08f
                        val dx = cos(angle) * radius
                        val dy = sin(angle) * radius
                        canvas.drawLine(x - dx, y - dy, x + dx, y + dy, paint)
                    }
                }
                PetWeather.FIREFLIES, PetWeather.SPARKLES -> {
                    val isSparkle = field.effect == PetWeather.SPARKLES
                    val color = (if (isSparkle) sparkles else fireflies)[i % 3]
                    val glow = alpha * (.6f + .4f * abs(sin(animationSeconds * settings.effectSpeed + i * 1.7f)))
                    ink(color, glow * .12f)
                    canvas.drawCircle(x, y, radius * 4.5f, paint)
                    ink(color, glow * .35f)
                    canvas.drawCircle(x, y, radius * 2.2f, paint)
                    ink(if (isSparkle) 0xFF66527E.toInt() else 0xFF77712F.toInt(), glow * .62f)
                    canvas.drawCircle(x, y, radius, paint)
                    ink(color, glow, unit * .8f)
                    canvas.drawCircle(x, y, radius * .7f, paint)
                    if (isSparkle) {
                        canvas.drawLine(x - radius * 2f, y, x + radius * 2f, y, paint)
                        canvas.drawLine(x, y - radius * 2f, x, y + radius * 2f, paint)
                    }
                }
                PetWeather.AUTO, PetWeather.NONE -> Unit
            }
        }
    }

    private fun ink(color: Int, opacity: Float, width: Float = 1f) {
        paint.color = color
        paint.alpha = (opacity * 255).roundToInt().coerceIn(0, 255)
        paint.strokeWidth = width
    }
}
