package io.github.beacon.app.domain.model

data class MessageQuery(
    val search: String = "",
    val serverId: String = "",
    val before: Long = Long.MAX_VALUE,
    val readFilter: MessageReadFilter = MessageReadFilter.ALL,
    val anchor: MessageKey? = null,
    val appId: String = "",
    val group: String = "",
    val since: Long = 0,
) {
    val groupFilter: String
        get() = search.takeIf { it.startsWith("group:") }?.removePrefix("group:") ?: ""

    val applicationFilter: String
        get() = search.takeIf { it.startsWith("app:") }?.removePrefix("app:") ?: ""

    val textSearch: String
        get() = if (groupFilter.isNotEmpty() || applicationFilter.isNotEmpty()) "" else search

    fun validate() {
        require(search.length <= 256 && serverId.length <= 128 && before > 0)
        require(appId.length <= 256 && group.length <= 256 && since >= 0)
        anchor?.validate()
    }

    companion object {
        const val PAGE_SIZE = 20
    }
}

data class MessagePage(
    val items: List<IncomingMessage>,
    val total: Long,
    val nextBefore: Long?,
    val unread: Long = 0,
    val undo: DeleteUndo? = null,
    val newerCount: Long = 0,
)

/** Only labels and exact match keys cross IPC, never message bodies. */
data class MessageScope(val application: Boolean, val key: String, val label: String) {
    companion object { const val PAGE_SIZE = 32 }
}
