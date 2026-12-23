package pl.autobudzet.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.autobudzet.app.BuildConfig
import pl.autobudzet.app.MainActivity

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h914dp-420dpi")
class StartupTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test fun `aplikacja się uruchamia i pokazuje numer wersji`() {
        rule.onNodeWithText("AutoBudżet ${BuildConfig.VERSION_NAME}").assertIsDisplayed()
        rule.onRoot().captureRoboImage("build/zrzuty/start.png")
    }
}
