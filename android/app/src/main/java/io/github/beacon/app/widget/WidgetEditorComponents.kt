package io.github.beacon.app.widget

import android.appwidget.AppWidgetManager
import io.github.beacon.app.domain.model.DataStatus
import android.util.SizeF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.beacon.app.data.local.StateCache
import io.github.beacon.app.feature.messages.MessageActionsPanel
import io.github.beacon.app.feature.messages.StructuredBlocksPanel
import io.github.beacon.app.ui.components.*
import io.github.beacon.app.ui.icons.BeaconIcons
import org.json.JSONArray
import org.json.JSONObject
import io.github.beacon.app.data.remote.topicSnapshot
import io.github.beacon.app.core.labelResource

@Composable
internal fun WidgetPreview(row:JSONObject?,config:JSONObject,size:SizeF,actual:Boolean,format:WidgetFormat,error:String?=null) {
    val dark=when(config.optString("background","system")){"light"->false;"dark"->true;else->androidx.compose.foundation.isSystemInDarkTheme()}
    val density=LocalDensity.current.density
    val clock=rememberWidgetClock(row,config)
    Column(Modifier.fillMaxWidth().padding(BeaconUiMetrics.CardInset),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(BeaconUiMetrics.Gap8)) {
        BoxWithConstraints(Modifier.fillMaxWidth(),contentAlignment=Alignment.Center) {
            val factor=minOf(1f,maxWidth.value/size.width,184f/size.height)
            val bitmap=remember(WidgetPerformance.displayKey(row,config,clock),size,dark,density,factor){WidgetRenderer.render(row,config,size.width.toInt(),size.height.toInt(),dark,density*factor)}
            Box(Modifier.width((size.width*factor).dp).height((size.height*factor).dp)){
                if(config.optString("background")=="transparent")Canvas(Modifier.fillMaxSize()){
                    val cell=12.dp.toPx()
                    for(x in 0..(this.size.width/cell).toInt())for(y in 0..(this.size.height/cell).toInt())drawRect(if((x+y)%2==0)Color.LightGray.copy(alpha=.25f)else Color.Gray.copy(alpha=.08f),Offset(x*cell,y*cell),Size(cell,cell))
                }
                Image(bitmap.asImageBitmap(),"组件预览",Modifier.fillMaxSize().testTag("widget-preview"))
            }
        }
        BeaconText("${format.label} · ${size.width.toInt()} × ${size.height.toInt()} dp · ${if(actual)"桌面尺寸"else"默认尺寸"}",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant,maxLines=1)
        if (error != null) BeaconText(error, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error)

    }
}

@Composable
internal fun WidgetMetricSelector(row:JSONObject,config:JSONObject,onChange:(JSONObject)->Unit){
    val blocks=row.optJSONArray("blocks")?:JSONArray()
    val available=WidgetConfigRules.available(row)
    val ids=config.optJSONArray("metrics")?:JSONArray()
    val chosen=(0 until ids.length()).map{ids.optString(it)}
    val ordered=chosen.map{key->available.firstOrNull{it.optString("id")==key}?:JSONObject().put("id",key).put("label","内容已失效") }+available.filter{it.optString("id") !in chosen}
    val latest by rememberUpdatedState(config)
    val changed by rememberUpdatedState(onChange)
    val move by rememberUpdatedState<(String,Int)->Unit>({key,delta->
        val array=latest.optJSONArray("metrics")?:JSONArray();val values=(0 until array.length()).map{array.optString(it)}.toMutableList()
        val index=values.indexOf(key);val next=index+delta
        if(index>=0&&next in values.indices){java.util.Collections.swap(values,index,next);changed(JSONObject(latest.toString()).put("metrics",JSONArray(values)))}
    })
    WidgetOptionGroup("选择与排序"){
        Column(Modifier.padding(horizontal=BeaconUiMetrics.CardInset)){
            ordered.forEach{block->
                val key=block.optString("id");val selected=key in chosen
                key(key){
                    var rowHeight by remember{mutableIntStateOf(1)}
                    var distance by remember{mutableFloatStateOf(0f)}
                    Row(Modifier.fillMaxWidth().heightIn(min=BeaconUiMetrics.FieldMinHeight).onSizeChanged{rowHeight=it.height}
                        .pointerInput(key){detectDragGesturesAfterLongPress(onDragStart={distance=0f},onDragEnd={distance=0f},onDragCancel={distance=0f}){change,drag->
                            change.consume();distance+=drag.y
                            if(kotlin.math.abs(distance)>rowHeight*.7f){move(key,if(distance>0)1 else -1);distance=0f}
                        }},verticalAlignment=Alignment.CenterVertically){
                        Row(Modifier.weight(1f).toggleable(selected,role=Role.Checkbox){check->
                            val next=if(check)chosen+key else chosen-key
                            onChange(JSONObject(config.toString()).put("metrics",JSONArray(next)))
                        },verticalAlignment=Alignment.CenterVertically){
                        BeaconCheckbox(selected,null)
                        Column(Modifier.weight(1f)){
                            BeaconText(block.optString("label",key),style=MaterialTheme.typography.bodyLarge,maxLines=2,overflow=TextOverflow.Ellipsis)
                            BeaconText(if(selected)"第 ${chosen.indexOf(key)+1} 项"else"未选择",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        }
                        if (selected && chosen.size > 1) BeaconIconButton(onClick={move(key,-1)},enabled=selected&&chosen.indexOf(key)>0){Icon(BeaconIcons.Arrow,"上移 ${block.optString("label")}",Modifier.rotate(270f))}
                        if (selected && chosen.size > 1) BeaconIconButton(onClick={move(key,1)},enabled=selected&&chosen.indexOf(key)<chosen.lastIndex){Icon(BeaconIcons.Arrow,"下移 ${block.optString("label")}",Modifier.rotate(90f))}
                    }
                }
            }
            if (chosen.size > 1) Box(Modifier.padding(vertical=BeaconUiMetrics.Gap8)){SettingsHint("长按拖动排序")}
        }
    }
}

@Composable
internal fun WidgetTemplateSelector(row:JSONObject,config:JSONObject,size:SizeF,onSelect:(String)->Unit){
    WidgetOptionGroup("") {
        Column(Modifier.padding(BeaconUiMetrics.CardInset),verticalArrangement=Arrangement.spacedBy(BeaconUiMetrics.Gap8)){
            var showUnavailable by remember { mutableStateOf(false) }
            val current = config.optString("template")
            val recommended = WidgetConfigRules.recommend(row)
            val problems = WidgetRenderer.templates.associateWith {
                WidgetConfigRules.layoutError(row, JSONObject(config.toString()).put("template", it),
                    size.width.toInt(), size.height.toInt())
            }
            val unavailable = problems.count { it.value != null && it.key != current }
            if (unavailable > 0) SettingsRow("当前不可用（$unavailable）", "", BeaconIcons.Info,
                iconTint = MaterialTheme.colorScheme.onSurfaceVariant, compact = true,
                expanded = showUnavailable, onClick = { showUnavailable = !showUnavailable })
            problems.keys.filter { showUnavailable || it == current || problems[it] == null }
                .sortedBy { when {
                    it == current -> 0
                    problems[it] != null -> 3
                    it == recommended -> 1
                    else -> 2
                } }.chunked(2).forEach { pair ->
                Row(horizontalArrangement=Arrangement.spacedBy(BeaconUiMetrics.Gap8)){
                    pair.forEach{template->
                        val index=WidgetRenderer.templates.indexOf(template)
                        val problem = problems[template]
                        Box(Modifier.weight(1f)){
                            BeaconFilterChip(config.optString("template")==template,{onSelect(template)},label={
                                CompositionLocalProvider(LocalButtonLabel provides false){
                                Column(Modifier.fillMaxWidth().padding(vertical=BeaconUiMetrics.Gap8),verticalArrangement=Arrangement.spacedBy(BeaconUiMetrics.Gap4)){
                                    TemplateGlyph(template,problem==null)
                                    BeaconText(WidgetRenderer.names[index],maxLines=2)
                                    if (problem != null || template == recommended) BeaconText(problem ?: "推荐", style=MaterialTheme.typography.labelSmall)
                                }
                                }
                            },modifier=Modifier.fillMaxWidth(),enabled=problem==null)
                        }
                    }
                    if(pair.size==1)Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun TemplateGlyph(type:String,enabled:Boolean=true){
    val ink=if(enabled)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha=.38f);val muted=MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha=.2f)
    val segmentColors=if(enabled)listOf(ink,MaterialTheme.colorScheme.secondary,MaterialTheme.colorScheme.tertiary)else listOf(ink,ink.copy(alpha=.26f),ink.copy(alpha=.16f))
    Canvas(Modifier.fillMaxWidth().height(32.dp)){
        val stroke=4.dp.toPx()
        when(type){
            "countdown"->{
                val radius=size.height*.38f;val center=Offset(size.width*.24f,size.height/2)
                drawCircle(muted,radius,center,style=Stroke(2.dp.toPx()))
                drawLine(ink,center,Offset(center.x,center.y-radius*.65f),2.dp.toPx(),StrokeCap.Round)
                drawLine(ink,center,Offset(center.x+radius*.55f,center.y),2.dp.toPx(),StrokeCap.Round)
                drawLine(ink,Offset(size.width*.5f,size.height*.5f),Offset(size.width*.9f,size.height*.5f),stroke,StrokeCap.Round)
            }
            "overview_bars","overview_rings","overview_list"->{
                if(type=="overview_rings")drawArc(ink,-90f,260f,false,Offset(0f,0f),Size(size.height,size.height),style=Stroke(stroke,cap=StrokeCap.Round))
                else drawRoundRect(ink,Offset(0f,size.height*.05f),Size(size.width*.32f,size.height*.38f),androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()))
                for(i in 0..1)drawLine(if(i==0)ink else muted,Offset(size.width*.5f,size.height*(.3f+i*.45f)),Offset(size.width*(if(type=="overview_list").95f else .82f),size.height*(.3f+i*.45f)),if(type=="overview_list")2.dp.toPx()else stroke,StrokeCap.Round)
            }
            "text","text_list"->for(i in 0..2){val y=size.height*(.18f+i*.3f);drawLine(if(i==0)ink else muted,Offset(0f,y),Offset(size.width*(if(i==2).6f else .9f),y),2.dp.toPx(),StrokeCap.Round)}
            "numbers"->for(i in 0..1){drawRoundRect(ink,Offset(size.width*i*.5f,size.height*.15f),Size(size.width*.3f,size.height*.4f),androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()));drawLine(muted,Offset(size.width*i*.5f,size.height*.85f),Offset(size.width*(i*.5f+.35f),size.height*.85f),2.dp.toPx())}
            "horizontal_bars"->for(i in 0..1){val y=size.height*(.25f+i*.5f);drawLine(muted,Offset(0f,y),Offset(size.width*.9f,y),stroke,StrokeCap.Round);drawLine(ink,Offset(0f,y),Offset(size.width*(.35f+i*.2f),y),stroke,StrokeCap.Round)}
            "vertical_bars"->for(i in 0..2)drawRect(ink,Offset(size.width*i*.3f,size.height*(.6f-i*.2f)),Size(size.width*.2f,size.height*(.4f+i*.2f)))
            "segmented_ring"->{
                val diameter=size.height*.78f;val origin=Offset((size.width-diameter)/2,(size.height-diameter)/2)
                var start=-90f
                listOf(172f,100f,76f).forEachIndexed{index,sweep->
                    drawArc(segmentColors[index],start,sweep,false,origin,Size(diameter,diameter),style=Stroke(stroke,cap=StrokeCap.Butt))
                    start+=sweep+4f
                }
            }
            "sparkline"->{
                val left=stroke/2;val right=size.width-stroke/2
                val points=listOf(.72f,.5f,.63f,.28f,.4f,.16f).mapIndexed{index,y->Offset(left+(right-left)*index/5,size.height*y)}
                drawLine(muted,Offset(left,size.height*.9f),Offset(right,size.height*.9f),1.dp.toPx())
                val path=androidx.compose.ui.graphics.Path().apply{moveTo(points.first().x,points.first().y);points.drop(1).forEach{lineTo(it.x,it.y)}}
                drawPath(path,ink,style=Stroke(3.dp.toPx(),cap=StrokeCap.Round,join=androidx.compose.ui.graphics.StrokeJoin.Round))
                drawCircle(ink,2.dp.toPx(),points.last())
            }
            else->{val count=if(type=="nested_rings")3 else if(type=="ring_grid")2 else 1
                for(i in 0 until count){val diameter=if(type=="nested_rings")size.height*(.9f-i*.22f)else size.height*.85f;val x=if(type=="ring_grid")size.width*(i*.5f+.1f)else(size.width-diameter)/2;val y=(size.height-diameter)/2
                    drawArc(muted,0f,360f,false,Offset(x,y),Size(diameter,diameter),style=Stroke(stroke))
                    drawArc(ink,-90f,180f+i*40,false,Offset(x,y),Size(diameter,diameter),style=Stroke(stroke,cap=StrokeCap.Round))
                }
            }
        }
    }
}

/** Expanded editor sections sit one level below their summary rows. */
@Composable
internal fun WidgetOptionGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(start = BeaconUiMetrics.Gap12)
            .clip(MaterialTheme.shapes.large)
            .background(if (miuix()) MaterialTheme.colorScheme.onSurface.copy(alpha = .045f)
                else MaterialTheme.colorScheme.surfaceContainerHigh)
    ) {
        if (title.isNotBlank()) SettingsLabel(title, Modifier.padding(top = BeaconUiMetrics.Gap12,
            start = if (miuix()) 0.dp else BeaconUiMetrics.CardInset))
        content()
    }
}

@Composable
internal fun WidgetStateDetail(row:JSONObject,id:Int,cache:StateCache,onEdit:()->Unit){
    val context=androidx.compose.ui.platform.LocalContext.current
    val key=row.optString("local_source")+":"+row.optString("local_identity")
    var notify by remember(key){mutableStateOf(cache.preference("notify:$key")=="1")}
    val array=row.optJSONArray("blocks")?:JSONArray()
    val progress=(0 until array.length()).map{array.getJSONObject(it)}.filter{it.optString("kind")=="progress"}
    var primary by remember(key){mutableStateOf(cache.preference("primary:$key"))}
    val unavailable = row.topicSnapshot().status(System.currentTimeMillis()) in
        setOf(DataStatus.MISSING, DataStatus.WAITING, DataStatus.CLEARED)
    Column(verticalArrangement = Arrangement.spacedBy(BeaconUiMetrics.SettingsGroupGap)) {
        TopicDetailContent(row)
        SettingsGroup("通知设置"){
            SettingsPreferenceRows{
                BeaconPreferenceToggle("状态通知","首次可能提醒，后续静默更新",notify,icon=BeaconIcons.Notifications){value->notify=value;cache.preference("notify:$key",if(value)"1"else"0");cache.preference("dismiss:$key","");StateNotifications.refresh(context);StateRefreshReceiver.schedule(context)}
            }
            io.github.beacon.app.feature.settings.TemporaryMuteAction(
                io.github.beacon.app.domain.model.MuteScope(io.github.beacon.app.domain.model.MuteKind.TOPIC,
                    row.optString("local_source"),row.optString("local_identity")),
                androidx.compose.ui.res.stringResource(io.github.beacon.app.R.string.mute_topic))
            if(notify && !unavailable && progress.size > 1)BeaconDropdownPreference("通知主内容",progress.map{it.optString("label",it.optString("id"))},progress.indexOfFirst{it.optString("id")==primary}.coerceAtLeast(0),settingsRow=true,icon=BeaconIcons.Tune){index->primary=progress[index].optString("id");cache.preference("primary:$key",primary);StateNotifications.refresh(context)}
        }
        if (id != AppWidgetManager.INVALID_APPWIDGET_ID) SettingsGroup("") {
            SettingsRow("编辑小组件", "", BeaconIcons.Widget, onClick = onEdit)
        }
    }
}

@Composable
internal fun TopicDetailContent(row: JSONObject, guidance: String = "") {
    val array = row.optJSONArray("blocks") ?: JSONArray()
    val now=System.currentTimeMillis()
    val dataStatus = row.topicSnapshot().status(now)
    val status = androidx.compose.ui.res.stringResource(dataStatus.labelResource)
    val actions = io.github.beacon.app.data.remote.MessageActionsCodec.decode(row)
    val unavailable = dataStatus in setOf(DataStatus.MISSING, DataStatus.WAITING, DataStatus.CLEARED)
    val hasBlocks = !unavailable && array.length() > 0
    val hasBody = !unavailable && !hasBlocks && row.optString("body").isNotBlank()
    val hasDetails = hasBlocks || (!unavailable && actions.isNotEmpty())
    Column(verticalArrangement=Arrangement.spacedBy(BeaconUiMetrics.SettingsGroupGap)){
        SettingsGroup(""){
            Column(Modifier.padding(BeaconUiMetrics.CardInset),verticalArrangement=Arrangement.spacedBy(BeaconUiMetrics.Gap8)){
                BeaconText(row.optString("title").ifBlank { row.optString("topic_key") },style=MaterialTheme.typography.titleLarge)
                SettingsHint(listOf(row.optString("application_name"),status).filter{it.isNotBlank()}.joinToString(" · "))
                if (guidance.isNotBlank() && !unavailable) SettingsHint(guidance)
                if (!unavailable) {
                    val observed = row.optLong("observed_at_ms")
                    val accepted = row.optLong("accepted_at_ms")
                    if (observed > 0 && observed != accepted) SettingsHint("采样于 " + formatStateTime(observed))
                    if (accepted > 0) SettingsHint("更新于 " + formatStateTime(accepted))
                }
                if (!hasBody && !hasDetails) SettingsHint(when (dataStatus) {
                    DataStatus.WAITING -> "首次上报后，数据会显示在这里。"
                    DataStatus.CLEARED -> "下次上报后将显示新数据。"
                    DataStatus.MISSING -> "此主题已不可用，请检查服务器中的数据主题。"
                    else -> "暂无可显示的内容。"
                })
                if (hasBody)
                    io.github.beacon.app.feature.messages.CopyField("正文", row.optString("body"), showLabel = false)
            }
        }
        if (hasDetails) SettingsGroup("") { Column(Modifier.padding(BeaconUiMetrics.CardInset)){
            if (hasBlocks) StructuredBlocksPanel(array.toString())
            if (actions.isNotEmpty()) MessageActionsPanel(actions,"")
        }}
    }
}

private fun formatStateTime(time:Long)=if(time<=0)"暂无记录"else io.github.beacon.app.domain.policy.DisplayTime.format(time, java.time.ZoneId.systemDefault())
