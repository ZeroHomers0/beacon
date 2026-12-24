package io.github.beacon.app

import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import io.github.beacon.app.ui.HomeNavigation
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import io.github.beacon.app.domain.model.*
import io.github.beacon.app.data.local.UiStyleStore
import io.github.beacon.app.data.repository.RuntimeRepository
import io.github.beacon.app.ipc.RuntimeActions
import io.github.beacon.app.ui.BeaconUiState
import androidx.lifecycle.SavedStateHandle
import io.github.beacon.app.ui.components.*
import io.github.beacon.app.ui.theme.BeaconTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class HomeFilterStabilityTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private fun verify(style: BeaconUiStyle) {
        var selected by mutableStateOf(MessageReadFilter.ALL)
        var query by mutableStateOf("")
        var page by mutableIntStateOf(0)
        rule.runOnUiThread {
            rule.activity.setContent {
                BeaconTheme(style, BeaconThemeMode.LIGHT) {
                    HomeNavigation(page, true, style == BeaconUiStyle.MIUIX, false,
                        { page = it }, query, { query = it }, { query = it }) {
                        Box(Modifier.safeDrawingPadding()) {
                            MessageFilter(selected, 100L, 2L, true) { selected = it }
                        }
                    }
                }
            }
        }
        rule.onNodeWithTag(SEARCH_BOX_TAG).assertDoesNotExist()
        rule.onNodeWithContentDescription("搜索消息").performClick()
        rule.onNodeWithTag(SEARCH_BOX_TAG).assertIsDisplayed().performTextReplacement("查询")
        for ((label, filter) in listOf("未读 · 2" to MessageReadFilter.UNREAD,
            "已读" to MessageReadFilter.READ, "全部" to MessageReadFilter.ALL)) {
            rule.onNodeWithContentDescription("筛选消息").performClick()
            rule.onNodeWithText(label).performClick()
            rule.runOnIdle {
                assertEquals(filter, selected)
                assertEquals("查询", query)
            }
        }
        rule.waitUntil(5000) { rule.onAllNodesWithText("全部", substring = true).fetchSemanticsNodes().isEmpty() }
        rule.onNode(hasText("取消") or hasContentDescription("取消")).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        rule.waitUntil(5000) { query.isEmpty() }
        rule.onNodeWithTag(SEARCH_BOX_TAG).assertDoesNotExist()
        rule.runOnIdle { assertEquals("", query) }
        for ((tab, route) in listOf("设置" to 1, "数据" to 2)) {
            rule.onNodeWithText(tab).performClick()
            rule.onNodeWithContentDescription("搜索$tab").assertIsDisplayed().performClick()
            rule.onNodeWithTag(SEARCH_BOX_TAG).assertIsDisplayed().performTextReplacement(tab)
            rule.runOnIdle { assertEquals(route, page); assertEquals(tab, query) }
            rule.onNode(hasText("取消") or hasContentDescription("取消")).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
            rule.waitUntil(5000) { query.isEmpty() }
            rule.onNodeWithTag(SEARCH_BOX_TAG).assertDoesNotExist()
        }
    }
    @Test fun cancelDuringReadKeepsLatestQueryPending() {
        rule.runOnIdle {
            val repository = RuntimeRepository()
            try {
                val calls = mutableListOf<Pair<String, MessageReadFilter>>()
                val actions = object : RuntimeActions by repository {
                    override fun readFilteredMessages(query: io.github.beacon.app.domain.model.MessageQuery) {
                        calls.add(query.search to query.readFilter)
                    }
                }
                val ui = BeaconUiState(SavedStateHandle(), UiStyleStore(rule.activity))
                ui.applyFilter(actions, "日报", MessageReadFilter.READ)
                repository.mutableState.value = RuntimeState(dataBusy = true)
                ui.applyFilter(actions, "", MessageReadFilter.READ)
                assertTrue(ui.searchPending())
                assertEquals(1, calls.size)
                repository.mutableState.value = RuntimeState()
                ui.applyFilter(actions, ui.search, ui.readFilter)
                assertFalse(ui.searchPending())
                assertEquals("" to MessageReadFilter.READ, calls.last())
            } finally {
                repository.close()
            }
        }
    }

    @Test fun appliedFiltersWrapAndRemainIndividuallyRemovable() {
        for (style in BeaconUiStyle.entries) {
            val labels = mutableStateListOf("未读", "应用 · 持续集成", "分组 · 构建通知")
            rule.runOnUiThread {
                rule.activity.setContent {
                    BeaconTheme(style) {
                        Box(Modifier.safeDrawingPadding().width(236.dp)) {
                            AppliedFilters(labels.map { name -> ActiveFilter(name) { labels.remove(name) } },
                                true, "匹配 8 条消息") { labels.clear() }
                        }
                    }
                }
            }
            val summary = rule.onNodeWithText("匹配 8 条消息").fetchSemanticsNode().boundsInRoot
            val first = rule.onNodeWithText("未读").fetchSemanticsNode().boundsInRoot
            val last = rule.onNodeWithText("分组 · 构建通知").fetchSemanticsNode().boundsInRoot
            assertTrue(first.top > summary.bottom)
            assertTrue(last.top > first.bottom)
            rule.onNodeWithText("未读").performClick()
            rule.onNodeWithText("未读").assertDoesNotExist()
            rule.onNodeWithText("清除全部").performClick()
            rule.runOnIdle { assertTrue(labels.isEmpty()) }
        }
    }

    @Test fun materialBarCoversBottomInsetAndDoesNotOverlapList() {
        var expected = Color.Unspecified
        var mode by mutableStateOf(BeaconThemeMode.LIGHT)
        rule.runOnUiThread {
            rule.activity.setContent {
                BeaconTheme(BeaconUiStyle.MATERIAL3, mode) {
                    expected = androidx.compose.material3.MaterialTheme.colorScheme.background
                    HomeNavigation(0, true, false, false, {}, "", {}, {}) {
                        Box(Modifier.fillMaxSize().background(Color.Magenta).testTag("list-viewport"))
                    }
                }
            }
        }
        for (theme in listOf(BeaconThemeMode.LIGHT, BeaconThemeMode.DARK)) {
            rule.runOnIdle { mode = theme }
            rule.waitForIdle()
            val viewport = rule.onNodeWithTag("list-viewport").fetchSemanticsNode().boundsInRoot
            val search = rule.onNodeWithContentDescription("搜索消息").fetchSemanticsNode().boundsInRoot
            assertTrue(viewport.bottom <= search.top + 1f)
            val pixels = rule.onRoot().captureToImage().toPixelMap()
            val bottom = pixels[pixels.width / 4, pixels.height - 1]
            assertEquals(expected.red, bottom.red, .02f)
            assertEquals(expected.green, bottom.green, .02f)
            assertEquals(expected.blue, bottom.blue, .02f)
        }
    }

    @Test fun miuixNavigation() = verify(BeaconUiStyle.MIUIX)
    @Test fun materialNavigation() = verify(BeaconUiStyle.MATERIAL3)

}
