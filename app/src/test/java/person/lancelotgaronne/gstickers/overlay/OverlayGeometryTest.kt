package person.lancelotgaronne.gstickers.overlay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlayGeometryTest {

    @Test
    fun `docked bubble stays on its side after screen width changes`() {
        val size = 96
        // 竖屏 720 宽 → 横屏 1280 宽：右侧停靠位置跟随新宽度，而不是停在屏幕中间。
        assertEquals(720 - size, OverlayGeometry.visibleX(true, 720, size))
        assertEquals(1280 - size, OverlayGeometry.visibleX(true, 1280, size))
        assertEquals(0, OverlayGeometry.visibleX(false, 1280, size))
        assertEquals(720 - size / 5, OverlayGeometry.hiddenX(true, 720, size))
        assertEquals(-(size * 4) / 5, OverlayGeometry.hiddenX(false, 720, size))
    }

    @Test
    fun `outside screen detects drag off any edge`() {
        val size = 96
        assertFalse(OverlayGeometry.isOutsideScreen(100, 100, 1280, 720, size))
        assertFalse(OverlayGeometry.isOutsideScreen(1280 - size, 720 - size, 1280, 720, size))
        assertTrue(OverlayGeometry.isOutsideScreen(-1, 100, 1280, 720, size))
        assertTrue(OverlayGeometry.isOutsideScreen(100, -1, 1280, 720, size))
        assertTrue(OverlayGeometry.isOutsideScreen(1280 - size + 1, 100, 1280, 720, size))
        assertTrue(OverlayGeometry.isOutsideScreen(100, 720 - size + 1, 1280, 720, size))
    }

    @Test
    fun `y position is clamped into rotated screen`() {
        val size = 96
        assertEquals(0, OverlayGeometry.clampY(-30, 720, size))
        assertEquals(720 - size, OverlayGeometry.clampY(900, 720, size))
        assertEquals(300, OverlayGeometry.clampY(300, 720, size))
    }

    @Test
    fun `side is chosen by bubble center`() {
        val size = 96
        assertTrue(OverlayGeometry.sideIsRight(700, 1280, size))
        assertFalse(OverlayGeometry.sideIsRight(200, 1280, size))
        assertFalse(OverlayGeometry.sideIsRight(-size / 2, 1280, size))
    }
}
