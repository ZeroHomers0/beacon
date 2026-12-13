package io.github.beacon.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.DpSize
import io.github.beacon.app.ui.components.SEARCH_BOX_TAG
import io.github.beacon.app.ui.components.blurEnabled
import io.github.beacon.app.ui.components.BeaconUiMetrics
import androidx.compose.foundation.layout.*
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.beacon.app.R
import io.github.beacon.app.ui.components.BeaconSearchBox
import io.github.beacon.app.ui.icons.BeaconIcons
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.*

internal val HomeClearance = GlassNavigationBarDefaults.Height + 28.dp

@Composable
internal fun HomeNavigation(
    page: Int, visible: Boolean, glass: Boolean, update: Boolean,
    navigate: (Int) -> Unit, query: String, onQuery: (String) -> Unit,
    submit: (String) -> Unit, selection: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val config = LocalConfiguration.current
    val rail = glass && visible && config.screenWidthDp >= 600
    val railWidth = if (config.screenWidthDp >= 840) 196.dp else 146.dp
    val layer = if (glass && blurEnabled() && (visible || selection != null)) rememberLayerBackdrop(backgroundColor = MaterialTheme.colorScheme.background) else null
    var searching by rememberSaveable { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val close = {
        focus.clearFocus()
        searching = false
        if (query.isNotEmpty()) submit("")
    }
    Box(Modifier.fillMaxSize()) {
        val frame = Modifier.fillMaxSize().padding(start = if (rail) railWidth + 24.dp else 0.dp)
        Box(if (layer == null) frame else frame.layerBackdrop(layer)) { content() }
        val retainedSelection = remember { mutableStateOf<(@Composable () -> Unit)?>(null) }
        SideEffect { retainedSelection.value = selection ?: retainedSelection.value }
        androidx.compose.animation.AnimatedVisibility(
            visible = selection != null, modifier = Modifier.align(Alignment.BottomCenter),
            enter = fadeIn(GlassMotion.fadeIn()) + slideInVertically(GlassMotion.navShowHide()) { it },
            exit = fadeOut(GlassMotion.fadeOut()) + slideOutVertically(GlassMotion.barCollapse()) { it },
        ) {
            GlassFloatingToolbar(
                modifier = Modifier.navigationBarsPadding().padding(bottom = 12.dp),
                backdrop = layer, outSidePadding = PaddingValues(0.dp),
            ) {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(BeaconUiMetrics.Gap8)) { (selection ?: retainedSelection.value)?.invoke() }
            }
        }
        if (!visible) return@Box
        val expanded = page == 0 && (searching || query.isNotEmpty())
        BackHandler(expanded, close)
        val labels = listOf(stringResource(R.string.ui_nav_messages_title), stringResource(R.string.ui_nav_settings_title))
        val icons = listOf(BeaconIcons.Messages, BeaconIcons.Settings)
        val select: (Int) -> Unit = { if (it != page) navigate(it) }
        val diameter = GlassNavigationBarDefaults.Height
        val navItems = labels.mapIndexed { index, label ->
            GlassNavigationItem(icons[index], label, badge = if (index == 1 && update) {
                { Badge() }
            } else null)
        }
        if (rail) {
            GlassNavigationRail(items = navItems, selectedIndex = page, onSelect = select,
                backdrop = null, showToggle = false, expandedWidth = railWidth,
                modifier = Modifier.align(Alignment.CenterStart))
            if (!expanded) {
                AnimatedVisibility(
                    visible = page == 0,
                    modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(20.dp),
                    enter = fadeIn(GlassMotion.fadeIn()) + scaleIn(GlassMotion.scaleIn(), initialScale = .9f),
                    exit = fadeOut(GlassMotion.fadeOut()) + scaleOut(GlassMotion.scaleOut(), targetScale = .9f),
                ) {
                    GlassIconButton({ searching = true }, backdrop = layer, size = diameter) {
                        Icon(BeaconIcons.Search, "搜索消息")
                    }
                }
                return@Box
            }
        }
        val background = MaterialTheme.colorScheme.background
        Spacer(
            Modifier.align(Alignment.BottomCenter).imePadding().fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, background.copy(alpha = .82f), background)))
                .navigationBarsPadding().height(HomeClearance + 20.dp)
        )
        AnimatedContent(
            targetState = expanded,
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().imePadding()
                .padding(horizontal = 20.dp, vertical = 12.dp).widthIn(max = 400.dp).fillMaxWidth(),
            contentAlignment = Alignment.CenterEnd,
            transitionSpec = {
                if (glass) {
                    (fadeIn(GlassMotion.fadeIn()) + expandHorizontally(GlassMotion.barExpand(), Alignment.End)) togetherWith
                        (fadeOut(GlassMotion.fadeOut()) + shrinkHorizontally(GlassMotion.barCollapse(), Alignment.End))
                } else (fadeIn() + expandHorizontally(expandFrom = Alignment.End)) togetherWith fadeOut()
            },
            label = "Message search",
        ) { active ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(BeaconUiMetrics.Gap12)) {
                if (active) {
                    val requester = remember { FocusRequester() }
                    if (glass) {
                        GlassFloatingToolbar(Modifier.weight(1f), backdrop = layer, outSidePadding = PaddingValues(0.dp),
                            cornerRadius = diameter / 2) {
                            GlassTextField(
                                value = query, onValueChange = { if (it.length <= 256) onQuery(it) },
                                modifier = Modifier.fillMaxWidth().heightIn(min = diameter)
                                    .focusRequester(requester).testTag(SEARCH_BOX_TAG),
                                insideMargin = DpSize(14.dp, 10.dp), cornerRadius = diameter / 2,
                                singleLine = true, textStyle = MaterialTheme.typography.bodyMedium,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = { submit(query); focus.clearFocus() }),
                                leadingIcon = { Icon(BeaconIcons.Search, null,
                                    Modifier.padding(start = 16.dp, end = 8.dp).size(20.dp)) },
                                trailingIcon = if (query.isEmpty()) null else {
                                    { IconButton(onClick = { onQuery("") }) {
                                        Icon(BeaconIcons.Close, stringResource(R.string.ui_clear_search_action))
                                    } }
                                },
                            )
                        }
                    } else Surface(Modifier.weight(1f), shape = CircleShape, shadowElevation = 5.dp) {
                        Box(Modifier.heightIn(min = diameter).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                            BeaconSearchBox(query, { if (it.length <= 256) onQuery(it) },
                                stringResource(R.string.msg_search_hint), Modifier.focusRequester(requester),
                                hintVisible = false) {
                                submit(query)
                                focus.clearFocus()
                            }
                        }
                    }
                    if (glass) GlassIconButton(close, backdrop = layer, size = diameter) {
                        Icon(BeaconIcons.Close, stringResource(R.string.action_cancel))
                    } else TextButton(onClick = close) { Text(stringResource(R.string.action_cancel)) }
                    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
                    LaunchedEffect(Unit) {
                        requester.requestFocus()
                        withFrameNanos { }
                        keyboard?.show()
                    }
                } else {
                    if (glass) {
                        GlassNavigationBar(
                            items = navItems,
                            selectedIndex = page, onSelect = select, backdrop = layer,
                            modifier = Modifier.weight(1f), defaultWindowInsetsPadding = false,
                        )
                    } else {
                        Surface(Modifier.weight(1f), shape = CircleShape, shadowElevation = 5.dp) {
                            Row(Modifier.height(64.dp)) {
                                labels.forEachIndexed { i, label ->
                                    NavigationBarItem(page == i, { select(i) }, {
                                        BadgedBox({ if (i == 1 && update) Badge() }) { Icon(icons[i], null) }
                                    }, label = { Text(label) })
                                }
                            }
                        }
                    }
                    AnimatedVisibility(
                        visible = page == 0,
                        enter = fadeIn(GlassMotion.fadeIn()) + scaleIn(GlassMotion.scaleIn(), initialScale = .9f),
                        exit = fadeOut(GlassMotion.fadeOut()) + scaleOut(GlassMotion.scaleOut(), targetScale = .9f),
                    ) {
                        val icon: @Composable () -> Unit = { Icon(BeaconIcons.Search, "搜索消息") }
                        if (glass) GlassIconButton({ searching = true }, backdrop = layer, size = diameter, content = icon)
                        else FloatingActionButton({ searching = true }, Modifier.size(diameter), shape = CircleShape, content = icon)
                    }
                }
            }
        }
    }
}
