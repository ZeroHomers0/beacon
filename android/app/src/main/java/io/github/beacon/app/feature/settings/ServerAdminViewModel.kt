package io.github.beacon.app.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.beacon.app.R
import io.github.beacon.app.data.remote.AdminRequestException
import io.github.beacon.app.data.remote.ServerAdminClient
import io.github.beacon.app.data.remote.ServerAdministration
import io.github.beacon.app.domain.model.ProtocolContract
import java.util.concurrent.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

data class AdminDevice(val id: String, val name: String, val revoked: Boolean)

data class AdminApplication(
    val id: String,
    val deviceId: String,
    val name: String,
    val priority: Int,
    val revoked: Boolean,
)

data class AdminSecret(
    val label: Int,
    val value: String,
    val expiresAt: Long = 0,
    val example: String = "",
)

/**
 * A mutation a confirmation dialog is waiting for.
 *
 * The dialog keeps itself open until [AdminUiState.awaiting] clears, so a failure can be shown in
 * place instead of dismissing the dialog and leaving the explanation to a snackbar.
 */
enum class AdminAction {
    CLEAR_MESSAGES,
    DELETE_DEVICE,
    DELETE_APPLICATION,
    CLEAR_STATE,
    MUTATE_TOPIC,
    LOAD_TOPIC,
}

data class AdminUiState(
    val restoring: Boolean = false,
    val restoreFailure: Int? = null,
    val overviewLoaded: Boolean = false,
    val endpoint: String = "",
    val loggedIn: Boolean = false,
    val busy: Boolean = false,
    val feedback: Int? = null,
    val refreshFailure: Int? = null,
    val awaiting: AdminAction? = null,
    val actionFailure: Int? = null,
    val version: String = "—",
    val protocol: Int = 0,
    val serverId: String = "",
    val messages: Long = 0,
    val pending: Long = 0,
    val databaseBytes: Long = 0,
    val devices: List<AdminDevice> = emptyList(),
    val applications: List<AdminApplication> = emptyList(),
    val secret: AdminSecret? = null,
    val testDeviceId: String = "",
    val topicCatalog:Boolean = false,
    val topics:List<JSONObject> = emptyList(),
    val topicsTotal:Int = 0,
    val topicsHasMore:Boolean = false,
    val topicsQuery:String = "",
    val topicsLoaded:Boolean = false,
    val topicsFailure:Int? = null,
    val topicDetail:JSONObject? = null,
    val topicDetailFailure: Int? = null,
) {
    fun listState(empty: Boolean) = io.github.beacon.app.domain.model.AsyncPageState.resolve(
        loaded = overviewLoaded,
        loading = busy,
        failed = refreshFailure != null,
        empty = empty,
    )
}

/** Administrator credentials use an independent Keystore; never saved state or settings exports. */
class ServerAdminViewModel(private val createClient: (String, String) -> ServerAdministration) :
    ViewModel() {
    constructor() : this({ endpoint, token -> ServerAdminClient(endpoint, token) })

    internal var listFilters = AdminListFilterState()
        private set
    private val mutable = MutableStateFlow(AdminUiState(restoring = true))
    val state = mutable.asStateFlow()
    private val mutableCreating = MutableStateFlow(false)
    val creating = mutableCreating.asStateFlow()

    private val mutableLogoutConfirmation = MutableStateFlow(false)
    val logoutConfirmation = mutableLogoutConfirmation.asStateFlow()

    fun requestLogout() {
        if (mutable.value.loggedIn && !mutable.value.busy) mutableLogoutConfirmation.value = true
    }

    fun dismissLogout() { mutableLogoutConfirmation.value = false }

    fun showCreation() {
        if (mutable.value.loggedIn && !mutable.value.busy) {mutable.value=mutable.value.copy(actionFailure=null);mutableCreating.value = true}
    }

    fun dismissCreation() {
        mutableCreating.value = false
    }

    fun selectTestDevice(id: String) {
        mutable.value = mutable.value.copy(testDeviceId = id)
    }

    private var session: ServerAdministration? = null
    private var job: Job? = null
    private var generation = 0

    private var credentialStore: io.github.beacon.app.data.local.TransportSecretStore? = null
    private val credentialMutex = Mutex()
    private var restoreJob: Job? = null
    private var managementRequested = false
    private var overviewRequested = false

    fun restoreSession(context: android.content.Context) {
        if (restoreJob?.isActive == true || (credentialStore != null && mutable.value.restoreFailure == null)) return
        val store =
            credentialStore ?:
            io.github.beacon.app.data.local.TransportSecretStore(
                context.applicationContext,
                "admin_secret",
                "beacon_admin_v1",
            )
        credentialStore = store
        val restoreGeneration = generation
        mutable.value = mutable.value.copy(restoring = true, restoreFailure = null)
        restoreJob = viewModelScope.launch {
            val restored = withContext(Dispatchers.IO) {
                credentialMutex.withLock {
                    runCatching { if (store.isConfigured()) store.load() else null }
                }
            }
            if (generation != restoreGeneration || session != null || mutable.value.busy)
                return@launch
            val saved = restored.getOrNull()
            val client = saved?.let { runCatching { createClient(it.endpoint, it.token) }.getOrNull() }
            session = client
            mutable.value =
                mutable.value.copy(
                    restoring = false,
                    endpoint = client?.endpoint.orEmpty(),
                    loggedIn = client != null,
                    restoreFailure = if (restored.isFailure || (saved != null && client == null))
                        R.string.admin_restore_failed else null,
                )
            if (client != null && managementRequested) loadOnEntry()
        }
    }

    fun loadOnEntry() {
        managementRequested = true
        if (mutable.value.loggedIn && !mutable.value.overviewLoaded && !overviewRequested) {
            overviewRequested = true
            refresh()
        }
    }

    private suspend fun persistCredentials(work: () -> Unit): Boolean =
        withContext(Dispatchers.IO) {
            credentialMutex.withLock { runCatching(work).isSuccess }
        }

    /** The caller shows the outcome in the app-wide snackbar, so the message is consumed once. */
    fun dismissFeedback() {
        if (mutable.value.feedback != null) mutable.value = mutable.value.copy(feedback = null)
    }

    fun logout() {
        dismissLogout()
        dismissCreation()
        generation++
        job?.cancel()
        restoreJob?.cancel()
        session = null
        listFilters = AdminListFilterState()
        overviewRequested = false
        mutable.value = AdminUiState(busy = true)
        val captured = generation
        job = viewModelScope.launch {
            val cleared = persistCredentials { credentialStore?.clear() }
            if (captured == generation) mutable.value = AdminUiState(
                feedback = if (cleared) R.string.admin_logged_out else R.string.admin_credentials_clear_failed,
                restoreFailure = if (cleared) null else R.string.admin_credentials_clear_failed,
            )
        }
    }

    fun login(endpoint: String, token: String) {
        if (mutable.value.busy) return
        val client =
            try {
                createClient(endpoint, token.trim())
            } catch (_: Exception) {
                mutable.value = mutable.value.copy(feedback = R.string.admin_invalid_login)
                return
            }
        session = client
        run(
            R.string.admin_connected,
            onSuccess = {
                val saved = persistCredentials {
                    credentialStore?.save(
                        io.github.beacon.app.domain.model.TransportSettings(
                            client.endpoint,
                            token.trim(),
                        )
                    )
                }
                if (!saved) mutable.value = mutable.value.copy(feedback = R.string.admin_credentials_save_failed)
            },
        ) {
            val overview = client.overview()
            val result = parseOverview(overview).copy(endpoint = client.endpoint, loggedIn = true)
            withTopics(client,result)
        }
    }

    fun refresh() {
        if (mutable.value.secret != null || mutableCreating.value) return
        authenticated(null) { client ->
            withTopics(client,parseOverview(client.overview())
                .copy(
                    endpoint = client.endpoint,
                    loggedIn = true,
                    testDeviceId = mutable.value.testDeviceId,
                ))
        }
    }

    private fun topicsResult(client:ServerAdministration,query:JSONObject,base:AdminUiState=mutable.value):AdminUiState {
        val result=if(base.topicCatalog)client.topics(query)else client.stateTopics(query);val rows=result.getJSONArray("topics")
        return base.copy(topics=List(rows.length()){rows.getJSONObject(it)},topicsTotal=result.getInt("total"),topicsHasMore=result.optBoolean("has_more"),topicsQuery=query.toString(),topicsLoaded=true,topicsFailure=null)
    }
    private fun withTopics(client:ServerAdministration,base:AdminUiState):AdminUiState {
        val query=runCatching{JSONObject(mutable.value.topicsQuery)}.getOrElse{JSONObject().put("device_id","").put("state","all").put("search","").put("limit",50).put("offset",0)}
        return try{topicsResult(client,query,base)}catch(error:Exception){
            if(error is CancellationException||error is AdminRequestException&&error.status in listOf(401,403))throw error
            base.copy(topics=mutable.value.topics,topicsTotal=mutable.value.topicsTotal,topicsHasMore=mutable.value.topicsHasMore,topicsQuery=query.toString(),topicsLoaded=true,topicsFailure=if(error is AdminRequestException&&error.status==404)R.string.admin_unavailable else R.string.admin_request_failed)
        }
    }
    fun loadTopics(query: JSONObject) {
        if (mutable.value.busy) return
        mutable.value = mutable.value.copy(topicsFailure = null)
        authenticated(null) { client -> topicsResult(client, query) }
    }
    fun loadTopic(identity:JSONObject)=authenticated(null, AdminAction.LOAD_TOPIC){client->mutable.value.copy(topicDetail=client.stateTopic(identity).getJSONObject("state"), topicDetailFailure=null)}
    fun dismissTopic(){mutable.value=mutable.value.copy(topicDetail=null, topicDetailFailure=null)}

    private suspend fun refreshAfterTopicMutation(client: ServerAdministration, query: JSONObject) {
        try {
            val result = withContext(Dispatchers.IO) { topicsResult(client, query) }
            mutable.value = result.copy(feedback = mutable.value.feedback)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // The write has already committed. Never invite the user to execute it again.
            mutable.value = mutable.value.copy(
                topicsLoaded = false,
                topicsFailure = R.string.admin_request_failed,
                feedback = R.string.admin_topic_refresh_after_success_failed,
            )
        }
    }

    fun clearTopic(identity:JSONObject,query:JSONObject,onSuccess:()->Unit){
        val client=session?:return
        run(R.string.admin_topic_cleared, AdminAction.CLEAR_STATE, onSuccess={
            onSuccess()
            refreshAfterTopicMutation(client, query)
        }) {
            client.clearStateTopic(identity)
            mutable.value.copy(topicDetail=null, awaiting=null, actionFailure=null)
        }
    }

    fun mutateTopic(action:String,payload:JSONObject,query:JSONObject,onSuccess:()->Unit){
        val client=session?:return
        run(R.string.admin_topic_saved,AdminAction.MUTATE_TOPIC,onSuccess={
            onSuccess()
            refreshAfterTopicMutation(client, query)
        }){
            client.mutateTopic(action,payload)
            mutable.value.copy(topicDetail=null,awaiting=null,actionFailure=null)
        }
    }

    fun createBinding(name: String) =
        authenticated(R.string.admin_binding_created) { client ->
            val result = client.binding(name.trim())
            mutable.value.copy(
                secret =
                    AdminSecret(
                        R.string.admin_binding_code,
                        result.getString("binding_code"),
                        result.getLong("expires_at_ms"),
                    )
            )
        }

    fun bindThisPhone(name: String, onBindingReady: (String, String, String) -> Unit) {
        val client = session ?: return
        var code = ""
        run(
            R.string.admin_binding_started,
            onSuccess = {
                onBindingReady(client.endpoint, code, name)
            },
        ) {
            code = client.binding(name).getString("binding_code")
            mutable.value
        }
    }

    fun createApplication(device: String, name: String, priority: Int) =
        authenticated(R.string.admin_application_created) { client ->
            val result = client.application(device, name.trim(), priority)
            val token = result.getString("token")
            val example =
                "curl -X POST '${client.endpoint}/api/v1/push' " +
                    "-H 'Authorization: Bearer $token' -H 'Content-Type: application/json' " +
                    "-d '{\"title\":\"Beacon\",\"body\":\"Hello\"}'"
            // Update the list locally so a failed follow-up request cannot hide the one-time
            // secret.
            mutable.value.copy(
                secret =
                    AdminSecret(
                        R.string.admin_application_token,
                        token,
                        example = example,
                    ),
                applications =
                    mutable.value.applications +
                        AdminApplication(
                            result.getString("id"),
                            device,
                            result.getString("name"),
                            priority,
                            false,
                        ),
            )
        }

    /** Confirmed mutation and best-effort overview refresh have independent outcomes. */
    private fun mutateOverview(success: Int, action: AdminAction,
        optimistic: (AdminUiState) -> AdminUiState = { it },
        onFailure: (AdminUiState) -> AdminUiState = { it }, work: (ServerAdministration) -> Unit) {
        val client=session ?: return
        run(success,action,onFailure=onFailure,onSuccess={
            try {
                val result=withContext(Dispatchers.IO){parseOverview(client.overview())}
                if(session===client) mutable.value=result.copy(endpoint=client.endpoint,loggedIn=true,busy=true,feedback=success)
            } catch(cancelled:CancellationException){throw cancelled}
            catch(_:Exception){
                if(session===client) mutable.value=mutable.value.copy(
                    refreshFailure=R.string.admin_request_failed,
                    feedback=R.string.admin_topic_refresh_after_success_failed)
            }
        }) {
            work(client)
            optimistic(mutable.value).copy(awaiting=null,actionFailure=null)
        }
    }

    fun clearMessages() = mutateOverview(R.string.admin_messages_cleared,AdminAction.CLEAR_MESSAGES,
        optimistic={it.copy(messages=0,pending=0)}) { it.clearMessages() }

    fun deleteDevice(id: String) = deleteManagedItem(id, device = true)

    fun deleteApplication(id: String) = deleteManagedItem(id, device = false)

    // Both servers require revocation before deletion. If the second request fails,
    // keep the revoked state so a retry only needs the delete request.
    private fun deleteManagedItem(id: String, device: Boolean) {
        val initial = mutable.value
        val revoked = if (device) initial.devices.find { it.id == id }?.revoked
            else initial.applications.find { it.id == id }?.revoked
        if (revoked == null) return
        var revokedNow = false
        mutateOverview(
            if (device) R.string.admin_device_deleted else R.string.admin_application_deleted,
            if (device) AdminAction.DELETE_DEVICE else AdminAction.DELETE_APPLICATION,
            optimistic = { current ->
                current.copy(
                    devices = if (device) current.devices.filterNot { it.id == id } else current.devices,
                    applications = current.applications.filterNot { if (device) it.deviceId == id else it.id == id },
                    topicsLoaded = false,
                )
            },
            onFailure = { current ->
                if (!revokedNow) current else current.copy(
                    devices = current.devices.map { if (device && it.id == id) it.copy(revoked = true) else it },
                    applications = current.applications.map {
                        val affected = if (device) it.deviceId == id else it.id == id
                        if (affected) it.copy(revoked = true) else it
                    },
                    feedback = R.string.admin_delete_incomplete,
                    actionFailure = R.string.admin_delete_incomplete,
                )
            },
        ) { client ->
            if (!revoked) {
                if (device) client.revokeDevice(id) else client.revokeApplication(id)
                revokedNow = true
            }
            if (device) client.deleteDevice(id) else client.deleteApplication(id)
        }
    }

    fun test(device: String, title: String, body: String, priority: Int) =
        authenticated(R.string.admin_test_accepted) { client ->
            client.test(device, title, body, priority)
            mutable.value
        }

    fun dismissSecret() {
        mutable.value = mutable.value.copy(secret = null)
    }

    /** Drops a finished dialog's outcome so the next one opens clean. */
    fun dismissAction() {
        if (mutable.value.awaiting == null && mutable.value.actionFailure != null)
            mutable.value = mutable.value.copy(actionFailure = null)
    }

    private fun authenticated(
        success: Int?,
        action: AdminAction? = null,
        work: (ServerAdministration) -> AdminUiState,
    ) {
        val client = session ?: return
        run(success, action) { work(client) }
    }

    private fun run(
        success: Int?,
        action: AdminAction? = null,
        onSuccess: suspend () -> Unit = {},
        onFailure: (AdminUiState) -> AdminUiState = { it },
        work: () -> AdminUiState,
    ) {
        if (mutable.value.busy) return
        val captured = generation
        mutable.value =
            mutable.value.copy(
                busy = true,
                feedback = null,
                refreshFailure = null,
                awaiting = action,
                actionFailure = null,
                topicDetailFailure = if (action == AdminAction.LOAD_TOPIC) null else mutable.value.topicDetailFailure,
            )
        job = viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) { work() }
                if (captured == generation) {
                    // Work may return a copy of the in-flight state. Never retain its pending action.
                    mutable.value = result.copy(busy = true, feedback = success, awaiting = null, actionFailure = null)
                    onSuccess()
                    if (captured == generation) mutable.value = mutable.value.copy(busy = false)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                if (captured != generation) return@launch
                if (failure is AdminRequestException && failure.status in listOf(401, 403)) {
                    session = null
                    val cleared = persistCredentials { credentialStore?.clear() }
                    if (captured != generation) return@launch
                    mutable.value = AdminUiState(endpoint = mutable.value.endpoint)
                    if (!cleared) {
                        mutable.value = mutable.value.copy(restoreFailure = R.string.admin_credentials_clear_failed)
                        return@launch
                    }
                }
                val feedback =
                    when (failure) {
                        is AdminRequestException ->
                            when (failure.status) {
                                401,
                                403 -> R.string.admin_unauthorized
                                404 -> R.string.admin_unavailable
                                409 -> R.string.admin_topic_conflict
                                429 -> R.string.admin_rate_limited
                                507 -> R.string.admin_capacity
                                in 300..399 -> R.string.admin_redirect
                                else -> R.string.admin_request_failed
                            }
                        is io.github.beacon.app.data.remote.AdminInputException -> R.string.admin_input_limits
                        is IllegalArgumentException -> R.string.admin_incompatible
                        else -> R.string.admin_network_failed
                    }
                if (!mutable.value.loggedIn || feedback == R.string.admin_unauthorized) {
                    session = null
                    mutable.value = AdminUiState(endpoint = mutable.value.endpoint, feedback = feedback)
                } else
                    mutable.value =
                        if (action == AdminAction.LOAD_TOPIC)
                            mutable.value.copy(busy=false, awaiting=null, topicDetailFailure=feedback)
                        else if (success == null)
                            mutable.value.copy(
                                busy = false,
                                feedback = null,
                                refreshFailure = feedback,
                                awaiting = null,
                            )
                        else
                            mutable.value.copy(
                                busy = false,
                                feedback = feedback,
                                awaiting = null,
                                actionFailure = feedback,
                            ).let(onFailure)
            }
        }
    }

    companion object {
        internal fun parseOverview(json: JSONObject): AdminUiState {
            // Older servers omitted these fields but expose the same administrative contract.
            require(ProtocolContract.adminSupported(json.optInt("admin_protocol", 1)))
            val devices = json.optJSONArray("devices")
            val applications = json.optJSONArray("applications")
            val storage = json.getJSONObject("storage")
            return AdminUiState(
                overviewLoaded = true,
                topicCatalog = json.optInt("topic_catalog_protocol")==1,
                version = json.optString("version", "—"),
                protocol = json.optInt("protocol", ProtocolContract.MIN_HTTP),
                serverId = json.getString("server_id"),
                messages = storage.getLong("messages"),
                pending = storage.getLong("pending"),
                databaseBytes = storage.getLong("database_allocated_bytes"),
                devices =
                    List(devices?.length() ?: 0) { index ->
                        devices!!.getJSONObject(index).let {
                            AdminDevice(
                                it.getString("device_id"),
                                it.getString("name"),
                                it.getBoolean("revoked"),
                            )
                        }
                    },
                applications =
                    List(applications?.length() ?: 0) { index ->
                        applications!!.getJSONObject(index).let {
                            AdminApplication(
                                it.getString("id"),
                                it.getString("device_id"),
                                it.getString("name"),
                                it.getInt("default_priority"),
                                it.getBoolean("revoked"),
                            )
                        }
                    },
            )
        }
    }
}
