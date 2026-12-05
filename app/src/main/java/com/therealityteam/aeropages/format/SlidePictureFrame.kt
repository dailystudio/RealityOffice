package com.therealityteam.aeropages.format

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import com.therealityteam.aeropages.model.SlidePictureStyle

/** Draws the same picture frame around a bitmap, a video surface, or a PDF image. */
internal class SlidePictureFrame(
    style: SlidePictureStyle,
    private val bounds: RectF,
    unitsPerPoint: Float,
) {
    private val side = minOf(bounds.width(), bounds.height())
    private val radius = side * style.cornerFraction.coerceIn(0f, 0.5f)
    private val clip = if (radius > 0f) Path().apply {
        addRoundRect(bounds, radius, radius, Path.Direction.CW)
    } else null
    private val outline = style.outline?.let {
        val width = (it.widthPt * unitsPerPoint).coerceAtMost(side)
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = it.color.toInt()
            this.style = Paint.Style.STROKE
            strokeWidth = width
        }
    }
    private val outlineBounds = outline?.let { RectF(bounds).apply { inset(it.strokeWidth / 2f, it.strokeWidth / 2f) } }
    private val outlineRadius = (radius - (outline?.strokeWidth ?: 0f) / 2f).coerceAtLeast(0f)

    private val reflection = style.reflection?.takeIf { it.scale > 0f && side > 0f }
    private val reflectedBounds = reflection?.let {
        val top = bounds.bottom + it.distancePt * unitsPerPoint
        RectF(bounds.left, top, bounds.right, top + bounds.height() * it.scale)
    }
    private val fade = reflectedBounds?.let { area ->
        val effect = checkNotNull(reflection)
        val start = area.top + area.height() * effect.startPosition
        val end = area.top + area.height() * effect.endPosition
        fun alpha(opacity: Float) = Math.round(opacity.coerceIn(0f, 1f) * 255) shl 24
        Paint().apply {
            shader = LinearGradient(0f, start, 0f, end, alpha(effect.startAlpha), alpha(effect.endAlpha), Shader.TileMode.CLAMP)
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        }
    }

    fun draw(canvas: Canvas, content: () -> Unit) {
        val effect = reflection
        val area = reflectedBounds
        if (effect != null && area != null && fade != null) {
            val layer = canvas.saveLayer(area, null)
            val transform = canvas.save()
            canvas.translate(0f, area.top + bounds.bottom * effect.scale)
            canvas.scale(1f, -effect.scale)
            drawPicture(canvas, content)
            canvas.restoreToCount(transform)
            canvas.drawRect(area, fade)
            canvas.restoreToCount(layer)
        }
        drawPicture(canvas, content)
    }

    private fun drawPicture(canvas: Canvas, content: () -> Unit) {
        if (clip == null) content()
        else {
            val mask = canvas.save()
            canvas.clipPath(clip)
            content()
            canvas.restoreToCount(mask)
        }
        if (outline != null && outlineBounds != null) {
            canvas.drawRoundRect(outlineBounds, outlineRadius, outlineRadius, outline)
        }
    }
}
