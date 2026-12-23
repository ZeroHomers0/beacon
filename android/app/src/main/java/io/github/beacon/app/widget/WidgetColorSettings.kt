package io.github.beacon.app.widget

import androidx.compose.runtime.*
import androidx.compose.ui.res.stringResource
import io.github.beacon.app.R
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import io.github.beacon.app.ui.components.*
import io.github.beacon.app.ui.icons.BeaconIcons
import org.json.JSONObject

internal object WidgetColors {
    val names=listOf("自动","蓝色","紫色","绿色","橙色","红色","青色","粉色")
    val values=listOf("","#3478F6","#8B70E8","#29B86A","#E99A32","#E65B65","#29AEB6","#D775B1")
    fun defaultMode(config: JSONObject): Int = when {
        config.optString("global_color").isNotBlank() -> 2
        config.optString("color") == "semantic" -> 1
        else -> 0
    }

    fun withDefaultMode(config: JSONObject, mode: Int): JSONObject = JSONObject(config.toString()).apply {
        when (mode) {
            0 -> { put("global_color", ""); put("color", "fixed") }
            1 -> { put("global_color", ""); put("color", "semantic") }
            2 -> if (optString("global_color").isBlank()) put("global_color", values[1])
        }
    }

    fun resolve(config:JSONObject,id:String=""):Int? {
        val raw=config.optJSONObject("content_colors")?.optString(id).orEmpty().ifBlank{config.optString("global_color")}
        return raw.takeIf { it.matches(Regex("#[0-9a-fA-F]{6}")) }?.let { android.graphics.Color.parseColor(it) }
    }
}

@Composable
internal fun WidgetColorSettings(row:JSONObject,config:JSONObject,onChange:(JSONObject)->Unit,advanced:Boolean=true){
    var reset by remember{mutableStateOf(false)}
    val resolved = WidgetConfigRules.resolved(row, config)
    val template = resolved.optString("template", "horizontal_bars")
    val selected = WidgetConfigRules.selected(row, resolved)
    val textOnly = template in listOf("text", "text_list")
    val segmented = template == "segmented_ring"
    val bandBlocks = when (template) {
        "horizontal_bars", "single_ring", "nested_rings", "ring_grid" -> selected
        "overview_rings" -> selected.filter { it.optString("kind") in listOf("progress", "metric") }.take(1)
        else -> emptyList()
    }.filter { (it.optJSONArray("bands")?.length() ?: 0) > 0 }
    val usableBands = bandBlocks.any { WidgetColors.resolve(config, it.optString("id")) == null }
    WidgetOptionGroup(if(advanced) "单项颜色" else "") {
        if (advanced) {
            (if(template=="text") emptyList() else selected).forEach { block ->
                val id=block.optString("id")
                BeaconDropdownPreference(block.optString("label",id),
                    WidgetColors.names.mapIndexed { i,name -> if(i==0) "跟随默认" else name },
                    WidgetColors.values.indexOf(config.optJSONObject("content_colors")?.optString(id).orEmpty()).coerceAtLeast(0),
                    settingsRow=true,icon=BeaconIcons.Palette,itemLeading={ColorDot(it)}) { index ->
                    val colors=JSONObject(config.optJSONObject("content_colors")?.toString()?:"{}")
                    if(index==0) colors.remove(id) else colors.put(id,WidgetColors.values[index])
                    onChange(JSONObject(config.toString()).put("content_colors",colors))
                }
            }
        } else {
            if (!row.optBoolean("_waiting")) {
                val raw = config.optString("global_color")
                val custom = raw.isNotBlank() && raw !in WidgetColors.values
                var picking by remember { mutableStateOf(false) }
                if (picking) {
                    var color by remember { mutableStateOf(Color(WidgetColors.resolve(config) ?: 0xff3478f6.toInt())) }
                    val hex = "#%06X".format(color.toArgb() and 0xffffff)
                    BeaconAlertDialog(onDismissRequest = { picking = false },
                        title = { BeaconText("自定义颜色") },
                        text = {
                            Column {
                                Box(Modifier.fillMaxWidth().height(32.dp).background(color, MaterialTheme.shapes.small))
                                BeaconText(hex)
                                if (miuix()) top.yukonga.miuix.kmp.basic.ColorPalette(color, { color = it.copy(alpha = 1f) })
                                else {
                                    androidx.compose.material3.Slider(color.red, { color = color.copy(red = it) })
                                    androidx.compose.material3.Slider(color.green, { color = color.copy(green = it) })
                                    androidx.compose.material3.Slider(color.blue, { color = color.copy(blue = it) })
                                }
                            }
                        },
                        confirmButton = { BeaconButton({ onChange(JSONObject(config.toString()).put("global_color", hex)); picking = false }) { BeaconText("应用") } },
                        dismissButton = { BeaconCancelButton(onClick = { picking = false }) })
                }
                val modes = when {
                    textOnly -> listOf("跟随背景")
                    segmented -> listOf("按区段分色")
                    else -> listOf("按内容区分", "按数据状态")
                }
                val customIndex = modes.size + WidgetColors.values.size - 1
                val current = when {
                    custom -> customIndex
                    raw.isNotBlank() -> modes.size + WidgetColors.values.indexOf(raw) - 1
                    modes.size > 1 -> WidgetColors.defaultMode(config)
                    else -> 0
                }
                BeaconDropdownPreference(
                    if (textOnly) "文字颜色" else "默认配色",
                    modes + WidgetColors.names.drop(1) + (if (custom) raw else "自定义颜色"),
                    current, settingsRow = true, icon = BeaconIcons.Palette,
                    itemLeading = { index ->
                        when {
                            index < modes.size -> ColorDot(0)
                            index == customIndex -> androidx.compose.material3.Icon(BeaconIcons.Palette, null, Modifier.size(16.dp))
                            else -> ColorDot(index - modes.size + 1)
                        }
                    },
                ) { index ->
                    when {
                        index == customIndex -> picking = true
                        index < modes.size -> onChange(if (textOnly || segmented)
                            JSONObject(config.toString()).put("global_color", "")
                            else WidgetColors.withDefaultMode(config, index))
                        else -> onChange(JSONObject(config.toString()).put("global_color",
                            WidgetColors.values[index - modes.size + 1]))
                    }
                }
                if (custom) SettingsTextAction("调整自定义颜色", BeaconIcons.Palette) { picking = true }
            }
            if (bandBlocks.isNotEmpty()) SettingsPreferenceRows {
                BeaconPreferenceToggle("按区间着色",
                    if(usableBands) "按进度区间分色"
                    else "切回自动配色后可用",
                    config.optBoolean("bands"),enabled=usableBands) { value ->
                    onChange(JSONObject(config.toString()).put("bands",value))
                }
            }
            BeaconDropdownPreference("卡片背景",listOf("跟随系统","浅色","深色","透明"),
                listOf("system","light","dark","transparent").indexOf(config.optString("background","system")).coerceAtLeast(0),
                settingsRow=true,icon=BeaconIcons.ThemeMode) { index ->
                onChange(JSONObject(config.toString()).put("background",listOf("system","light","dark","transparent")[index]))
            }
            val defaults=WidgetConfiguration.resetAppearance(config.toString())
            if (!WidgetConfiguration.equivalent(config.toString(), defaults.toString(), config.optString("format"))) {
                SettingsRow(stringResource(R.string.widget_restore_appearance), "",
                    BeaconIcons.ThemeMode, iconTint = MaterialTheme.colorScheme.onSurface,
                    command = true, onClick = { reset = true })
            }
        }
    }
    if(reset)BeaconConfirmDialog(stringResource(R.string.widget_restore_appearance),
        stringResource(R.string.widget_restore_appearance_confirm),onDismiss={reset=false},
        onConfirm={reset=false;onChange(WidgetConfiguration.resetAppearance(config.toString()))},
        confirmText=stringResource(R.string.widget_restore_defaults),danger=false)
}

@Composable private fun ColorDot(index:Int){
    if (index == 0) {
        androidx.compose.material3.Icon(BeaconIcons.Palette, "自动配色", Modifier.size(16.dp))
        return
    }
    val color=WidgetColors.values.getOrNull(index)?.takeIf{it.isNotEmpty()}?.let{Color(android.graphics.Color.parseColor(it))}?:MaterialTheme.colorScheme.onSurfaceVariant
    Box(Modifier.size(16.dp).background(color,CircleShape).border(1.dp,MaterialTheme.colorScheme.outline,CircleShape).semantics{contentDescription=WidgetColors.names.getOrElse(index){"自动"}+"色样"})
}
