package person.lancelotgaronne.gstickers.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ForegroundAppDetectorTest {

    @Test
    fun `maps QQ TIM and WeChat packages`() {
        assertEquals(OverlayShareTarget.QQ, ForegroundAppDetector.targetForPackage("com.tencent.mobileqq"))
        assertEquals(OverlayShareTarget.TIM, ForegroundAppDetector.targetForPackage("com.tencent.tim"))
        assertEquals(OverlayShareTarget.WECHAT, ForegroundAppDetector.targetForPackage("com.tencent.mm"))
    }

    @Test
    fun `other and system packages are ignored`() {
        assertNull(ForegroundAppDetector.targetForPackage("com.android.systemui"))
        assertNull(ForegroundAppDetector.targetForPackage("com.example.other"))
        assertNull(ForegroundAppDetector.targetForPackage(null))
    }
}
