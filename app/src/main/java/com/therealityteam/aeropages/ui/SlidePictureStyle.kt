package com.therealityteam.aeropages.ui

import android.graphics.RectF
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import com.therealityteam.aeropages.format.SlidePictureFrame
import com.therealityteam.aeropages.model.SlidePictureStyle

internal fun Modifier.slidePictureStyle(style: SlidePictureStyle): Modifier {
    if (style.cornerFraction == 0f && style.outline == null && style.reflection == null) return this
    return drawWithCache {
        val frame = SlidePictureFrame(style, RectF(0f, 0f, size.width, size.height), density)
        onDrawWithContent {
            drawIntoCanvas { canvas -> frame.draw(canvas.nativeCanvas) { drawContent() } }
        }
    }
}
