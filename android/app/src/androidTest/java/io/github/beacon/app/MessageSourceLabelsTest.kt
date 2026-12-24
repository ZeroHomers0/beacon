package io.github.beacon.app

import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import io.github.beacon.app.domain.model.*
import io.github.beacon.app.feature.messages.MessageDetailScreen
import io.github.beacon.app.ui.components.*
import io.github.beacon.app.ui.theme.BeaconTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class MessageSourceLabelsTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test fun sourceAndGroupHaveIndependentActions() {
        val time = java.time.LocalDate.now().atTime(14, 32).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        val first = IncomingMessage("demo", "1", "Android 构建成功", "最新版本已完成构建，可以下载。",
            createdAtMs = time, applicationId = "ci", applicationName = "GitHub", group = "构建通知")
        val second = first.copy(id = "2", title = "备份已完成", body = "今天的照片已备份到家庭存储。", isRead = true,
            applicationId = "backup", applicationName = "家庭云", group = "#每日备份", createdAtMs = time - 3600000)
        var apps = 0
        var groups = 0
        var detail by mutableStateOf(false)
        var style by mutableStateOf(BeaconUiStyle.MIUIX)
        var mode by mutableStateOf(BeaconThemeMode.LIGHT)
        rule.runOnUiThread {
            rule.activity.setContent {
                BeaconTheme(style, mode) {
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding()) {
                        if (detail) {
                            MessageDetailScreen(first, Modifier.fillMaxWidth().height(315.dp).testTag("source-preview"),
                                {}, {}, false, {}, onFilterApplication = { apps++ }, onFilterGroup = { groups++ })
                        } else Column(Modifier.fillMaxWidth().testTag("source-preview")
                            .background(MaterialTheme.colorScheme.background).padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(BeaconUiMetrics.MessageCardGap)) {
                            for (message in listOf(first, second)) MessageItem(
                                message, false, false, {}, {}, {}, false, { detail = true }, {}, {},
                                onFilterApplication = { apps++ }, onFilterGroup = { groups++ })
                        }
                    }
                }
            }
        }
        for (skin in BeaconUiStyle.entries) for (theme in listOf(BeaconThemeMode.LIGHT, BeaconThemeMode.DARK)) {
            rule.runOnIdle { style = skin; mode = theme; detail = false }
            for (screen in listOf("list", "detail")) {
                rule.waitForIdle()
                val before = apps
                rule.onNodeWithContentDescription("GitHub").performClick()
                rule.onNodeWithContentDescription("构建通知").performClick()
                rule.runOnIdle { assertEquals(before + 1, apps); assertEquals(before + 1, groups) }
                val bitmap = rule.onNodeWithTag("source-preview").captureToImage().asAndroidBitmap()
                val file = java.io.File(rule.activity.filesDir, "$skin-$theme-$screen.webp")
                file.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.WEBP_LOSSY, 94, it) }
                if (screen == "list") {
                    rule.onAllNodesWithText("#", useUnmergedTree = true).assertCountEquals(2)
                    rule.onNodeWithText("Android 构建成功").performClick()
                } else rule.onNodeWithTag("message-detail-raw-header").assertHasClickAction()
            }
        }
    }
}
