package io.github.beacon.app

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.beacon.app.domain.model.BeaconUiStyle
import io.github.beacon.app.domain.model.IncomingMessage
import io.github.beacon.app.feature.messages.ArticleSource
import io.github.beacon.app.feature.messages.StateListCard
import io.github.beacon.app.ui.components.MessageCardFooter
import io.github.beacon.app.ui.theme.BeaconTheme
import org.json.JSONObject
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AvatarGenerationRemovalTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val appName = "鲸鱼服务"
    private val firstCharacter = "鲸"

    private val message = IncomingMessage(
        "synthetic", "id", "标题", "正文", createdAtMs = 1792022462000L,
        applicationId = "app", applicationName = appName, group = "分组",
    )

    @Test fun listAndDetailDoNotGenerateAvatarFromFirstCharacter() {
        rule.setContent {
            BeaconTheme(BeaconUiStyle.MATERIAL3) {
                Column {
                    MessageCardFooter(message, false, false, {}, {})
                    ArticleSource(message, false) {}
                }
            }
        }
        rule.onAllNodesWithText(appName, useUnmergedTree = true).assertCountEquals(2)
        rule.onAllNodesWithText(firstCharacter, useUnmergedTree = true).assertCountEquals(0)
    }

    @Test fun dataCardDoesNotGenerateAvatarFromFirstCharacter() {
        val now = System.currentTimeMillis()
        val row = JSONObject()
            .put("schema_version", 1).put("topic_key", "quota:a").put("application_id", "app")
            .put("revision", 1).put("title", "账户额度").put("body", "剩余 24%")
            .put("application_name", appName).put("accepted_at_ms", now).put("expires_at_ms", now + 600000)
        rule.setContent {
            BeaconTheme(BeaconUiStyle.MATERIAL3) {
                StateListCard(row, onOpen = {})
            }
        }
        rule.onAllNodesWithText(appName, substring = true, useUnmergedTree = true).assertCountEquals(1)
        rule.onAllNodesWithText(firstCharacter, useUnmergedTree = true).assertCountEquals(0)
    }
}
