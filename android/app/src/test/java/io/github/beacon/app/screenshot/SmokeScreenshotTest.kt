package io.github.beacon.app.screenshot

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp")
class SmokeScreenshotTest {
    @get:Rule val composeRule = createComposeRule()

    @Test
    fun smoke() {
        composeRule.setContent {
            MaterialTheme {
                Column(Modifier.padding(16.dp)) {
                    Card {
                        Column(Modifier.padding(16.dp)) {
                            Text("Beacon 截图验证", style = MaterialTheme.typography.titleLarge)
                            Text("Roborazzi on JVM", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
        composeRule.onRoot().captureRoboImage()
    }
}
