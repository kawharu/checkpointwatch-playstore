package nz.co.checkpointwatch.viewmodel

import android.app.Application
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import android.content.Context
import nz.co.checkpointwatch.GeofenceService
import nz.co.checkpointwatch.data.models.Checkpoint
import nz.co.checkpointwatch.data.models.CheckpointType
import nz.co.checkpointwatch.data.preferences.NotificationPrefs
import nz.co.checkpointwatch.data.repository.CheckpointRepository
import nz.co.checkpointwatch.network.ApiClient
import nz.co.checkpointwatch.network.IntegrityGateException
import nz.co.checkpointwatch.telemetry.TelemetryReporter

data class AddCheckpointState(
    val selectedType: CheckpointType = CheckpointType.POLICE,
    val description: String = "",
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val address: String = ""
)

/** A single integrity transaction from the server's ledger (account tab). */
data class ApiLedgerEntry(
    val id: Long = 0,
    val delta: Double = 0.0,
    val reason: String = "",
    val checkpointId: Long? = null,
    val createdAt: Long = 0L
)

data class UiState(
    val checkpoints: List<Checkpoint> = emptyList(),
    val isAdding: Boolean = false,
    val addState: AddCheckpointState = AddCheckpointState(),
    val selectedCheckpoint: Checkpoint? = null,
    val lastKnownLat: Double? = null,
    val lastKnownLng: Double? = null,
    val geofenceEnabled: Boolean = false,
    val isSyncing: Boolean = false,
    /** Per-type push notification (FCM) toggles. Default: all enabled. */
    val enabledPushTypes: Set<String> = CheckpointType.values().map { it.name }.toSet(),
    /** Per-type geofence alert toggles. Default: all enabled. */
    val enabledGeofenceTypes: Set<String> = CheckpointType.values().map { it.name }.toSet(),
    /** Geofence polling interval in minutes. Default: 5. */
    val geofencePollMinutes: Int = 5,
    /** Transient user-facing error message from a failed sync/save. */
    val lastError: String? = null,
    /** Non-null when the publisher has disabled the app via the remote kill switch. */
    val killMessage: String? = null,
    /** User's integrity score (0–5), served by the backend. */
    val integrityScore: Double = 2.0,
    /** Whether the user is authenticated with a username/password account. */
    val isSignedIn: Boolean = false,
    /** Signed-in username (null when device-only auth). */
    val username: String? = null,
    /** Whether integrity/auth state is currently loading from the server. */
    val isIntegrityLoading: Boolean = false,
    /** Integrity transaction history for the account tab (paginated). */
    val integrityHistory: List<ApiLedgerEntry> = emptyList(),
    /** Total ledger entries (for pagination). */
    val integrityHistoryTotal: Int = 0,
    /** Current history page (1-based). */
    val integrityHistoryPage: Int = 1,
    /** Whether the history request is in flight. */
    val isHistoryLoading: Boolean = false
)

class CheckpointViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = CheckpointRepository(application)
    private val notificationPrefs = NotificationPrefs.getInstance(application)

    private val _uiState = MutableStateFlow(UiState(
        geofenceEnabled = GeofenceService.isRunning.value,
        enabledPushTypes = notificationPrefs.getEnabledTypes(),
        enabledGeofenceTypes = notificationPrefs.getEnabledGeofenceTypes(),
        geofencePollMinutes = notificationPrefs.getGeofencePollMinutes(),
        integrityScore = 2.0,
        isSignedIn = false,
        username = null
    ))
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    /** Event fired when a checkpoint is saved — Activity observes this to show an interstitial. */
    private val _checkpointSavedEvent = MutableSharedFlow<Pair<Double, Double>>(extraBufferCapacity = 1)
    val checkpointSavedEvent: SharedFlow<Pair<Double, Double>> = _checkpointSavedEvent.asSharedFlow()

    init {
        // Observe the local Room database for active checkpoints.
        viewModelScope.launch {
            repository.activeCheckpoints.collect { checkpoints ->
                _uiState.update { it.copy(checkpoints = checkpoints) }
            }
        }

        // Load the server-side integrity profile (device auto-auth) on launch.
        viewModelScope.launch {
            refreshIntegrity()
        }

        // Kick off an initial server sync on launch.
        viewModelScope.launch {
            syncFromServer()
        }

        // Check the remote kill switch on launch so a disabled app is
        // blocked immediately (shows the full-screen kill gate).
        checkKillSwitch(application)

        // Observe the geofence service state.
        viewModelScope.launch {
            GeofenceService.isRunning.collect { running ->
                _uiState.update { it.copy(geofenceEnabled = running) }
            }
        }
    }

    // ── Location ─────────────────────────────────────────────────────

    fun setLastKnownLocation(lat: Double, lng: Double) {
        _uiState.update { it.copy(lastKnownLat = lat, lastKnownLng = lng) }
    }

    // ── Adding checkpoints ───────────────────────────────────────────

    fun startAddingCheckpoint(lat: Double, lng: Double) {
        viewModelScope.launch {
            val address = nz.co.checkpointwatch.util.ReverseGeocoder.getAddressFromCoordinates(
                getApplication(),
                lat,
                lng
            )
            
            _uiState.update {
                it.copy(
                    isAdding = true,
                    addState = AddCheckpointState(
                        latitude = lat, 
                        longitude = lng,
                        address = address ?: ""
                    )
                )
            }
        }
    }

    fun updateAddType(type: CheckpointType) {
        _uiState.update {
            it.copy(addState = it.addState.copy(selectedType = type))
        }
    }

    /**
     * Updates the location of the checkpoint currently being added (from the
     * manual map picker). Reverses geocode the new address so the report
     * screen reflects the selected spot.
     */
    fun updateAddLocation(lat: Double, lng: Double) {
        viewModelScope.launch {
            val address = nz.co.checkpointwatch.util.ReverseGeocoder.getAddressFromCoordinates(
                getApplication(),
                lat,
                lng
            )
            _uiState.update {
                it.copy(
                    addState = it.addState.copy(
                        latitude = lat,
                        longitude = lng,
                        address = address ?: ""
                    )
                )
            }
        }
    }

    fun updateAddDescription(desc: String) {
        _uiState.update {
            it.copy(addState = it.addState.copy(description = desc))
        }
    }

    fun saveCheckpoint(onResult: (Boolean, String?) -> Unit = { _, _ -> }) {
        val state = _uiState.value.addState
        viewModelScope.launch {
            val context = getApplication<Application>()
            val deviceId = try { TelemetryReporter.getDeviceId(context) } catch (_: Exception) { null }
            val checkpoint = Checkpoint(
                type = state.selectedType.name,
                latitude = state.latitude,
                longitude = state.longitude,
                description = state.description
            )
            val result = repository.addCheckpoint(checkpoint, deviceId)

            // Fire launch analytics event for community reporting.
            nz.co.checkpointwatch.util.Analytics.checkpointReported(state.selectedType.name)

            // Refresh integrity (a successful submit earns +0.2).
            refreshIntegrity()

            val e = result.exceptionOrNull()
            if (e is IntegrityGateException) {
                // Integrity gate: block submission, keep the form open, explain why.
                val reason = e.message ?: "Your integrity score is too low to submit checkpoints"
                _uiState.update { it.copy(lastError = reason) }
                onResult(false, reason)
                return@launch
            }

            cancelAdding()
            if (e != null) {
                // Surface sync failure to the user via a transient UI message.
                _uiState.update { it.copy(lastError = e.message ?: "Sync failed") }
                onResult(false, e.message ?: "Sync failed")
                return@launch
            }
            _checkpointSavedEvent.tryEmit(state.latitude to state.longitude)
            onResult(true, null)
        }
    }

    fun cancelAdding() {
        _uiState.update {
            it.copy(
                isAdding = false,
                addState = AddCheckpointState(),   // reset to defaults
                selectedCheckpoint = null
            )
        }
    }

    // ── Checkpoint detail / selection ─────────────────────────────────

    fun selectCheckpoint(checkpoint: Checkpoint) {
        _uiState.update { it.copy(selectedCheckpoint = checkpoint) }
    }

    fun dismissCheckpointDetail() {
        _uiState.update { it.copy(selectedCheckpoint = null) }
    }

    fun removeCheckpoint(id: Long) {
        viewModelScope.launch {
            repository.removeCheckpoint(id)
            _uiState.update { it.copy(selectedCheckpoint = null) }
        }
    }

    // ── Server sync ──────────────────────────────────────────────────

    fun syncFromServer() {
        viewModelScope.launch {
            _uiState.update { it.copy(isSyncing = true) }
            val result = repository.syncFromServer()
            result.exceptionOrNull()?.let { e ->
                _uiState.update { it.copy(lastError = e.message ?: "Sync failed") }
            }
            _uiState.update { it.copy(isSyncing = false) }
        }
    }

    /** Clears the transient error message (e.g. after the user dismisses it). */
    fun clearError() {
        _uiState.update { it.copy(lastError = null) }
    }

    /**
     * Checks the remote kill switch (/api/config). If the publisher has
     * disabled the app, sets [UiState.killMessage] so the UI shows the
     * full-screen kill gate, persists the state so background services
     * suppress notifications, and clears any already-shown alerts.
     * Called on launch and periodically.
     */
    fun checkKillSwitch(appContext: android.content.Context? = null) {
        viewModelScope.launch {
            val ctx: android.content.Context = appContext ?: getApplication()
            val deviceId = try {
                nz.co.checkpointwatch.telemetry.TelemetryReporter.getDeviceId(ctx)
            } catch (_: Exception) { null }
            val result = nz.co.checkpointwatch.network.ApiClient.getConfig(deviceId)
            result.getOrNull()?.let { config ->
                val msg = if (config.killSwitch) {
                    config.message.ifBlank { "Your app has been disabled by the publisher." }
                } else null
                _uiState.update { it.copy(killMessage = msg) }

                // Persist + act on the kill state so background services
                // (FCM, geofence) stop posting notifications immediately.
                nz.co.checkpointwatch.data.preferences.KillSwitchPrefs.getInstance(ctx)
                    .setKilled(config.killSwitch)
                if (config.killSwitch) {
                    nz.co.checkpointwatch.notifications.NotificationHelper.cancelAll(ctx)
                }
            }
        }
    }

    // ── Integrity, Identity & Account Management ────────────────────────

    /**
     * Device auto-auth identity for this install. Used as deviceId for
     * integrity/auth/flag calls. The server creates/returns the user.
     */
    private fun currentDeviceId(): String? {
        return try {
            TelemetryReporter.getDeviceId(getApplication())
        } catch (_: Exception) { null }
    }

    /**
     * Fetches the server-side integrity profile (score, auth type, gate)
     * for the current device and updates [UiState]. Also refreshes the
     * signed-in flag from the server's auth_type.
     */
    fun refreshIntegrity() {
        viewModelScope.launch {
            val deviceId = currentDeviceId() ?: run {
                _uiState.update { it.copy(isIntegrityLoading = false) }
                return@launch
            }
            _uiState.update { it.copy(isIntegrityLoading = true) }
            val result = ApiClient.getIntegrity(deviceId)
            _uiState.update { it.copy(isIntegrityLoading = false) }
            result.getOrNull()?.let { profile ->
                _uiState.update {
                    it.copy(
                        integrityScore = profile.integrity ?: it.integrityScore,
                        isSignedIn = profile.authType == "password",
                        username = if (profile.authType == "password") profile.username ?: it.username else null
                    )
                }
            }
        }
    }

    /**
     * Loads a page of the integrity ledger history for the account tab.
     * [page] is 1-based; results replace the current list.
     */
    fun loadIntegrityHistory(page: Int = 1) {
        viewModelScope.launch {
            val deviceId = currentDeviceId() ?: return@launch
            _uiState.update { it.copy(isHistoryLoading = true) }
            val result = ApiClient.getIntegrityHistory(deviceId, page = page, pageSize = 20)
            _uiState.update { it.copy(isHistoryLoading = false) }
            result.getOrNull()?.let { resp ->
                val entries = (resp.history ?: emptyList()).map {
                    ApiLedgerEntry(
                        id = it.id ?: 0,
                        delta = it.delta ?: 0.0,
                        reason = it.reason ?: "",
                        checkpointId = it.checkpoint_id,
                        createdAt = it.created_at ?: 0L
                    )
                }
                _uiState.update {
                    it.copy(
                        integrityHistory = entries,
                        integrityHistoryTotal = resp.total ?: it.integrityHistoryTotal,
                        integrityHistoryPage = resp.page ?: page,
                        integrityScore = resp.currentIntegrity ?: it.integrityScore
                    )
                }
            }
        }
    }

    /** Registers a username/password account (bumps integrity to 3.0). */
    fun registerAccount(username: String, password: String, onResult: (String?) -> Unit = {}) {
        viewModelScope.launch {
            val deviceId = currentDeviceId()
            val result = ApiClient.registerAccount(username, password, deviceId)
            result.fold(
                onSuccess = {
                    _uiState.update { state ->
                        state.copy(isSignedIn = true, username = username)
                    }
                    onResult(null)
                    refreshIntegrity()
                },
                onFailure = { onResult(it.message ?: "Registration failed") }
            )
        }
    }

    /** Signs in with an existing username/password account. */
    fun login(username: String, password: String, onResult: (String?) -> Unit = {}) {
        viewModelScope.launch {
            val result = ApiClient.login(username, password)
            result.fold(
                onSuccess = {
                    _uiState.update { state ->
                        state.copy(isSignedIn = true, username = username)
                    }
                    onResult(null)
                    refreshIntegrity()
                },
                onFailure = { onResult(it.message ?: "Sign in failed") }
            )
        }
    }

    /**
     * Signs out of the username/password account. The device reverts to
     * device-only auth (its integrity/history are preserved server-side).
     */
    fun logout() {
        _uiState.update { state ->
            state.copy(isSignedIn = false, username = null)
        }
        refreshIntegrity()
    }

    /**
     * Flags an existing active checkpoint for human review. The report is
     * prefilled (checkpoint + reporter locked); the user supplies [reason]
     * and [notes]. [onResult] receives null on success or an error string.
     */
    fun flagCheckpoint(
        checkpointId: Long,
        reason: String,
        notes: String,
        onResult: (String?) -> Unit = {}
    ) {
        viewModelScope.launch {
            val deviceId = currentDeviceId() ?: run {
                onResult("Unknown device identity")
                return@launch
            }
            val result = ApiClient.flagCheckpoint(checkpointId, reason, notes, deviceId)
            result.fold(
                onSuccess = { onResult(null) },
                onFailure = { onResult(it.message ?: "Report failed") }
            )
        }
    }

    // ── Geofence ─────────────────────────────────────────────────────

    fun toggleGeofence() {
        val context = getApplication<Application>()
        val intent = Intent(context, GeofenceService::class.java)
        if (_uiState.value.geofenceEnabled) {
            context.stopService(intent)
        } else {
            context.startForegroundService(intent)
        }
    }

    // ── Notification type toggles ───────────────────────────────────

    /**
     * Enables or disables push notifications (FCM) for a given
     * checkpoint type. Persists to SharedPreferences via NotificationPrefs.
     */
    fun setPushTypeEnabled(type: CheckpointType, enabled: Boolean) {
        notificationPrefs.setTypeEnabled(type.name, enabled)
        _uiState.update { it.copy(enabledPushTypes = notificationPrefs.getEnabledTypes()) }
    }

    /**
     * Enables or disables geofence alerts for a given
     * checkpoint type. Persists to SharedPreferences via NotificationPrefs.
     */
    fun setGeofenceTypeEnabled(type: CheckpointType, enabled: Boolean) {
        notificationPrefs.setGeofenceTypeEnabled(type.name, enabled)
        _uiState.update { it.copy(enabledGeofenceTypes = notificationPrefs.getEnabledGeofenceTypes()) }
    }

    /**
     * Sets the geofence polling interval in minutes (1-5). Persists to prefs;
     * the running GeofenceService picks it up on its next poll cycle.
     */
    fun setGeofencePollMinutes(minutes: Int) {
        val clamped = minutes.coerceIn(1, 5)
        notificationPrefs.setGeofencePollMinutes(clamped)
        _uiState.update { it.copy(geofencePollMinutes = clamped) }
    }

    // ── Helpers ──────────────────────────────────────────────────────

    /** Returns the ARGB colour for a checkpoint type string. */
    fun getCheckpointColor(type: String): Long {
        return when (type) {
            CheckpointType.POLICE.name -> 0xFFE63946
            CheckpointType.RADAR.name -> 0xFFF4A261
            CheckpointType.HAZARD.name -> 0xFFE9C46A
            CheckpointType.NZTA.name -> 0xFF2E9E4F
            else -> 0xFF00D4FF
        }
    }
}