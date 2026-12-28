package person.lancelotgaronne.gstickers.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class OverlaySettingsTest {

    @Test
    fun `forward and reverse rotation wrap around`() {
        assertEquals(1, EmojiRotation.nextIndex(0, 3, EmojiPlayOrder.FORWARD))
        assertEquals(0, EmojiRotation.nextIndex(2, 3, EmojiPlayOrder.FORWARD))
        assertEquals(2, EmojiRotation.nextIndex(0, 3, EmojiPlayOrder.REVERSE))
        assertEquals(1, EmojiRotation.nextIndex(2, 3, EmojiPlayOrder.REVERSE))
    }

    @Test
    fun `random rotation never repeats current emoji`() {
        val random = Random(20261229)
        var current = 1
        val seen = mutableSetOf<Int>()
        repeat(200) {
            val next = EmojiRotation.nextIndex(current, 4, EmojiPlayOrder.RANDOM, random)
            assertTrue(next in 0..3)
            assertNotEquals(current, next)
            seen += next
            current = next
        }
        assertEquals(setOf(0, 1, 2, 3), seen)
    }

    @Test
    fun `initial index is random only for random order`() {
        repeat(20) { seed ->
            val random = Random(seed)
            assertEquals(0, EmojiRotation.initialIndex(5, EmojiPlayOrder.FORWARD, random))
            assertEquals(0, EmojiRotation.initialIndex(5, EmojiPlayOrder.REVERSE, random))
            val randomIndex = EmojiRotation.initialIndex(5, EmojiPlayOrder.RANDOM, random)
            assertTrue(randomIndex in 0..4)
        }
        assertEquals(0, EmojiRotation.nextIndex(0, 0, EmojiPlayOrder.RANDOM))
        assertEquals(0, EmojiRotation.nextIndex(0, 1, EmojiPlayOrder.FORWARD))
    }

    @Test
    fun `withOpacity combines rgb with independent alpha`() {
        assertEquals(0x00123456, OverlaySettings.withOpacity(0x123456, 0f))
        assertEquals(0x80123456.toInt(), OverlaySettings.withOpacity(0x123456, 0.5f))
        assertEquals(0xFF123456.toInt(), OverlaySettings.withOpacity(0x123456, 1f))
    }

    @Test
    fun `popup follows bubble color and opacity until unsynced`() {
        val settings = OverlaySettings(
            bubbleColor = 0x112233,
            bubbleColorOpacity = 0.4f,
            popupFollowsBubble = true,
            popupColor = 0xAABBCC,
            popupColorOpacity = 0.8f,
        )
        assertEquals(
            OverlaySettings.withOpacity(0x112233, 0.4f),
            settings.resolvedPopupColor(),
        )
        assertEquals(
            OverlaySettings.withOpacity(0xAABBCC, 0.8f),
            settings.copy(popupFollowsBubble = false).resolvedPopupColor(),
        )
    }
}
