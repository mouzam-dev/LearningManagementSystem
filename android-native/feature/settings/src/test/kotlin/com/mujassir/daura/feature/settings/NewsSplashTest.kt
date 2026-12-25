package com.mujassir.daura.feature.settings

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.mujassir.daura.core.data.BuildConfig
import com.mujassir.daura.core.design.DauraTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = "w411dp-h891dp-420dpi")
class NewsSplashTest {
    @get:Rule val compose = createComposeRule()
    private var closed = 0

    /** Shows it to the end, and checks that the button is all on the screen: nothing scrolls. */
    private fun check(name: String, vararg shown: String) {
        compose.setContent { DauraTheme { NewsSplash { closed++ } } }
        compose.mainClock.advanceTimeBy(4_000)
        val screen = compose.onRoot().getBoundsInRoot()
        val button = compose.onNodeWithText("Continue").assertIsDisplayed().getBoundsInRoot()
        assertTrue("$button in $screen", button.bottom <= screen.bottom && button.top >= screen.top)
        for (text in shown) compose.onNodeWithText(text, substring = true).assertIsDisplayed()
        System.getenv("DAURA_PAGES")?.let { folder ->
            File(folder, "screen-$name.png").outputStream().use { compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 90, it) }
        }
        compose.onNodeWithText("Continue").performClick()
        assertEquals(1, closed)
    }

    @Test fun `it tells about this version`() = assertEquals(BuildConfig.VERSION_NAME, LatestNews.VERSION)
    @Test fun `on a phone all five fit`() = check("news-phone", "Reading Mode", "Tajweed colours", "See the rules")
    @Test @Config(qualifiers = "w411dp-h891dp-night-420dpi") fun `on a phone in the dark`() = check("news-phone-dark", "Reading Mode", "See the rules")
    @Test @Config(qualifiers = "w1000dp-h800dp-240dpi") fun `on a tablet all five fit`() = check("news-tablet", "Reading Mode", "Tajweed colours", "See the rules")
    @Test @Config(qualifiers = "w320dp-h533dp-240dpi") fun `on a small phone fewer`() = check("news-small", "Reading Mode")
    @Test @Config(qualifiers = "w891dp-h411dp-420dpi") fun `on its side`() = check("news-side", "What’s New in Daura")
    @Test @Config(fontScale = 2f) fun `with the largest text`() = check("news-large", "Reading Mode")
}
