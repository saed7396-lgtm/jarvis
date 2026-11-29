package com.zum.jarvis

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import android.view.animation.LinearInterpolator

/**
 * Tiny animated red-and-gold armored assistant mascot.
 * Drawn with Canvas so it stays lightweight and works offline.
 */
class MiniHeroMascot(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var phase = 0f
    private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1500L
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            phase = it.animatedValue as Float
            invalidate()
        }
    }

    init {
        contentDescription = "Animated JARVIS armored hero mascot"
        animator.start()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val save = canvas.save()
        canvas.scale(width / 64f, height / 80f)
        val bob = kotlin.math.sin(phase * Math.PI * 2.0).toFloat() * 2.2f
        canvas.translate(0f, bob)

        // Soft floor shadow
        paint.color = 0x5533D6C0
        paint.style = Paint.Style.FILL
        canvas.drawOval(RectF(13f, 73f, 51f, 78f), paint)

        // Arms and legs
        paint.color = Color.rgb(160, 43, 39)
        canvas.drawRoundRect(RectF(8f, 34f, 19f, 56f), 5f, 5f, paint)
        canvas.drawRoundRect(RectF(45f, 34f, 56f, 56f), 5f, 5f, paint)
        paint.color = Color.rgb(202, 157, 69)
        canvas.drawRoundRect(RectF(8f, 49f, 19f, 57f), 3f, 3f, paint)
        canvas.drawRoundRect(RectF(45f, 49f, 56f, 57f), 3f, 3f, paint)

        paint.color = Color.rgb(151, 39, 36)
        canvas.drawRoundRect(RectF(19f, 53f, 29f, 73f), 4f, 4f, paint)
        canvas.drawRoundRect(RectF(35f, 53f, 45f, 73f), 4f, 4f, paint)
        paint.color = Color.rgb(207, 165, 83)
        canvas.drawRoundRect(RectF(18f, 68f, 30f, 75f), 3f, 3f, paint)
        canvas.drawRoundRect(RectF(34f, 68f, 46f, 75f), 3f, 3f, paint)

        // Torso armor
        paint.color = Color.rgb(177, 43, 38)
        canvas.drawRoundRect(RectF(16f, 29f, 48f, 58f), 8f, 8f, paint)
        paint.color = Color.rgb(207, 164, 82)
        canvas.drawRoundRect(RectF(19f, 31f, 45f, 37f), 3f, 3f, paint)
        canvas.drawRoundRect(RectF(18f, 43f, 46f, 47f), 2f, 2f, paint)

        // Glowing chest light
        val pulse = 0.72f + 0.28f * kotlin.math.sin(phase * Math.PI * 2.0).toFloat()
        paint.color = Color.argb((100 + 100 * pulse).toInt(), 55, 230, 220)
        canvas.drawCircle(32f, 42f, 7f + pulse, paint)
        paint.color = Color.WHITE
        canvas.drawCircle(32f, 42f, 3.2f, paint)

        // Helmet
        paint.color = Color.rgb(171, 42, 37)
        canvas.drawRoundRect(RectF(16f, 5f, 48f, 34f), 10f, 10f, paint)
        paint.color = Color.rgb(213, 171, 91)
        val face = android.graphics.Path().apply {
            moveTo(21f, 17f)
            lineTo(43f, 17f)
            lineTo(41f, 29f)
            lineTo(32f, 33f)
            lineTo(23f, 29f)
            close()
        }
        canvas.drawPath(face, paint)

        // Eye slits
        paint.color = Color.rgb(160, 250, 255)
        paint.strokeWidth = 2.4f
        paint.strokeCap = Paint.Cap.ROUND
        val eyeGlow = 0.75f + 0.25f * kotlin.math.sin(phase * Math.PI * 2.0).toFloat()
        paint.alpha = (180 + 75 * eyeGlow).toInt().coerceIn(0, 255)
        canvas.drawLine(23f, 19f, 29f, 20f, paint)
        canvas.drawLine(35f, 20f, 41f, 19f, paint)
        paint.alpha = 255

        // Helmet crown highlight
        paint.color = Color.rgb(235, 190, 105)
        canvas.drawRoundRect(RectF(27f, 7f, 37f, 10f), 2f, 2f, paint)
        canvas.restoreToCount(save)
    }

    override fun onDetachedFromWindow() {
        animator.cancel()
        super.onDetachedFromWindow()
    }
}
