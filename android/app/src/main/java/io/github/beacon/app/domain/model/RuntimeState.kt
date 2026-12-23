package io.github.beacon.app.domain.model

/** Public binding identifiers only. Manual token configurations have no local device identity. */
data class ConnectionSummary(val endpoint: String = "", val serverId: String = "", val deviceId: String = "")

data class RuntimeState(
    val configuredEndpoint: String = "",
    val serverChecking: Boolean = false,
    val serverReachable: Boolean? = null,
    val serverCheckResult: String = "尚未检测",
    val serverCheckedAtMs: Long = 0L,
    val connectionSummaryLoaded: Boolean = false,
    val status: OperationStatus = OperationStatus.connectionLost("接收服务尚未验证"),
    val messages: List<IncomingMessage> = emptyList(),
    val messagesLoaded: Boolean = false,
    val messageTotal: Long = 0L,
    val messageUnread: Long = 0L,
    val newMessageCount: Long = 0L,
    val anchoredHistory: Boolean = false,
    val messageQuery: MessageQuery = MessageQuery(),
    val messagePageIndex: Int = 0,
    val dataBusy: Boolean = false,
    val messageLoadFailed: Boolean = false,
    val selectedMessage: IncomingMessage? = null,
    val nextMessageCursor: Long? = null,
    val transportBusy: Boolean = false,
    val pollingState: PollingState = PollingState(),
    val receivePlan: ReceivePlan = ReceivePlan(),
    val receivePlanLoaded: Boolean = false,
    val realtimeStatus: String = "即时接收未启动",
    val realtimeRunning: Boolean = false,
    val realtimeDiagnostics: RealtimeDiagnostics = RealtimeDiagnostics(),
    val recovery: RecoverySnapshot = RecoverySnapshot(),
    val deliveryRevision: Long = 0,
    val lastManualOutcome: SyncOutcome? = null,
    val runtimeConnected: Boolean = false,
    val cleanupPreview: CleanupPreview? = null,
    val cleanupPreviewFresh: Boolean = false,
    val cleanupPolicy: CleanupPolicy? = null,
    val connectionSummary: ConnectionSummary = ConnectionSummary(),
) {
    val messageBusy: Boolean
        get() = dataBusy || transportBusy
}
