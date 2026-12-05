package com.therealityteam.aeropages.ui

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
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
): SlideMorph {
    val keys = remember(slide, revision) { slideMorphKeys(slide) }
    return remember(scope, visibility, keys, durationMs) { SlideMorph(scope, visibility, keys, durationMs) }
}

internal class SlideMorph(
    private val scope: SharedTransitionScope,
    private val visibility: AnimatedVisibilityScope,
    private val keys: Map<Any, Any>,
    private val durationMs: Int?,
) {
    private val config = object : SharedTransitionScope.SharedContentConfig {
        override val SharedTransitionScope.SharedContentState.isEnabled: Boolean get() = durationMs != null
        override val shouldKeepEnabledForOngoingAnimation = false
    }
    @Composable
    fun Modifier.element(target: Any): Modifier {
        val key = keys[target] ?: return this
        val ms = durationMs ?: 750
        return with(scope) {
            sharedBounds(
                rememberSharedContentState(key, config), visibility,
                // Both slides composite their own stack. The arriving slide fades in as a unit,
                // so a moving video and the objects in front of it keep their relative depths.
                enter = EnterTransition.None, exit = ExitTransition.None,
                boundsTransform = { _, _ -> tween(ms) },
                resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(ContentScale.FillBounds),
                renderInOverlayDuringTransition = false,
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
