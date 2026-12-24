package io.github.beacon.app.widget

import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import io.github.beacon.app.ui.theme.LocalBeaconUiStyle
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.beacon.app.data.local.StateCache
import io.github.beacon.app.data.local.UiStyleStore
import io.github.beacon.app.ui.components.*
import io.github.beacon.app.ui.icons.BeaconIcons
import io.github.beacon.app.ui.theme.BeaconTheme
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

class StateWidgetActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)
        val id=intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,AppWidgetManager.INVALID_APPWIDGET_ID)
        val style=UiStyleStore(this)
        val uiStyle = style.load()
        if (uiStyle == io.github.beacon.app.domain.model.BeaconUiStyle.MATERIAL3) enableEdgeToEdge()
        setContent {
            BeaconTheme(uiStyle,style.loadMode()) {
                StateWidgetEditor(id,intent.getBooleanExtra("detail",false),intent.getStringExtra("source"),intent.getStringExtra("identity"),intent.getStringExtra("format"),
                    onExit={finish()},onSaved={setResult(RESULT_OK,Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,id))})
            }
        }
    }
}

private fun widgetDefaults(raw: String,row: JSONObject?): String {
    val config=runCatching{JSONObject(raw)}.getOrElse{JSONObject()}
    if(!config.has("template"))config.put("template",if(row?.optBoolean("_waiting")==true)"auto"else WidgetConfigRules.recommend(row?:JSONObject()))
    if(!config.has("color"))config.put("color","fixed")
    if(!config.has("background"))config.put("background","system")
    if(!config.has("instance_name"))config.put("instance_name","")
    if(!config.has("title"))config.put("title","")
    if(!config.has("metrics")&&row?.optBoolean("_waiting")!=true)config.put("metrics",JSONArray(WidgetConfigRules.defaults(row?:JSONObject(),config).map{it.optString("id")}))
    if(row!=null&&!config.has("source"))config.put("source",row.optString("local_source")).put("identity",row.optString("local_identity"))
    return config.toString()
}

@Composable
internal fun StateWidgetEditor(id:Int, detail:Boolean, source:String?, identity:String?, requestedFormat:String?, onExit:()->Unit, onSaved:()->Unit) {
    val activity = androidx.activity.compose.LocalActivity.current as androidx.activity.ComponentActivity
    val model = remember(activity) { androidx.lifecycle.ViewModelProvider(activity)[WidgetEditorViewModel::class.java] }
    val snapshot by model.snapshot.collectAsStateWithLifecycle()
    val failed by model.failed.collectAsStateWithLifecycle()
    val saving by model.saving.collectAsStateWithLifecycle()
    LaunchedEffect(id) { model.reload(id) }
    ObserveStateChanges { model.reload(id) }
    ObserveStateDeadline(snapshot?.rows.orEmpty()) { model.reload(id) }
    val loaded = snapshot
    if (loaded == null) {
        val bar = rememberBeaconBarBehavior()
        BeaconScaffold(topBar = {
            BeaconTopBar(if(detail) "内容详情" else "小组件设置", false, bar,
                navigationIcon={BeaconIconButton(onClick=onExit){Icon(BeaconIcons.Back,"返回")}}, actions={})
        }, bottomBar={}) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).padding(BeaconUiMetrics.PageInset)) {
                SettingsHint(if(failed) "小组件设置加载失败，请重试。" else "正在加载小组件设置…")
                if(failed) BeaconButton(onClick={model.reload(id)}) { BeaconText("重试") }
            }
        }
    } else {
        StateWidgetEditorContent(id,detail,source,identity,requestedFormat,onExit,onSaved,loaded,model,saving)
        SettingsRetryFeedback("小组件数据加载失败",failed,onRetry={model.reload(id)})
    }
}

@Composable
private fun StateWidgetEditorContent(id:Int, detail:Boolean, source:String?, identity:String?, requestedFormat:String?, onExit:()->Unit, onSaved:()->Unit,
    snapshot:WidgetEditorSnapshot,model:WidgetEditorViewModel,saving:Boolean) {
    val context=LocalContext.current
    val cache=remember{StateCache(context)}
    DisposableEffect(cache){onDispose{cache.close()}}
    val rows=snapshot.rows
    val stored=remember{snapshot.stored}
    val initial=remember {
        val saved=runCatching{JSONObject(stored)}.getOrElse{JSONObject()}
        val wantedSource=source?:saved.optString("source")
        val wantedIdentity=identity?:saved.optString("identity")
        val row=if(wantedSource.isBlank())rows.firstOrNull()else rows.firstOrNull{it.optString("local_source")==wantedSource&&it.optString("local_identity")==wantedIdentity}
        widgetDefaults(stored,row)
    }
    var draft by rememberSaveable{mutableStateOf(initial)}
    var baseline by rememberSaveable{mutableStateOf(initial)}
    var hasSaved by rememberSaveable{mutableStateOf(stored.isNotBlank())}
    val config=remember(draft,requestedFormat){JSONObject(draft).apply{if(!has("format")&&requestedFormat!=null)put("format",requestedFormat)}}
    val row=rows.firstOrNull{it.optString("local_source")==config.optString("source")&&it.optString("local_identity")==config.optString("identity")}
    var sourceFilter by rememberSaveable{mutableStateOf("*")}
    val sourceIds=listOf("*")+rows.map{it.optString("application_id")}.distinct()
    LaunchedEffect(sourceIds){if(sourceFilter !in sourceIds)sourceFilter="*"}
    val sourceNames=sourceIds.map{key->if(key=="*")"全部应用"else if(key.isBlank())"设备直推"else rows.firstOrNull{it.optString("application_id")==key}?.optString("application_name").orEmpty().ifBlank{key}}
    val choices=(rows.filter{!it.optBoolean("_topic_deleted")}.filter{sourceFilter=="*"||it.optString("application_id")==sourceFilter}+listOfNotNull(row)).distinctBy{it.optString("local_source")+":"+it.optString("local_identity")}
    var expandedPanels by rememberSaveable { mutableStateOf(listOf<String>()) }
    var returnIndex by rememberSaveable { mutableIntStateOf(-1) }
    var returnOffset by rememberSaveable { mutableIntStateOf(0) }
    var compactPreview by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable{mutableStateOf(!detail)}
    val defaultFormat=remember{requestedFormat?:WidgetInstances.format(context,id).name}
    val formatName=config.optString("format",defaultFormat)
    val existing=id!=AppWidgetManager.INVALID_APPWIDGET_ID
    val format=if(existing)WidgetInstances.format(context,id)else runCatching{WidgetFormat.valueOf(formatName)}.getOrDefault(WidgetFormat.SQUARE)
    var previewSize by remember{mutableStateOf(WidgetInstances.previewSize(context,id,format))}
    var discard by remember{mutableStateOf(false)}
    var feedback by remember{mutableStateOf("")}
    val saveResult by model.saveResult.collectAsStateWithLifecycle()
    LaunchedEffect(saveResult) {
        saveResult?.let { result ->
            if (result.failed) feedback="保存失败，请重试。"
            else result.raw?.let { saved ->
                baseline=saved
                if(WidgetConfiguration.equivalent(draft,saved,format.name))draft=saved
                hasSaved=true
                onSaved()
                result.warning?.let { feedback=it }
            }
            model.consumeSaveResult(result)
        }
    }
    var topicSyncKey by remember { mutableIntStateOf(0) }
    var syncNotice by remember { mutableStateOf("") }
    var topicSyncing by remember { mutableStateOf(false) }
    val editorLifecycle=LocalLifecycleOwner.current.lifecycle
    DisposableEffect(editorLifecycle,editing,topicSyncKey) {
        var sync:WidgetTopicSync?=null
        fun start(){
            if(!editing||sync!=null)return
            topicSyncing=true
            sync=WidgetTopicSync(context){message->topicSyncing=false;syncNotice=message;model.reload(id)}.also{it.start()}
        }
        fun stop(){sync?.close();sync=null;topicSyncing=false}
        val observer=LifecycleEventObserver{_,event->when(event){Lifecycle.Event.ON_START->start();Lifecycle.Event.ON_STOP->stop();else->Unit}}
        editorLifecycle.addObserver(observer)
        if(editorLifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))start()
        onDispose{editorLifecycle.removeObserver(observer);stop()}
    }
    val dirty=!WidgetConfiguration.equivalent(draft,baseline,format.name)||!hasSaved
    fun update(change:(JSONObject)->Unit){draft=JSONObject(draft).apply(change).toString()}
    fun back(){if(saving)return;if(editing&&dirty)discard=true else if(editing&&detail)editing=false else onExit()}
    // Clean editors delegate to Android for the cross-activity predictive animation.
    BackHandler(enabled = saving || (editing && (dirty || detail))){back()}
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle,format){
        val observer=LifecycleEventObserver{_,event->if(event==Lifecycle.Event.ON_RESUME){previewSize=WidgetInstances.previewSize(context,id,format)}}
        lifecycle.addObserver(observer);onDispose{lifecycle.removeObserver(observer)}
    }
    LaunchedEffect(format){previewSize=WidgetInstances.previewSize(context,id,format)}
    val error=if(row==null)"请先选择一个已创建的数据主题。"else WidgetConfigRules.layoutError(row,config,previewSize.width.toInt(),previewSize.height.toInt())
    val save:()->Unit={
        if(!saving&&error==null&&row!=null){
                val saved=JSONObject(draft).put("format",format.name)
                if(existing){
                    model.save(id,saved.toString())
                }else{
                    feedback="请长按桌面空白处，打开小组件列表并选择 Beacon。App 仅管理已添加的组件。"
                }
        }
    }
    val scroll=rememberLazyListState();val scope=rememberCoroutineScope()
    val styleLabel = androidx.compose.ui.res.stringResource(io.github.beacon.app.R.string.widget_display_style)
    val bar=rememberBeaconBarBehavior()
    BeaconScaffold(glassHeader = true, topBar={
        BeaconTopBar(if(editing)"小组件设置"else"内容详情",!editing,bar, compactScrolled = scroll.canScrollBackward,
            navigationIcon={BeaconIconButton(onClick={back()}){Icon(BeaconIcons.Back,"返回")}},
            actions={if(editing){
                BeaconActionIcon(BeaconIcons.Sync, "同步主题", enabled = !topicSyncing, onClick = { topicSyncKey++ })
                val returning = returnIndex > 0 && scroll.firstVisibleItemIndex == 0
                if (row != null) BeaconActionIcon(
                    if (returning) BeaconIcons.Tune else BeaconIcons.Widget,
                    if (returning) "返回编辑位置" else "查看预览",
                ) {
                    if (returning) {
                        val target = returnIndex
                        returnIndex = -1
                        scope.launch { scroll.animateScrollToItem(target, returnOffset) }
                    } else {
                        returnIndex = scroll.firstVisibleItemIndex
                        returnOffset = scroll.firstVisibleItemScrollOffset
                        compactPreview = false
                        scope.launch { scroll.animateScrollToItem(0) }
                    }
                }
                if(existing)BeaconSaveAction("保存设置",dirty,saving,!saving&&error==null&&dirty,save)
                else BeaconActionIcon(BeaconIcons.Info,"桌面添加说明",onClick={feedback="请长按桌面空白处，从小组件列表选择 Beacon。"})
            }})
    },bottomBar={}){padding->
        val underHeader = blurEnabled()
        val listModifier = if (editing) Modifier.nestedScroll(bar.connection(LocalBeaconUiStyle.current)) else Modifier
        BeaconSettingsList(scroll, listModifier.fillMaxSize()
            .padding(if (miuix()) PaddingValues(0.dp) else PaddingValues(
                start = padding.calculateStartPadding(LocalLayoutDirection.current),
                end = padding.calculateEndPadding(LocalLayoutDirection.current)))
            .padding(top = if (underHeader) 0.dp else padding.calculateTopPadding(),
                bottom = padding.calculateBottomPadding()),
            contentPadding = PaddingValues(start = BeaconUiMetrics.PageInset, end = BeaconUiMetrics.PageInset,
                top = BeaconUiMetrics.PageTopInset + if (underHeader) padding.calculateTopPadding() else 0.dp,
                bottom = BeaconUiMetrics.PageBottomInset)) {
            if(editing){
                if (row != null) item(key = "preview") {
                    SettingsGroup("") {
                        SettingsRow(
                            if (compactPreview) "展开桌面预览" else "收起预览",
                            if (compactPreview) error ?: format.label else "",
                            BeaconIcons.Widget, iconTint = MaterialTheme.colorScheme.onSurface,
                            compact = false, expanded = !compactPreview,
                            onClick = { compactPreview = !compactPreview },
                        )
                        if (!compactPreview) {
                            WidgetPreview(row, JSONObject(config.toString()).put("format", format.name)
                                .put("_offline", !WidgetHealth.online(context)), previewSize, existing, format, error)
                        }
                    }
                }
                item(key = "topic") { SettingsGroup("数据来源") {
                    if(!existing)BeaconDropdownPreference("组件规格",WidgetFormat.entries.map{it.label},format.ordinal,settingsRow=true,icon=BeaconIcons.Applications){index->update{it.put("format",WidgetFormat.entries[index].name)}}
                    if(sourceIds.size>2)BeaconDropdownPreference("发送应用",sourceNames,sourceIds.indexOf(sourceFilter).coerceAtLeast(0),settingsRow=true,icon=BeaconIcons.Applications){index->sourceFilter=sourceIds[index]}
                    BeaconDropdownPreference("数据主题", choices.map { topic ->
                        val title = topic.optString("title").ifBlank { topic.optString("topic_key") }
                        val app = topic.optString("application_id")
                        if (app.isBlank()) title else "$title · " + topic.optString("application_name").ifBlank { app }
                    }, choices.indexOf(row),enabled=choices.isNotEmpty(),settingsRow=true,icon=BeaconIcons.Topics){index->
                        val selected = choices[index]
                        if (selected != row) {
                            val next = JSONObject(draft)
                                .put("source", selected.optString("local_source"))
                                .put("identity", selected.optString("local_identity"))
                            next.remove("short_labels")
                            next.remove("metrics")
                            if (selected.optBoolean("_waiting")) {
                                next.put("template", "auto")
                            } else {
                                next.put("template", WidgetConfigRules.recommend(selected))
                                next.put("metrics", JSONArray(WidgetConfigRules.defaults(selected, next).map { it.optString("id") }))
                            }
                            expandedPanels = emptyList()
                            returnIndex = -1
                            draft = next.toString()
                        }
                    }
                    val hint = when {
                        topicSyncing && (choices.isEmpty() || topicSyncKey > 0) -> "正在同步可选主题…"
                        choices.isEmpty() -> syncNotice.ifBlank { "暂无主题，请先在服务器管理中创建。" }
                        row?.optBoolean("_waiting") == true -> "等待首次上报，收到数据后自动匹配样式。"
                        row != null && sourceFilter != "*" && row.optString("application_id") != sourceFilter ->
                            "已保留当前主题，选择其他主题后才会更换。"
                        else -> null
                    }
                    val notice = syncNotice.takeIf { topicSyncKey > 0 && !topicSyncing && it.isNotBlank() }
                    val hints = listOfNotNull(hint, notice).distinct()
                    if (hints.isNotEmpty()) Box(Modifier.padding(BeaconUiMetrics.CardInset)) {
                        SettingsHint(hints.joinToString("\n"))
                    }
                }}
                if (row != null) {
                    val ready = !row.optBoolean("_waiting")
                    val resolved = WidgetConfigRules.resolved(row, config)
                    val type = resolved.optString("template")
                    val selected = WidgetConfigRules.selected(row, resolved)
                    val background = when (config.optString("background")) {
                        "light" -> "浅色"
                        "dark" -> "深色"
                        "transparent" -> "透明"
                        else -> "跟随系统"
                    }
                    val refresh = when (config.optString("refresh")) {
                        "fast" -> "及时刷新"
                        "economy" -> "省电刷新"
                        else -> "均衡刷新"
                    }
                    val tap = if (config.optString("tap_action") == "detail") "点击查看内容" else "点击无操作"
                    fun option(key: String, title: String, summary: String, icon: androidx.compose.ui.graphics.vector.ImageVector) {
                        item(key = key) {
                            SettingsGroup("") {
                                SettingsRow(title, summary, icon, iconTint = MaterialTheme.colorScheme.onSurface,
                                    expanded = key in expandedPanels, onClick = {
                                        returnIndex = -1
                                        expandedPanels = if (key in expandedPanels) expandedPanels - key else expandedPanels + key
                                    })
                            }
                        }
                    }
                    if (ready) {
                        val name = WidgetRenderer.names.getOrNull(WidgetRenderer.templates.indexOf(type)) ?: "自动"
                        option("style", styleLabel, if (type == WidgetConfigRules.recommend(row)) "$name · 推荐" else name, BeaconIcons.Widget)
                    }
                    if (ready && "style" in expandedPanels) item {
                        WidgetTemplateSelector(row, resolved, previewSize) { value ->
                            update { next ->
                                next.put("template", value)
                                if (!next.has("metrics")) {
                                    next.put("metrics", resolved.optJSONArray("metrics")
                                        ?: JSONArray(WidgetConfigRules.defaults(row, next).map { it.optString("id") }))
                                }
                            }
                        }
                    }
                    if (ready) option("content", "显示内容", "已选 " + selected.size + " 项", BeaconIcons.Topics)
                    if (ready && "content" in expandedPanels) {
                        item { WidgetMetricSelector(row,resolved){draft=it.toString()} }
                        if (selected.isNotEmpty()) item { WidgetContentNames(row,resolved){draft=it.toString()} }
                    }
                    val palette = when {
                        config.optString("global_color").isNotBlank() -> "指定颜色"
                        type == "text" || type == "text_list" -> "跟随背景"
                        type == "segmented_ring" -> "自动分色"
                        WidgetColors.defaultMode(config) == 1 -> "按状态"
                        else -> "按内容"
                    }
                    option("colors", "颜色与背景", if (ready) "$palette · $background" else background, BeaconIcons.Palette)
                    if ("colors" in expandedPanels) item { WidgetSimpleAppearance(row,config){draft=it.toString()} }
                    if (ready && "colors" in expandedPanels && selected.isNotEmpty() && type !in listOf("text", "countdown")) {
                        item { WidgetColorSettings(row, resolved, { draft = it.toString() }, advanced = true) }
                    }
                    if (ready) option("layout", "排版与字号", when (type) {
                        "text", "text_list" -> "文字大小"
                        "countdown" -> "数字与说明"
                        else -> "字号与数值格式"
                    }, BeaconIcons.Tune)
                    if (ready && "layout" in expandedPanels) {
                        if (type == "text_list")
                            item { WidgetListSettings(resolved){next->draft=next.toString()} }
                        item { WidgetTuningSettings(resolved){next->draft=next.toString()} }
                        if (supportsNumberFormat(type))
                            item { WidgetMoreSettings(resolved){next->draft=next.toString()} }
                    }
                    option("more", "更多设置", "$refresh · $tap", BeaconIcons.Tune)
                    if ("more" in expandedPanels) {
                        item { WidgetOptionGroup("名称与标题") { Column(Modifier.padding(BeaconUiMetrics.CardInset)){
                            BeaconTextField(config.optString("instance_name"),{value->update{it.put("instance_name",WidgetTextLimits.cap(value,24))}},Modifier.fillMaxWidth(),label={BeaconText("组件名称")},labelText="组件名称",singleLine=true,placeholder="仅在管理页显示")
                            BeaconTextField(config.optString("title"),{value->update{it.put("title",if(value.codePointCount(0,value.length)>12)value.substring(0,value.offsetByCodePoints(0,12))else value)}},Modifier.fillMaxWidth(),label={BeaconText("桌面标题")},labelText="桌面标题",singleLine=true,placeholder="最多 12 字，留空用主题名")
                        }}}
                        item { WidgetTapSettings(config){next->draft=next.toString()} }
                        item { WidgetOptionGroup(androidx.compose.ui.res.stringResource(io.github.beacon.app.R.string.widget_update_hints)){
                            BeaconDropdownPreference("刷新策略",listOf("及时 · 约5秒","均衡 · 任务约5秒，其他约15秒","省电 · 约1分钟"),listOf("fast","balanced","economy").indexOf(config.optString("refresh","balanced")).coerceAtLeast(0),settingsRow=true,icon=BeaconIcons.Sync){index->update{it.put("refresh",listOf("fast","balanced","economy")[index])}}
                            SettingsPreferenceRows{
                                BeaconPreferenceToggle("显示更新时间","空间不足时自动隐藏",config.optBoolean("updated",true)){value->update{it.put("updated",value)}}
                            }
                        }}
                    }

                }
            }else if(row!=null){
                item { WidgetStateDetail(row, id, cache) { baseline = draft; editing = true } }
            }else item { SettingsGroup("内容不可用"){Column(Modifier.padding(BeaconUiMetrics.CardInset)){SettingsHint("原有配置保留，可返回设置重新选择数据。")}} }
        }
    }
    if(feedback.isNotBlank())BeaconAlertDialog(onDismissRequest={feedback=""},title={BeaconText("小组件")},text={BeaconText(feedback)},confirmButton={BeaconButton(onClick={feedback=""}){BeaconText("知道了")}})
    if(discard)BeaconConfirmDialog("放弃修改？","未保存的设置将不会应用到桌面。",onDismiss={discard=false},onConfirm={discard=false;draft=baseline;if(detail)editing=false else onExit()},confirmText="放弃修改",dismissText="继续编辑",danger=false)
}
