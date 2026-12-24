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
import io.github.beacon.app.domain.model.BeaconUiStyle
import io.github.beacon.app.ui.theme.LocalBeaconUiStyle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.beacon.app.R
import io.github.beacon.app.ui.components.BeaconSearchBox
import io.github.beacon.app.ui.icons.BeaconIcons
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.*

// Keep persisted page ids stable while placing data between messages and settings.
internal val homeRoutes = listOf(0, 2, 1)
internal val LocalHomeSearchBounds = compositionLocalOf<Rect?> { null }

@Composable
internal fun homeActionDiameter(): androidx.compose.ui.unit.Dp = when {
    LocalBeaconUiStyle.current == BeaconUiStyle.MATERIAL3 -> BeaconUiMetrics.GlassHeaderControlSize
    io.github.beacon.app.ui.components.glassEnabled() -> GlassNavigationBarDefaults.Height
    else -> 64.dp
}

@Composable
internal fun HomeGlassButton(
    onClick: () -> Unit,
    modifier: Modifier,
    backdrop: top.yukonga.miuix.kmp.blur.LayerBackdrop?,
    content: @Composable () -> Unit,
) {
    GlassIconButton(
        onClick = onClick, modifier = modifier, backdrop = backdrop,
        size = GlassNavigationBarDefaults.Height, material = GlassTopAppBarDefaults.buttonMaterial(),
        fill = GlassTopAppBarDefaults.buttonFill(), stroke = GlassTopAppBarDefaults.buttonStroke(),
        content = content,
    )
}

private val HomeNavigationLift = 8.dp
private val LocalDockedBar = compositionLocalOf { false }
internal val HomeClearance: androidx.compose.ui.unit.Dp
    @Composable get() = if (LocalBeaconUiStyle.current == BeaconUiStyle.MATERIAL3) {
        if (LocalDockedBar.current) 0.dp else 80.dp
    } else GlassNavigationBarDefaults.Height + 28.dp + HomeNavigationLift

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeNavigation(
    page: Int, visible: Boolean, glass: Boolean, update: Boolean,
    navigate: (Int) -> Unit, query: String, onQuery: (String) -> Unit,
    submit: (String) -> Unit, onSearchVisibilityChange: (Boolean) -> Unit = {}, selection: (@Composable () -> Unit)? = null,
    interactive: Boolean = true,
    content: @Composable () -> Unit,
) {
    val material = LocalBeaconUiStyle.current == BeaconUiStyle.MATERIAL3
    val config = LocalConfiguration.current
    val rail = glass && visible && config.screenWidthDp >= 600
    val railWidth = if (config.screenWidthDp >= 840) 196.dp else 146.dp
    val layer = if (glass && blurEnabled() && (visible || selection != null)) rememberLayerBackdrop(backgroundColor = MaterialTheme.colorScheme.background) else null
    var searching by rememberSaveable(page) { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val recent = remember { mutableStateListOf<String>() }
    val commitSearch: (String) -> Unit = { value ->
        value.trim().takeIf { page == 0 && it.isNotEmpty() }?.let {
            recent.remove(it)
            recent.add(0, it)
            if (recent.size > 5) recent.removeAt(recent.lastIndex)
        }
        submit(value)
    }
    val close = {
        focus.clearFocus()
        searching = false
        if (query.isNotEmpty()) submit("")
    }
    val expanded = visible && (searching || query.isNotEmpty())
    LaunchedEffect(expanded) { onSearchVisibilityChange(expanded) }
    LaunchedEffect(visible) { if (!visible) searching = false }
    Box(Modifier.fillMaxSize()) {
        val frame = Modifier.fillMaxSize().padding(start = if (rail) railWidth + 24.dp else 0.dp)
        var searchBounds by remember { mutableStateOf<Rect?>(null) }
        val searchAnchor = Modifier.onGloballyPositioned { searchBounds = it.boundsInRoot() }
        val routes = homeRoutes
        val activeTab = routes.indexOf(page)
        val labels = listOf("消息", "数据", "设置")
        val icons = listOf(BeaconIcons.Messages, BeaconIcons.Topics, BeaconIcons.Settings)
        val select: (Int) -> Unit = { if (interactive && routes[it] != page) navigate(routes[it]) }
        val openSearch = { if (interactive) searching = true }
        val searchHint = when (page) {
            1 -> "搜索设置"
            2 -> "搜索数据"
            else -> stringResource(R.string.msg_search_hint)
        }
        val searchAction = when (page) {
            1 -> "搜索设置"
            2 -> "搜索数据"
            else -> "搜索消息"
        }
        val docked = material && visible && !expanded
        Column(Modifier.fillMaxSize()) {
            val viewport = frame.weight(1f).then(
                if (docked) Modifier.consumeWindowInsets(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))
                else Modifier
            )
            CompositionLocalProvider(
                LocalHomeSearchBounds provides searchBounds.takeIf { visible && !expanded },
                LocalDockedBar provides (docked || LocalDockedBar.current),
            ) {
                Box(if (layer == null) viewport else viewport.layerBackdrop(layer)) { content() }
            }
            if (docked) {
                ShortNavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                    labels.forEachIndexed { index, label ->
                        ShortNavigationBarItem(
                            selected = activeTab == index,
                            onClick = { select(index) },
                            icon = {
                                BadgedBox({ if (index == 2 && update) Badge() }) { Icon(icons[index], null) }
                            },
                            label = { Text(label) },
                        )
                    }
                    ShortNavigationBarItem(
                        selected = false,
                        onClick = openSearch,
                        icon = { Icon(BeaconIcons.Search, null) },
                        modifier = searchAnchor.semantics { contentDescription = searchAction },
                        label = { Text("搜索") },
                    )
                }
            }
        }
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
        BackHandler(interactive && expanded, close)
        if (docked) return@Box
        val diameter = if (glass || material) GlassNavigationBarDefaults.Height else homeActionDiameter()
        val navItems = labels.mapIndexed { index, label ->
            GlassNavigationItem(icons[index], label, badge = if (index == 2 && update) {
                { Badge() }
            } else null)
        }
        if (rail) {
            GlassNavigationRail(items = navItems, selectedIndex = activeTab, onSelect = select,
                backdrop = null, showToggle = false, expandedWidth = railWidth,
                modifier = Modifier.align(Alignment.CenterStart))
            if (!expanded) {
                HomeGlassButton(
                    openSearch,
                    modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(20.dp).then(searchAnchor),
                    backdrop = layer,
                ) {
                    Icon(BeaconIcons.Search, searchAction)
                }
                return@Box
            }
        }
        val background = MaterialTheme.colorScheme.background
        if (!material) Spacer(
            Modifier.align(Alignment.BottomCenter).imePadding().fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, background.copy(alpha = .82f), background)))
                .navigationBarsPadding().height(HomeClearance + 20.dp)
        )
        if (page == 0 && expanded && query.isEmpty() && recent.isNotEmpty()) {
            val historyModifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().imePadding()
                .padding(horizontal = BeaconUiMetrics.PageInset).padding(bottom = HomeClearance)
                .heightIn(max = 240.dp)
            val history: @Composable () -> Unit = {
                androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxWidth().padding(horizontal = BeaconUiMetrics.CardInset)) {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("最近搜索", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                            TextButton({ recent.clear() }) { Text("清空") }
                        }
                    }
                    items(recent.size) { index ->
                        val term = recent[index]
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton({ commitSearch(term); focus.clearFocus() }, Modifier.weight(1f)) {
                                Text(when { term.startsWith("app:") -> "应用 · " + term.drop(4).take(12); term.startsWith("group:") -> "分组 · " + term.drop(6); else -> term }, Modifier.fillMaxWidth(), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            }
                            IconButton({ recent.remove(term) }) { Icon(BeaconIcons.Close, "删除搜索记录") }
                        }
                    }
                }
            }
            if (glass) GlassFloatingToolbar(
                modifier = historyModifier, backdrop = layer, cornerRadius = 24.dp,
                outSidePadding = PaddingValues(0.dp), shadow = null, content = history,
            ) else Surface(historyModifier, shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surfaceContainerHigh, content = history)
        }
        AnimatedContent(
            targetState = expanded,
            modifier = Modifier.align(Alignment.BottomCenter).imePadding()
                .then(if (material) Modifier.fillMaxWidth().background(background) else Modifier)
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .padding(bottom = if (material) 0.dp else HomeNavigationLift)
                .widthIn(max = 400.dp).fillMaxWidth(),
            contentAlignment = Alignment.CenterEnd,
            transitionSpec = {
                if (glass) {
                    // Keep glass sampling at the final width while the IME moves the row.
                    (fadeIn(GlassMotion.fadeIn()) togetherWith fadeOut(GlassMotion.fadeOut()))
                        .using(SizeTransform(clip = false))
                } else (fadeIn() + expandHorizontally(expandFrom = Alignment.End)) togetherWith fadeOut()
            },
            label = "Message search",
        ) { active ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(BeaconUiMetrics.Gap12)) {
                if (active) {
                    val requester = remember { FocusRequester() }
                    if (glass) {
                        GlassFloatingToolbar(Modifier.weight(1f).clip(CircleShape), backdrop = layer,
                            outSidePadding = PaddingValues(0.dp), shadow = null, cornerRadius = diameter / 2) {
                            GlassTextField(
                                value = query, onValueChange = { if (it.length <= 256) onQuery(it) },
                                modifier = Modifier.fillMaxWidth().heightIn(min = diameter)
                                    .focusRequester(requester).testTag(SEARCH_BOX_TAG),
                                insideMargin = DpSize(14.dp, 10.dp), cornerRadius = diameter / 2,
                                singleLine = true, textStyle = MaterialTheme.typography.bodyMedium,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = { commitSearch(query); focus.clearFocus() }),
                                leadingIcon = { Icon(BeaconIcons.Search, searchHint,
                                    Modifier.padding(start = 16.dp, end = 8.dp).size(20.dp)) },
                                trailingIcon = if (query.isEmpty()) null else {
                                    { IconButton(onClick = { onQuery("") }) {
                                        Icon(BeaconIcons.Close, stringResource(R.string.ui_clear_search_action))
                                    } }
                                },
                            )
                        }
                    } else Surface(Modifier.weight(1f), shape = if (material) MaterialTheme.shapes.large else CircleShape,
                        color = if (material) Color.Transparent else MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = if (material) 0.dp else 5.dp) {
                        Box(Modifier.heightIn(min = diameter).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                            BeaconSearchBox(query, { if (it.length <= 256) onQuery(it) },
                                searchHint, Modifier.focusRequester(requester),
                                hintVisible = false) {
                                commitSearch(query)
                                focus.clearFocus()
                            }
                        }
                    }
                    if (glass) HomeGlassButton(close, Modifier.clip(CircleShape), layer) {
                        Icon(BeaconIcons.Close, stringResource(R.string.action_cancel))
                    } else TextButton(onClick = close) { Text(stringResource(R.string.action_cancel)) }
                    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
                    LaunchedEffect(interactive) {
                        if (!interactive) return@LaunchedEffect
                        requester.requestFocus()
                        withFrameNanos { }
                        keyboard?.show()
                    }
                } else {
                    if (glass) {
                        GlassNavigationBar(
                            items = navItems,
                            selectedIndex = activeTab, onSelect = select, backdrop = layer,
                            modifier = Modifier.weight(1f), defaultWindowInsetsPadding = false,
                        )
                    } else {
                        Surface(Modifier.weight(1f), shape = CircleShape, shadowElevation = 5.dp) {
                            Row(Modifier.height(diameter)) {
                                labels.forEachIndexed { i, label ->
                                    NavigationBarItem(activeTab == i, { select(i) }, {
                                        BadgedBox({ if (i == 2 && update) Badge() }) { Icon(icons[i], null) }
                                    }, label = { Text(label) })
                                }
                            }
                        }
                    }
                    // Keep the search button in the row on every tab; removing it resized the
                    // navigation bar and made the tab switch look like a horizontal zoom.
                    val icon: @Composable () -> Unit = { Icon(BeaconIcons.Search, searchAction) }
                    if (glass) HomeGlassButton(openSearch, searchAnchor, layer, icon)
                    else FloatingActionButton(openSearch, searchAnchor.size(diameter), shape = CircleShape, content = icon)
                }
            }
        }
    }
}
