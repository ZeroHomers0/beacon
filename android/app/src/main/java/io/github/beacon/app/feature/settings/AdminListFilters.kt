package io.github.beacon.app.feature.settings

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import io.github.beacon.app.R
import io.github.beacon.app.ui.icons.BeaconIcons
import io.github.beacon.app.ui.components.*

internal fun adminListMatches(query: String, status: Int, revoked: Boolean, vararg values: String): Boolean {
    if (status == 1 && revoked || status == 2 && !revoked) return false
    val terms = query.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
    return terms.all { term -> values.any { it.contains(term, ignoreCase = true) } }
}

@androidx.compose.runtime.Stable
internal class AdminListFilterState {
    var deviceQuery by androidx.compose.runtime.mutableStateOf("")
    var applicationQuery by androidx.compose.runtime.mutableStateOf("")
    var deviceStatus by androidx.compose.runtime.mutableIntStateOf(0)
    var applicationStatus by androidx.compose.runtime.mutableIntStateOf(0)
    var applicationDevice by androidx.compose.runtime.mutableStateOf("")
    var topicSearch by androidx.compose.runtime.mutableStateOf("")
    var topicDevice by androidx.compose.runtime.mutableStateOf("")
    var topicApplication by androidx.compose.runtime.mutableStateOf("*")
    var topicStatus by androidx.compose.runtime.mutableStateOf("all")
    var topicOffset by androidx.compose.runtime.mutableIntStateOf(0)
    var topicOpen by androidx.compose.runtime.mutableStateOf(false)

    fun matchesDevice(d: AdminDevice) = adminListMatches(deviceQuery, 0, d.revoked, d.name, d.id)

    fun matchesApplication(app: AdminApplication, devices: List<AdminDevice>): Boolean {
        if (applicationDevice.isNotBlank() && app.deviceId != applicationDevice) return false
        val owner = devices.find { it.id == app.deviceId }?.name.orEmpty()
        return adminListMatches(applicationQuery, 0, app.revoked, app.name, app.id, owner, app.deviceId)
    }

    fun activeFilters(application: Boolean, devices: List<AdminDevice>) = buildList {
        val status = if (application) applicationStatus else deviceStatus
        if (status != 0) add(ActiveFilter(statusLabels(application)[status]) {
            if (application) applicationStatus = 0 else deviceStatus = 0
        })
        if (application && applicationDevice.isNotBlank()) {
            val name = devices.find { it.id == applicationDevice }?.name.orEmpty().ifBlank { applicationDevice.take(12) }
            add(ActiveFilter("设备 · $name") { applicationDevice = "" })
        }
    }
}

private fun statusLabels(application: Boolean) =
    if (application) listOf("全部", "有效", "已撤销") else listOf("全部", "已绑定", "已解绑")

@Composable
internal fun AdminListFilterAction(
    filters: AdminListFilterState, application: Boolean, devices: List<AdminDevice>,
    total: Int, active: Int, enabled: Boolean,
) {
    var open by androidx.compose.runtime.remember(application) { androidx.compose.runtime.mutableStateOf(false) }
    val status = if (application) filters.applicationStatus else filters.deviceStatus
    Box {
        BeaconActionIcon(BeaconIcons.Filter, stringResource(R.string.admin_filter_title), enabled,
            showBadge = status != 0 || (application && filters.applicationDevice.isNotBlank())) { open = true }
        BeaconDropdownMenu(open, { open = false }) {
            FilterHeading(if (application) "应用状态" else "绑定状态")
            val counts = listOf(total, active, total - active)
            statusLabels(application).forEachIndexed { index, label ->
                FilterChoice("$label " + counts[index], status == index) {
                    if (application) filters.applicationStatus = index else filters.deviceStatus = index
                    open = false
                }
            }
            if (application) {
                FilterHeading("所属设备")
                val options = listOf("" to stringResource(R.string.settings_all_devices)) +
                    devices.map { it.id to it.name.ifBlank { it.id } }
                options.forEach { (id, name) ->
                    FilterChoice(name, filters.applicationDevice == id) {
                        filters.applicationDevice = id
                        open = false
                    }
                }
            }
        }
    }
}

@Composable
internal fun AdminListSearch(query: String, onQuery: (String) -> Unit, label: String) {
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    BeaconSearchBox(query, onQuery, label, onSearch = { focus.clearFocus() })
}

internal fun priorityShortLabel(value: Int): Int = when {
    value <= 1 -> R.string.settings_priority_save
    value <= 3 -> R.string.settings_priority_silent
    value <= 7 -> R.string.settings_priority_normal
    else -> R.string.settings_priority_important
}

internal fun topicStatusOptions(catalog: Boolean) = buildMap {
    put("all", "全部状态")
    if (catalog) put("waiting", "等待数据")
    put("active", "数据有效")
    put("stale", "数据较旧")
    put("expired", "已过期")
    if (!catalog) put("deleted", "已清空")
}

internal fun AdminListFilterState.topicFilters(state: AdminUiState): List<ActiveFilter> = buildList {
    if (topicStatus != "all") add(ActiveFilter(topicStatusOptions(state.topicCatalog)[topicStatus] ?: topicStatus) {
        topicStatus = "all"
        topicOffset = 0
    })
    if (topicDevice.isNotEmpty()) {
        val name = state.devices.find { it.id == topicDevice }?.name.orEmpty().ifBlank { topicDevice.take(12) }
        add(ActiveFilter("设备 · $name") { topicDevice = ""; topicOffset = 0 })
    }
    if (topicApplication != "*") {
        val name = if (topicApplication.isEmpty()) "未关联应用" else state.applications
            .find { it.id == topicApplication }?.name.orEmpty().ifBlank { topicApplication.take(12) }
        add(ActiveFilter("应用 · $name") { topicApplication = "*"; topicOffset = 0 })
    }
}

@Composable
internal fun AdminTopicFilterAction(
    filters: AdminListFilterState, devices: List<AdminDevice>, applications: List<AdminApplication>,
    enabled: Boolean, catalog: Boolean,
) {
    fun finish() {
        filters.topicOffset = 0
        filters.topicOpen = false
    }
    Box {
        BeaconActionIcon(BeaconIcons.Filter, "筛选数据主题", enabled,
            showBadge = filters.topicStatus != "all" || filters.topicDevice.isNotBlank() || filters.topicApplication != "*") {
            filters.topicOpen = true
        }
        BeaconDropdownMenu(filters.topicOpen, { filters.topicOpen = false }) {
            FilterHeading("数据状态")
            topicStatusOptions(catalog).forEach { (id, label) ->
                FilterChoice(label, filters.topicStatus == id) { filters.topicStatus = id; finish() }
            }
            FilterHeading("所属设备")
            (listOf("" to "全部设备") + devices.map { it.id to it.name.ifBlank { it.id } }).forEach { (id, label) ->
                FilterChoice(label, filters.topicDevice == id) {
                    if (filters.topicDevice != id) filters.topicApplication = "*"
                    filters.topicDevice = id
                    finish()
                }
            }
            FilterHeading("发送应用")
            val apps = applications.filter { filters.topicDevice.isBlank() || it.deviceId == filters.topicDevice }
            (listOf("*" to "全部应用", "" to "未关联应用") + apps.map { it.id to it.name.ifBlank { it.id } })
                .forEach { (id, label) ->
                    FilterChoice(label, filters.topicApplication == id) { filters.topicApplication = id; finish() }
                }
        }
    }
}

@Composable
internal fun AdminOverviewActions(state: AdminUiState, model: ServerAdminViewModel) {
    if (!state.loggedIn) return
    BeaconRefreshAction(stringResource(R.string.admin_refresh), !state.busy,
        state.busy, onClick = model::refresh)
    BeaconActionIcon(io.github.beacon.app.ui.icons.BeaconIcons.Logout,
        stringResource(R.string.admin_logout), !state.busy, onClick = model::requestLogout)
}

@Composable
internal fun AdminManagementActions(state: AdminUiState, model: ServerAdminViewModel, application: Boolean) {
    val filters = model.listFilters
    val revoked = if (application) state.applications.filter { filters.matchesApplication(it, state.devices) }.map { it.revoked }
        else state.devices.filter(filters::matchesDevice).map { it.revoked }
    AdminListFilterAction(filters, application, state.devices, revoked.size, revoked.count { !it }, state.loggedIn)
    BeaconActionIcon(io.github.beacon.app.ui.icons.BeaconIcons.Add,
        stringResource(if (application) R.string.admin_create_application else R.string.admin_create_binding),
        state.loggedIn && !state.busy, onClick = model::showCreation)
}
