package io.github.beacon.app.screenshot

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.beacon.app.data.repository.RuntimeRepository
import io.github.beacon.app.domain.model.BeaconThemeMode
import io.github.beacon.app.domain.model.BeaconUiStyle
import io.github.beacon.app.domain.model.IncomingMessage
import io.github.beacon.app.domain.model.MessageReadFilter
import io.github.beacon.app.domain.model.RuntimeState
import io.github.beacon.app.feature.messages.MessagesPage
import io.github.beacon.app.ui.theme.BeaconTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp")
class MessagesPageScreenshotTest {
    @get:Rule val composeRule = createComposeRule()

    private fun screenshotNow(): Long =
        LocalDate.now()
            .atTime(10, 0)
            .atZone(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()

    private fun fakeState(): RuntimeState {
        val now = screenshotNow()
        val messages = listOf(
            IncomingMessage(server = "s1", id = "1", title = "服务器备份完成", body = "每日备份已完成，耗时 3 分 12 秒。", createdAtMs = now - 5 * 60_000, receivedAtMs = now - 5 * 60_000, isRead = false, group = "脚本推送"),
            IncomingMessage(server = "s1", id = "2", title = "Codex 额度已重置", body = "额度已刷新，可以继续用了。", createdAtMs = now - 2 * 3600_000, receivedAtMs = now - 2 * 3600_000, isRead = false, group = "脚本推送"),
            IncomingMessage(server = "s1", id = "3", title = "构建成功", body = "beacon main 分支 assembleDebug 通过，APK 47MB。", createdAtMs = now - 26 * 3600_000, receivedAtMs = now - 26 * 3600_000, isRead = true, group = "CI"),
            IncomingMessage(server = "s1", id = "4", title = "一条没有标题的长消息测试换行效果是否正常显示完整内容", body = "这是一段比较长的正文，用来验证消息卡片在列表里的换行、截断和间距是否正常。", createdAtMs = now - 50 * 3600_000, receivedAtMs = now - 50 * 3600_000, isRead = true),
        )
        return RuntimeState(
            runtimeConnected = true,
            messagesLoaded = true,
            messages = messages,
            messageTotal = messages.size.toLong(),
            messageUnread = 2,
        )
    }

    private fun capture(style: BeaconUiStyle) {
        composeRule.setContent {
            BeaconTheme(style, BeaconThemeMode.LIGHT) {
                MessagesPage(
                    scroll = rememberLazyListState(),
                    modifier = Modifier.fillMaxSize(),
                    padding = PaddingValues(16.dp),
                    runtimeState = fakeState(),
                    actions = RuntimeRepository(),
                    search = "",
                    readFilter = MessageReadFilter.ALL,
                    selectionMode = false,
                    selectedKeys = emptyList(),
                    selectionHint = "",
                    onSearch = {},
                    onApplyFilter = { _, _ -> },
                    onConnectionSettings = {},
                    onEnterSelection = {},
                    onSelectionChange = {},
                    onSelectionHint = {},
                    onRequestDelete = {},
                    onCopyText = { _, _ -> },
                )
            }
        }
        composeRule.onRoot().captureRoboImage()
    }

    @Test fun messagesMiuix() = capture(BeaconUiStyle.MIUIX)
    @Test fun messagesMaterial3() = capture(BeaconUiStyle.MATERIAL3)
}
