package pl.autobudzet.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.autobudzet.app.MainActivity

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = OfflineApp::class, qualifiers = "w411dp-h914dp-420dpi")
class StartupTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test fun `pierwsze uruchomienie daje wybór`() {
        rule.waitUntil(5_000) { rule.countText("Zacznij od nowa") == 1 }
        rule.onNodeWithText("Odtwórz z kopii").assertIsDisplayed()
        rule.photo("start")
    }
}
