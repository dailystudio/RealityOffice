package com.therealityteam.aeropages.ui

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import com.therealityteam.aeropages.model.ShapeType
import com.therealityteam.aeropages.model.Slide
import com.therealityteam.aeropages.model.SlideImage
import com.therealityteam.aeropages.model.SlideMedia
import com.therealityteam.aeropages.model.SlideShape

@Composable
internal fun rememberSlideMorph(
    scope: SharedTransitionScope,
    visibility: AnimatedVisibilityScope,
    slide: Slide,
    durationMs: Int?,
    revision: Int,
    root: () -> LayoutCoordinates?,
): SlideMorph {
    val keys = remember(slide, revision) { slideMorphKeys(slide) }
    val frame = remember { arrayOfNulls<LayoutCoordinates>(1) }
    return remember(scope, visibility, keys, durationMs, root) { SlideMorph(scope, visibility, keys, durationMs, root, frame) }
}

internal class SlideMorph(
    private val scope: SharedTransitionScope,
    private val visibility: AnimatedVisibilityScope,
    private val keys: Map<Any, Any>,
    private val durationMs: Int?,
    root: () -> LayoutCoordinates?,
    frameCoordinates: Array<LayoutCoordinates?>,
) {
    val frameModifier = Modifier.onGloballyPositioned { frameCoordinates[0] = it }

    private val config = object : SharedTransitionScope.SharedContentConfig {
        override val SharedTransitionScope.SharedContentState.isEnabled: Boolean get() = durationMs != null
        override val shouldKeepEnabledForOngoingAnimation = false
    }
    private val clipPath = Path()
    private val clip = object : SharedTransitionScope.OverlayClip {
        override fun getClipPath(
            sharedContentState: SharedTransitionScope.SharedContentState,
            bounds: androidx.compose.ui.geometry.Rect,
            layoutDirection: androidx.compose.ui.unit.LayoutDirection,
            density: androidx.compose.ui.unit.Density,
        ): Path? {
            val stage = root()?.takeIf { it.isAttached } ?: return null
            val frame = frameCoordinates[0]?.takeIf { it.isAttached } ?: return null
            val rect = stage.localBoundingBoxOf(frame, clipBounds = false)
            val corner = CornerRadius(with(density) { 8.dp.toPx() })
            return clipPath.apply { rewind(); addRoundRect(RoundRect(rect, corner)) }
        }
    }

    @Composable
    fun Modifier.element(target: Any, zIndex: Float): Modifier {
        val key = keys[target] ?: return this
        val ms = durationMs ?: 750
        return with(scope) {
            sharedBounds(
                rememberSharedContentState(key, config), visibility,
                enter = fadeIn(tween(ms)), exit = fadeOut(tween(ms)),
                boundsTransform = { _, _ -> tween(ms) },
                resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(ContentScale.FillBounds),
                zIndexInOverlay = zIndex, clipInOverlayDuringTransition = clip,
            )
        }
    }
}

/** Copied objects share a key across slides. Within a slide, occurrence distinguishes identical objects. */
internal fun slideMorphKeys(slide: Slide): Map<Any, Any> = buildMap {
    put(slide.title, Placeholder.TITLE)
    put(slide.body, Placeholder.BODY)

    fun <T : Any> add(items: List<T>, signature: (T) -> Any) {
        val occurrences = mutableMapOf<Any, Int>()
        items.forEach { item ->
            val key = signature(item)
            val occurrence = occurrences.getOrDefault(key, 0)
            occurrences[key] = occurrence + 1
            put(item, key to occurrence)
        }
    }
    add(slide.shapes.filterNot { it.hidden }) { shape: SlideShape ->
        val name = shape.objectName?.takeIf { it.isNotBlank() }
        if (name != null) NamedShape(name) else ShapeAppearance(shape.type, shape.preset, shape.box.text)
    }
    add(slide.images.filter { !it.hidden && it.media?.kind != SlideMedia.Kind.AUDIO }) { image: SlideImage ->
        val forcedName = image.objectName?.takeIf { it.startsWith("!!") && it.length > 2 }
        val media = image.media
        when {
            media != null && forcedName != null -> NamedVideo(forcedName)
            media != null -> VideoSource(media.data, media.link)
            forcedName != null -> NamedPicture(forcedName)
            else -> MorphPicture(image.data)
        }
    }
}

private enum class Placeholder { TITLE, BODY }
private data class NamedShape(val name: String)
private data class ShapeAppearance(val type: ShapeType, val preset: String?, val text: String)
private data class NamedPicture(val name: String)
private data class NamedVideo(val name: String)

/** Copies and slides that reference the same embedded PPTX media part share its byte array. */
private class VideoSource(private val data: ByteArray?, private val link: String?) {
    override fun equals(other: Any?): Boolean = other is VideoSource && data === other.data && link == other.link
    override fun hashCode(): Int = data?.let { System.identityHashCode(it) } ?: link.hashCode()
}
