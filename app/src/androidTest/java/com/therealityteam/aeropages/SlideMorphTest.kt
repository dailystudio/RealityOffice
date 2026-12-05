package com.therealityteam.aeropages

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pico.spatial.ui.design.PicoTheme
import com.therealityteam.aeropages.editor.SlideEditor
import com.therealityteam.aeropages.format.pptx.PptxReader
import com.therealityteam.aeropages.format.pptx.PptxWriter
import com.therealityteam.aeropages.model.PictureOutline
import com.therealityteam.aeropages.model.PictureReflection
import com.therealityteam.aeropages.model.Presentation
import com.therealityteam.aeropages.model.SlidePictureStyle
import com.therealityteam.aeropages.model.ShapeType
import com.therealityteam.aeropages.model.Slide
import com.therealityteam.aeropages.model.SlideImage
import com.therealityteam.aeropages.model.SlideLayout
import com.therealityteam.aeropages.model.SlideMedia
import com.therealityteam.aeropages.model.SlideShape
import com.therealityteam.aeropages.model.SlideTransition
import com.therealityteam.aeropages.ui.SlideShow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream

@RunWith(AndroidJUnit4::class)
class SlideMorphTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun show(deck: Presentation) {
        val editor = SlideEditor().apply { load(deck) }
        rule.setContent {
            PicoTheme { Box(Modifier.size(480.dp, 320.dp).testTag("show")) { SlideShow(editor) {} } }
        }
    }

    private fun frame() = rule.onNodeWithTag("show").captureToImage().toPixelMap()

    private fun navigate(id: Int) {
        rule.onAllNodesWithContentDescription(rule.activity.getString(id)).onFirst()
            .performSemanticsAction(SemanticsActions.OnClick)
    }

    private fun solidImage(argb: Int): ByteArray =
        ByteArrayOutputStream().let { bytes ->
            val bitmap = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
            try {
                bitmap.eraseColor(argb)
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, bytes))
                bytes.toByteArray()
            } finally {
                bitmap.recycle()
            }
        }

    private data class Bounds(val xs: IntRange, val ys: IntRange) {
        val width get() = xs.last - xs.first + 1
        val height get() = ys.last - ys.first + 1
        fun sample(frame: PixelMap) = frame[(xs.first + xs.last) / 2, (ys.first + ys.last) / 2]
    }

    private fun PixelMap.bounds(label: String, isObject: (Color) -> Boolean): Bounds {
        var left = width
        var top = height
        var right = -1
        var bottom = -1
        for (y in 0 until height) for (x in 0 until width) {
            if (!isObject(this[x, y])) continue
            left = minOf(left, x)
            right = maxOf(right, x)
            top = minOf(top, y)
            bottom = maxOf(bottom, y)
        }
        assertTrue("missing $label", left <= right && top <= bottom)
        return Bounds(left..right, top..bottom)
    }

    @Test
    fun slideshowClipsThePosterAndDrawsItsOutlineAndReflection() {
        val slide = Slide(layout = SlideLayout.BLANK, background = 0xFFFFFFFF).apply {
            images += SlideImage(solidImage(0xFFFF0000.toInt()), "image/png", 16f, 16f, 0.2f, 0.15f, 0.4f, 0.38f,
                media = SlideMedia(SlideMedia.Kind.VIDEO, "video/mp4", byteArrayOf(), null, "clip.mp4", autoPlayDelayMs = null))
                .apply {
                    pictureStyle = SlidePictureStyle(0.35f, PictureOutline(8f, 0xFF0000FF),
                        PictureReflection(8f, 1f, 0.7f, 0f, 0f, 0.8f))
                }
        }
        show(Presentation(mutableListOf(slide)))

        val pixels = frame()
        val border = pixels.bounds("blue outline") { it.blue > 0.8f && it.red < 0.2f && it.green < 0.2f }
        assertEquals(Color.White, pixels[border.xs.first + 2, border.ys.first + 2])
        assertEquals(Color.Red, border.sample(pixels))
        val center = (border.xs.first + border.xs.last) / 2
        val nearReflection = pixels[center, border.ys.last + border.height / 5]
        val farReflection = pixels[center, border.ys.last + border.height / 2]
        assertTrue("reflected poster fades down from the frame", nearReflection.red > 0.95f &&
            nearReflection.green in 0.2f..0.7f && farReflection.green > nearReflection.green)
    }

    @Test
    fun mixedShapesAndPictureMoveResizeAndBlendWhileOtherShapesFade() {
        val first = Slide(layout = SlideLayout.BLANK, background = 0xFFFFFFFF).apply {
            shapes += SlideShape(ShapeType.RECT, xPct = 0.08f, yPct = 0.08f, wPct = 0.13f, hPct = 0.14f, fill = 0xFFFF0000, border = null)
            shapes += SlideShape(ShapeType.RECT, xPct = 0.12f, yPct = 0.76f, wPct = 0.11f, hPct = 0.12f, fill = 0xFFFF9500, border = null)
                .also { it.objectName = "Leaving" }
            images += SlideImage(solidImage(0xFF00B520.toInt()), "image/png", 16f, 16f, 0.72f, 0.55f, 0.13f, 0.12f)
        }
        val second = first.copyOf(Slide.nextId()).apply {
            transition = SlideTransition.MORPH
            shapes.first().apply { xPct = 0.65f; yPct = 0.19f; wPct = 0.24f; hPct = 0.24f; fill = 0xFF0000FF }
            shapes.removeAt(1)
            shapes += SlideShape(ShapeType.RECT, xPct = 0.75f, yPct = 0.78f, wPct = 0.11f, hPct = 0.12f, fill = 0xFF00DEFF, border = null)
                .also { it.objectName = "Entering" }
            images.single().apply { xPct = 0.09f; yPct = 0.43f; wPct = 0.25f; hPct = 0.2f }
        }
        show(Presentation(mutableListOf(first, second)))

        val before = frame()
        val red = before.bounds("source red shape") { it.red > 0.9f && it.green < 0.1f && it.blue < 0.1f }
        val orange = before.bounds("departing orange shape") { it.red > 0.9f && it.green in 0.45f..0.7f && it.blue < 0.1f }
        fun green(pixels: PixelMap) = pixels.bounds("green picture") { it.green > it.red + 0.25f && it.green > it.blue + 0.25f }
        fun blended(pixels: PixelMap) = pixels.bounds("the shape blending red and blue") {
            minOf(it.red, it.blue) > it.green + 0.1f
        }
        rule.mainClock.autoAdvance = false
        navigate(R.string.a11y_next_slide)
        rule.mainClock.advanceTimeBy(325)
        val during = frame()
        rule.mainClock.advanceTimeBy(800)
        val after = frame()

        val blue = after.bounds("destination blue shape") { it.blue > 0.9f && it.red < 0.1f && it.green < 0.1f }
        val cyan = after.bounds("arriving cyan shape") { it.blue > 0.9f && it.green in 0.75f..0.95f && it.red < 0.1f }
        val middle = blended(during)
        assertTrue("shape position: $red, $middle, $blue", red.xs.first < middle.xs.first && middle.xs.first < blue.xs.first && red.ys.first < middle.ys.first && middle.ys.first < blue.ys.first)
        assertTrue("shape size: $red, $middle, $blue", middle.width in (red.width + 1) until blue.width && middle.height in (red.height + 1) until blue.height)

        val pictureBefore = green(before)
        val pictureDuring = green(during)
        val pictureAfter = green(after)
        assertTrue("picture position: $pictureBefore, $pictureDuring, $pictureAfter", pictureDuring.xs.first in (pictureAfter.xs.first + 1) until pictureBefore.xs.first && pictureDuring.ys.first in (pictureAfter.ys.first + 1) until pictureBefore.ys.first)
        assertTrue("picture size: $pictureBefore, $pictureDuring, $pictureAfter", pictureDuring.width in (pictureBefore.width + 1) until pictureAfter.width && pictureDuring.height in (pictureBefore.height + 1) until pictureAfter.height)

        assertEquals(Color.White, orange.sample(after))
        assertEquals(Color.White, cyan.sample(before))
        assertTrue("departing orange fades", orange.sample(during).blue in 0.05f..0.95f)
        assertTrue("arriving cyan fades", cyan.sample(during).red in 0.05f..0.95f)
    }

    @Test
    fun importedForegroundStaysAboveVideoDuringForwardAndReverseMorph() {
        val media = SlideMedia(SlideMedia.Kind.VIDEO, "video/mp4", byteArrayOf(1), null, "background.mp4", autoPlayDelayMs = null)
        val first = Slide(layout = SlideLayout.BLANK, background = 0xFFFFFFFF).apply {
            images += SlideImage(solidImage(0xFFFF0000.toInt()), "image/png", 16f, 16f,
                0.10f, 0.10f, 0.69f, 0.70f, media = media)
            shapes += SlideShape(ShapeType.RECT, xPct = 0.38f, yPct = 0.37f, wPct = 0.19f, hPct = 0.22f,
                fill = 0xFF0000FF, border = null).also { it.objectName = "Foreground" }
        }
        val second = first.copyOf(Slide.nextId()).apply {
            transition = SlideTransition.MORPH
            images.single().xPct = 0.19f
            shapes.single().xPct = 0.44f
        }
        val pptx = ByteArrayOutputStream().also { PptxWriter.write(Presentation(mutableListOf(first, second)), it) }
        show(PptxReader.read(pptx.toByteArray()))

        fun assertForeground(stage: String) {
            val pixels = frame()
            // The foreground lies fully within the video on both slides, including at the midpoint.
            val blue = pixels.bounds("$stage foreground") { it.red < 0.15f && it.green < 0.15f && it.blue > 0.85f }
            assertTrue("$stage foreground has its full width", blue.width > pixels.width * 0.14f)
        }
        assertForeground("source")
        rule.mainClock.autoAdvance = false
        navigate(R.string.a11y_next_slide)
        rule.mainClock.advanceTimeBy(360)
        assertForeground("forward Morph")
        rule.mainClock.advanceTimeBy(800)
        assertForeground("destination")
        navigate(R.string.a11y_previous_slide)
        rule.mainClock.advanceTimeBy(360)
        assertForeground("reverse Morph")
        rule.mainClock.advanceTimeBy(800)
        assertForeground("returned to source")
    }

    @Test
    fun videosWithReversedStackOrderBlendThroughMorph() {
        val first = Slide(layout = SlideLayout.BLANK, background = 0xFFFFFFFF).apply {
            fun video(color: Int, source: Byte, x: Float) = SlideImage(solidImage(color), "image/png", 16f, 16f,
                x, 0.25f, 0.50f, 0.50f, media = SlideMedia(SlideMedia.Kind.VIDEO, "video/mp4",
                    byteArrayOf(source), null, "$source.mp4", autoPlayDelayMs = null))
            images += video(0xFFFF0000.toInt(), 1, 0.16f)
            images += video(0xFF0000FF.toInt(), 2, 0.31f)
        }
        val second = first.copyOf(Slide.nextId()).apply {
            transition = SlideTransition.MORPH
            images[0].apply { xPct = 0.27f; stackOrder = 2 }
            images[1].apply { xPct = 0.18f; stackOrder = 1 }
        }
        val pptx = ByteArrayOutputStream().also { PptxWriter.write(Presentation(mutableListOf(first, second)), it) }
        val imported = PptxReader.read(pptx.toByteArray())
        assertEquals(listOf("2.mp4", "1.mp4"), imported.slides.last().images.map { it.media?.name })
        show(imported)
        fun center(): Color = frame().let { it[it.width / 2, it.height / 2] }
        assertEquals(Color.Blue, center())
        rule.mainClock.autoAdvance = false
        navigate(R.string.a11y_next_slide)
        rule.mainClock.advanceTimeBy(350)
        rule.onNodeWithText("2 / 2").assertExists()
        center().let { assertTrue("blend of front videos during forward Morph: $it", it.red in 0.1f..0.9f && it.blue in 0.1f..0.9f && it.green < 0.1f) }
        rule.mainClock.advanceTimeBy(800)
        assertEquals(Color.Red, center())
        navigate(R.string.a11y_previous_slide)
        rule.mainClock.advanceTimeBy(350)
        rule.onNodeWithText("1 / 2").assertExists()
        center().let { assertTrue("blend of front videos during reverse Morph: $it", it.red in 0.1f..0.9f && it.blue in 0.1f..0.9f && it.green < 0.1f) }
        rule.mainClock.advanceTimeBy(800)
        assertEquals(Color.Blue, center())
    }

    @Test
    fun embeddedVideoMovesWithOtherObjectsAndPlaysAfterMorph() {
        val clip = InstrumentationRegistry.getInstrumentation().context.assets.open("media/clip.mp4").use { it.readBytes() }
        val first = Slide(layout = SlideLayout.BLANK, background = 0xFFFFFFFF).apply {
            shapes += SlideShape(ShapeType.RECT, xPct = 0.07f, yPct = 0.51f, wPct = 0.22f, hPct = 0.26f, fill = 0xFF0060DD, border = null)
            shapes += SlideShape(ShapeType.RECT, xPct = 0.14f, yPct = 0.52f, wPct = 0.12f, hPct = 0.11f, fill = 0xFF00DCFF, border = null)
                .also { it.objectName = "Video overlay" }
            images += SlideImage(solidImage(0xFF00B520.toInt()), "image/png", 16f, 16f, 0.7f, 0.12f, 0.14f, 0.21f)
            images += SlideImage(solidImage(0xFFED00ED.toInt()), "image/png", 16f, 16f, 0.12f, 0.48f, 0.16f, 0.22f,
                media = SlideMedia(SlideMedia.Kind.VIDEO, "video/mp4", clip, null, "clip.mp4"))
        }
        val second = first.copyOf(Slide.nextId()).apply {
            transition = SlideTransition.MORPH
            shapes.first().apply { xPct = 0.60f; yPct = 0.56f; fill = 0xFFF79628 }
            shapes.last().apply { xPct = 0.67f; yPct = 0.55f }
            images.first().apply { xPct = 0.13f; wPct = 0.22f }
            images.last().apply { xPct = 0.60f; yPct = 0.45f; wPct = 0.27f; hPct = 0.33f }
        }
        val encoded = ByteArrayOutputStream().also { PptxWriter.write(Presentation(mutableListOf(first, second)), it) }.toByteArray()
        val deck = PptxReader.read(encoded)
        show(deck)

        val videoName = deck.slides.last().images.single { it.media != null }.media!!.name
        val video = hasContentDescription(rule.activity.getString(R.string.a11y_media_video, videoName))
        val origin = rule.onNodeWithTag("show").fetchSemanticsNode().boundsInRoot.topLeft
        fun videoBounds() = rule.onNode(video).fetchSemanticsNode().boundsInRoot.translate(-origin)
        val before = videoBounds()
        rule.mainClock.autoAdvance = false
        navigate(R.string.a11y_next_slide)
        rule.mainClock.advanceTimeBy(325)
        val middle = frame().bounds("the embedded video's poster") { minOf(it.red, it.blue) > it.green + 0.23f }
        rule.mainClock.advanceTimeBy(800)
        val after = videoBounds()
        assertTrue("video moves: $before, $middle, $after", middle.xs.first > before.left + 1 && middle.xs.first < after.left)
        assertTrue("video resizes: $before, $middle, $after",
            middle.width > before.width + 1 && middle.width < after.width && middle.height > before.height + 1 && middle.height < after.height)

        val playing = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, rule.activity.getString(R.string.media_state_playing))
        val advancedClock = hasText(" / 0:08", substring = true) and !hasText("0:00 / 0:08")
        rule.waitUntil(10_000) {
            rule.mainClock.advanceTimeBy(100)
            rule.onAllNodes(video and playing).fetchSemanticsNodes().isNotEmpty() &&
                rule.onAllNodes(advancedClock).fetchSemanticsNodes().isNotEmpty()
        }
        val live = frame()
        val overlay = live[(after.left + after.width * 0.4f).toInt(), (after.top + after.height * 0.45f).toInt()]
        assertTrue("foreground shape remains above live video: $overlay", overlay.red < 0.1f && overlay.green > 0.75f && overlay.blue > 0.9f)
        navigate(R.string.a11y_previous_slide)
        rule.mainClock.advanceTimeBy(800)
        rule.onNodeWithText("1 / 2").assertExists()
        rule.waitUntil(10_000) {
            rule.mainClock.advanceTimeBy(100)
            rule.onAllNodes(video and playing).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun duplicatedShapeMovesForwardAndBackBetweenSlides() {
        val first = Slide(layout = SlideLayout.BLANK, background = 0xFFFFFFFF).also {
            it.shapes += SlideShape(ShapeType.RECT, xPct = 0.1f, yPct = 0.2f, wPct = 0.15f, hPct = 0.35f, fill = 0xFFFF0000, border = null)
        }
        val second = first.copyOf(Slide.nextId()).also {
            it.transition = SlideTransition.MORPH
            it.shapes.single().xPct = 0.7f
        }
        val editor = SlideEditor().apply { load(Presentation(mutableListOf(first, second))) }
        rule.setContent {
            PicoTheme { Box(Modifier.size(340.dp, 240.dp).testTag("show")) { SlideShow(editor) {} } }
        }

        fun redSpan(): IntRange {
            val pixels = rule.onNodeWithTag("show").captureToImage().toPixelMap()
            var left = pixels.width
            var right = -1
            for (y in 0 until pixels.height * 2 / 3) for (x in 0 until pixels.width) {
                val color = pixels[x, y]
                if (color.red > 0.75f && color.green < 0.45f && color.blue < 0.45f) {
                    left = minOf(left, x)
                    right = maxOf(right, x)
                }
            }
            return left..right
        }

        val before = redSpan()
        rule.mainClock.autoAdvance = false
        rule.onAllNodesWithContentDescription(rule.activity.getString(R.string.a11y_next_slide)).onFirst().performClick()
        rule.mainClock.advanceTimeBy(330)
        val middle = redSpan()
        rule.mainClock.advanceTimeBy(800)
        val after = redSpan()

        assertTrue("expected the shape in every frame: $before, $middle, $after", !before.isEmpty() && !middle.isEmpty() && !after.isEmpty())
        assertTrue("expected one moving shape: $before, $middle, $after", before.last < middle.first && middle.last < after.first)

        rule.onAllNodesWithContentDescription(rule.activity.getString(R.string.a11y_previous_slide)).onFirst().performClick()
        rule.mainClock.advanceTimeBy(330)
        val returning = redSpan()
        rule.mainClock.advanceTimeBy(800)
        val returned = redSpan()
        assertTrue("expected the shape to move back: $after, $returning, $returned", !returning.isEmpty() && returned == before && before.last < returning.first && returning.last < after.first)
    }

    @Test
    fun fromCurrentSlideUsesDeckNumbersAndCanGoBack() {
        val editor = SlideEditor().apply {
            load(Presentation(mutableListOf(Slide(), Slide())))
            select(1)
        }
        rule.setContent { PicoTheme { SlideShow(editor, fromStart = false) {} } }

        rule.onNodeWithText("2 / 2").assertExists()
        rule.onAllNodesWithContentDescription(rule.activity.getString(R.string.a11y_previous_slide)).onFirst().performClick()
        rule.onNodeWithText("1 / 2").assertExists()
    }
}
