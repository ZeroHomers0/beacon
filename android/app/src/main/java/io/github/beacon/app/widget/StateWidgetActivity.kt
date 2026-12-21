package io.github.beacon.app.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.input.nestedscroll.nestedScroll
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
import io.github.beacon.app.ui.theme.LocalBeaconUiStyle
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

class StateWidgetActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)
        val id=intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,AppWidgetManager.INVALID_APPWIDGET_ID)
        val style=UiStyleStore(this)
        setContent {
            BeaconTheme(style.load(),style.loadMode()) {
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
    val sourceNames=sourceIds.map{key->if(key=="*")"全部应用"else if(key.isBlank())"未关联应用"else rows.firstOrNull{it.optString("application_id")==key}?.optString("application_name").orEmpty().ifBlank{key}}
    val choices=(rows.filter{!it.optBoolean("_topic_deleted")}.filter{sourceFilter=="*"||it.optString("application_id")==sourceFilter}+listOfNotNull(row)).distinctBy{it.optString("local_source")+":"+it.optString("local_identity")}
    var section by rememberSaveable { mutableIntStateOf(0) }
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
    var topicSyncing by remember { mutableStateOf(false) }
    var topicSyncMessage by remember { mutableStateOf("") }
    val editorLifecycle=LocalLifecycleOwner.current.lifecycle
    DisposableEffect(editorLifecycle,editing,topicSyncKey) {
        var sync:WidgetTopicSync?=null
        fun start(){
            if(!editing||sync!=null)return
            topicSyncing=true;topicSyncMessage="正在同步可选主题…"
            sync=WidgetTopicSync(context){message->topicSyncing=false;topicSyncMessage=message;model.reload(id)}.also{it.start()}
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
    val bar=rememberBeaconBarBehavior();val style=LocalBeaconUiStyle.current
    BeaconScaffold(glassHeader = true, topBar={
        BeaconTopBar(if(editing)"小组件设置"else"内容详情",false,bar,
            navigationIcon={BeaconIconButton(onClick={back()}){Icon(BeaconIcons.Back,"返回")}},
            actions={if(editing){
                BeaconIconButton(onClick={compactPreview=false;scope.launch{scroll.animateScrollToItem(0)}}){Icon(BeaconIcons.Widget,"查看预览")}
                if(existing)BeaconSaveAction("保存设置",dirty,saving,!saving&&error==null&&dirty,save)
                else BeaconActionIcon(BeaconIcons.Info,"桌面添加说明",onClick={feedback="请长按桌面空白处，从小组件列表选择 Beacon。"})
            }})
    },bottomBar={}){padding->
        val underTopBar = style == io.github.beacon.app.domain.model.BeaconUiStyle.MIUIX
        val direction = androidx.compose.ui.platform.LocalLayoutDirection.current
        val viewportInsets = if (underTopBar) PaddingValues(
            start = padding.calculateStartPadding(direction), end = padding.calculateEndPadding(direction),
            bottom = padding.calculateBottomPadding()) else padding
        BeaconSettingsList(scroll,Modifier.fillMaxSize().padding(viewportInsets).nestedScroll(bar.connection(style)),
            contentPadding=PaddingValues(start=BeaconUiMetrics.PageInset,end=BeaconUiMetrics.PageInset,
                top=BeaconUiMetrics.PageTopInset + if (underTopBar) padding.calculateTopPadding() else 0.dp,
                bottom=BeaconUiMetrics.PageBottomInset)) {
            if(editing){
                item {
                    SettingsGroup("桌面预览") {
                        SettingsRow(
                            if (compactPreview) "展开桌面预览" else "收起预览",
                            if (compactPreview) error.orEmpty() else "",
                            BeaconIcons.Applications,
                            iconTint = MaterialTheme.colorScheme.onSurface,
                            expanded = !compactPreview,
                            onClick = { compactPreview = !compactPreview },
                        )
                        if (!compactPreview) {
                            WidgetPreview(row, JSONObject(config.toString()).put("format", format.name)
                                .put("_offline", !WidgetHealth.online(context)), previewSize, existing, format, error)
                        }
                    }
                }
                item {
                    BeaconListSwitch(listOf("内容", "样式", "行为"),
                        listOf(BeaconIcons.Topics, BeaconIcons.Palette, BeaconIcons.Tune),
                        section, enabled = row != null, onSelected = { section = it })
                }
                if (section == 0 || row == null) item { SettingsGroup("数据主题"){
                    if(!existing)BeaconDropdownPreference("组件规格",WidgetFormat.entries.map{it.label},format.ordinal,settingsRow=true,icon=BeaconIcons.Applications){index->update{it.put("format",WidgetFormat.entries[index].name)}}
                    if(sourceIds.size>2)BeaconDropdownPreference("发送应用",sourceNames,sourceIds.indexOf(sourceFilter).coerceAtLeast(0),settingsRow=true,icon=BeaconIcons.Applications){index->sourceFilter=sourceIds[index]}
                    BeaconDropdownPreference("数据主题",choices.map{it.optString("title").ifBlank{it.optString("topic_key")}+" · "+(if(it.optString("application_id").isBlank())"未关联应用"else it.optString("application_name").ifBlank{it.optString("application_id")})},choices.indexOf(row),enabled=choices.isNotEmpty(),settingsRow=true,icon=BeaconIcons.Topics){index->
                        val selected=choices[index]
                        val next=JSONObject(draft).put("source",selected.optString("local_source")).put("identity",selected.optString("local_identity"))
                        if(config.optString("source")!=selected.optString("local_source")||config.optString("identity")!=selected.optString("local_identity"))next.remove("short_labels")
                        next.remove("metrics")
                        next.put("template",if(selected.optBoolean("_waiting"))"auto"else WidgetConfigRules.recommend(selected))
                        if(!selected.optBoolean("_waiting"))next.put("metrics",JSONArray(WidgetConfigRules.defaults(selected,next).map{it.optString("id")}))
                        draft=next.toString()
                    }
                    SettingsCommandRow("同步主题",topicSyncMessage,BeaconIcons.Sync,enabled=!topicSyncing){topicSyncKey++}
                    Column(Modifier.padding(horizontal=BeaconUiMetrics.CardInset,vertical=BeaconUiMetrics.Gap8),verticalArrangement=Arrangement.spacedBy(BeaconUiMetrics.Gap8)){
                        if(choices.isEmpty())SettingsHint("暂无主题，请先在服务器管理中创建。")
                        else if(row?.optBoolean("_waiting")==true)SettingsHint("等待首次上报，收到数据后自动匹配样式。")
                        if(row!=null&&sourceFilter!="*"&&row.optString("application_id")!=sourceFilter)
                            SettingsHint("已保留当前主题，选择其他主题后才会更换。")
                    }
                }}
                if(row!=null){
                    if(section == 0 && !row.optBoolean("_waiting"))item { WidgetMetricSelector(row,WidgetConfigRules.resolved(row,config)){next->draft=next.toString()} }
                    if (section == 1) {
                    if(row.optBoolean("_waiting"))item{SettingsGroup(androidx.compose.ui.res.stringResource(io.github.beacon.app.R.string.widget_display_style)){Column(Modifier.padding(BeaconUiMetrics.CardInset)){SettingsHint("收到数据后自动匹配样式。")}}}
                    else item { WidgetTemplateSelector(row,WidgetConfigRules.resolved(row,config),previewSize){value->update{val suggested=WidgetConfigRules.resolved(row,it);it.put("template",value);if(!it.has("metrics"))it.put("metrics",suggested.optJSONArray("metrics")?:JSONArray(WidgetConfigRules.defaults(row,it).map{block->block.optString("id")}))}} }
                    item { WidgetSimpleAppearance(row,config){next->draft=next.toString()} }
                    }
                    if (section == 0) {
                    item { SettingsGroup("名称与标题") { Column(Modifier.padding(BeaconUiMetrics.CardInset)){
                        BeaconTextField(config.optString("instance_name"),{value->update{it.put("instance_name",WidgetTextLimits.cap(value,24))}},Modifier.fillMaxWidth(),label={BeaconText("组件名称")},labelText="组件名称",singleLine=true,placeholder="仅在管理页显示")
                        BeaconTextField(config.optString("title"),{value->update{it.put("title",if(value.codePointCount(0,value.length)>12)value.substring(0,value.offsetByCodePoints(0,12))else value)}},Modifier.fillMaxWidth(),label={BeaconText("桌面标题")},labelText="桌面标题",singleLine=true,placeholder="留空使用主题名称")
                        SettingsHint("桌面标题最多12字，留空使用主题名称。")
                    }}}
                    }
                    if (section == 1) {
                    if(!row.optBoolean("_waiting") && WidgetConfigRules.resolved(row,config).optString("template")=="text_list")
                        item { WidgetListSettings(WidgetConfigRules.resolved(row,config)){next->draft=next.toString()} }
                    if(!row.optBoolean("_waiting"))item { WidgetTuningSettings(WidgetConfigRules.resolved(row,config)){next->draft=next.toString()} }
                    if(!row.optBoolean("_waiting") && WidgetConfigRules.resolved(row,config).optString("template") !in listOf("text","countdown"))
                        item { WidgetMoreSettings(row,WidgetConfigRules.resolved(row,config)){next->draft=next.toString()} }
                    }
                    if (section == 2) {
                    item { WidgetDisplaySettings(row,config){next->draft=next.toString()} }
                    item { SettingsGroup(androidx.compose.ui.res.stringResource(io.github.beacon.app.R.string.widget_update_hints)){
                        BeaconDropdownPreference("刷新策略",listOf("及时 · 约5秒","均衡 · 任务约5秒，其他约15秒","省电 · 约1分钟"),listOf("fast","balanced","economy").indexOf(config.optString("refresh","balanced")).coerceAtLeast(0),settingsRow=true,icon=BeaconIcons.Sync){index->update{it.put("refresh",listOf("fast","balanced","economy")[index])}}
                        SettingsPreferenceRows{
                            BeaconPreferenceToggle("显示更新时间","空间不足时自动隐藏",config.optBoolean("updated",true)){value->update{it.put("updated",value)}}
                        }
                    }}
                    }

                }
            }else if(row!=null){
                item { WidgetStateDetail(row,id,cache,onEdit={if(existing){baseline=draft;editing=true}else feedback="请长按桌面空白处，从小组件列表选择 Beacon；添加后可在管理页面编辑。"}) }
            }else item { SettingsGroup("内容不可用"){Column(Modifier.padding(BeaconUiMetrics.CardInset)){SettingsHint("原有配置保留，可返回设置重新选择数据。")}} }
        }
    }
    if(feedback.isNotBlank())BeaconAlertDialog(onDismissRequest={feedback=""},title={BeaconText("小组件")},text={BeaconText(feedback)},confirmButton={BeaconButton(onClick={feedback=""}){BeaconText("知道了")}})
    if(discard)BeaconConfirmDialog("放弃修改？","未保存的设置将不会应用到桌面。",onDismiss={discard=false},onConfirm={discard=false;draft=baseline;if(detail)editing=false else onExit()},confirmText="放弃修改",dismissText="继续编辑",danger=false)
}
