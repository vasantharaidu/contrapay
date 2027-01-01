package com.example.data

import android.app.Activity
import android.content.Context
import android.os.Build
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import com.google.android.play.core.appupdate.AppUpdateInfo
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.InstallException
import com.google.android.play.core.install.InstallStateUpdatedListener
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.InstallErrorCode
import com.google.android.play.core.install.model.InstallStatus
import com.google.android.play.core.install.model.UpdateAvailability
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed class PlayInAppUpdateState {
    data object Idle : PlayInAppUpdateState()
    data object Checking : PlayInAppUpdateState()
    data class ReadyToUpdate(
        val availableVersionCode: Int,
        val immediateAllowed: Boolean,
        val flexibleAllowed: Boolean
    ) : PlayInAppUpdateState()

    data class Downloading(
        val bytesDownloaded: Long,
        val totalBytesToDownload: Long
    ) : PlayInAppUpdateState() {
        val progressFraction: Float
            get() = if (totalBytesToDownload > 0L) {
                (bytesDownloaded.toFloat() / totalBytesToDownload.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }
    }

    data object DownloadedReadyToInstall : PlayInAppUpdateState()
    data object Installing : PlayInAppUpdateState()
    data object UpToDateOnPlay : PlayInAppUpdateState()
    data class NotManagedByPlay(val reason: String) : PlayInAppUpdateState()
    data class Failed(val message: String) : PlayInAppUpdateState()
}

/**
 * Play-policy-compliant In-App Update controller backed by the official Google Play In-App Updates API.
 * Supports both Automatic (Immediate) and Manual (Flexible) inside-app updates with zero separate file
 * downloads and zero restricted install permissions.
 */
class PlayInAppUpdateController(private val appContext: Context) {

    private val playManager = AppUpdateManagerFactory.create(appContext)
    private var cachedUpdateInfo: AppUpdateInfo? = null
    private var isListenerRegistered = false

    private val _state = MutableStateFlow<PlayInAppUpdateState>(PlayInAppUpdateState.Idle)
    val state: StateFlow<PlayInAppUpdateState> = _state.asStateFlow()

    private val installStateListener = InstallStateUpdatedListener { installState ->
        when (installState.installStatus()) {
            InstallStatus.PENDING -> {
                _state.value = PlayInAppUpdateState.Downloading(0L, 0L)
            }
            InstallStatus.DOWNLOADING -> {
                _state.value = PlayInAppUpdateState.Downloading(
                    bytesDownloaded = installState.bytesDownloaded(),
                    totalBytesToDownload = installState.totalBytesToDownload()
                )
            }
            InstallStatus.DOWNLOADED -> {
                _state.value = PlayInAppUpdateState.DownloadedReadyToInstall
            }
            InstallStatus.INSTALLING -> {
                _state.value = PlayInAppUpdateState.Installing
            }
            InstallStatus.INSTALLED -> {
                _state.value = PlayInAppUpdateState.UpToDateOnPlay
            }
            InstallStatus.FAILED -> {
                _state.value = PlayInAppUpdateState.Failed(
                    "In-app update installation failed (code ${installState.installErrorCode()}). Please try again."
                )
            }
            InstallStatus.CANCELED -> {
                val info = cachedUpdateInfo
                if (info != null && info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE) {
                    _state.value = PlayInAppUpdateState.ReadyToUpdate(
                        availableVersionCode = info.availableVersionCode(),
                        immediateAllowed = info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE),
                        flexibleAllowed = info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE)
                    )
                } else {
                    _state.value = PlayInAppUpdateState.Idle
                }
            }
            else -> Unit
        }
    }

    fun register() {
        if (!isListenerRegistered) {
            runCatching {
                playManager.registerListener(installStateListener)
                isListenerRegistered = true
            }
        }
    }

    fun unregister() {
        if (isListenerRegistered) {
            runCatching {
                playManager.unregisterListener(installStateListener)
            }
            isListenerRegistered = false
        }
    }

    fun isInstalledFromPlayStore(): Boolean {
        val installer = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                appContext.packageManager.getInstallSourceInfo(appContext.packageName).installingPackageName
            } else {
                @Suppress("DEPRECATION")
                appContext.packageManager.getInstallerPackageName(appContext.packageName)
            }
        }.getOrNull()
        return installer == "com.android.vending"
    }

    /**
     * Checks Google Play for an in-app update.
     * When [autoStartMode] is non-null and Play reports an update, automatically launches the
     * native inside-app update flow (Immediate or Flexible background download with fallback)
     * without requiring a separate file download.
     */
    fun checkPlayUpdate(
        autoStartMode: InAppUpdateMode? = null,
        launcher: ActivityResultLauncher<IntentSenderRequest>? = null,
        onAutoStarted: ((Boolean) -> Unit)? = null,
        onComplete: ((PlayInAppUpdateState) -> Unit)? = null
    ) {
        _state.value = PlayInAppUpdateState.Checking
        runCatching {
            playManager.appUpdateInfo
                .addOnSuccessListener { info ->
                cachedUpdateInfo = info
                when {
                    info.installStatus() == InstallStatus.DOWNLOADED -> {
                        val next = PlayInAppUpdateState.DownloadedReadyToInstall
                        _state.value = next
                        onComplete?.invoke(next)
                    }
                    info.updateAvailability() == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS -> {
                        val started = if (launcher != null) {
                            launchFlow(info, AppUpdateType.IMMEDIATE, launcher)
                        } else false
                        val next = PlayInAppUpdateState.Installing
                        _state.value = next
                        if (started) onAutoStarted?.invoke(true)
                        onComplete?.invoke(next)
                    }
                    info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE -> {
                        val immediateAllowed = info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE)
                        val flexibleAllowed = info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE)
                        val next = PlayInAppUpdateState.ReadyToUpdate(
                            availableVersionCode = info.availableVersionCode(),
                            immediateAllowed = immediateAllowed,
                            flexibleAllowed = flexibleAllowed
                        )
                        _state.value = next
                        var started = false
                        if (autoStartMode != null && launcher != null) {
                            val desiredType = when (autoStartMode) {
                                InAppUpdateMode.AUTOMATIC_IMMEDIATE ->
                                    if (immediateAllowed) AppUpdateType.IMMEDIATE
                                    else if (flexibleAllowed) AppUpdateType.FLEXIBLE
                                    else null
                                InAppUpdateMode.MANUAL_FLEXIBLE ->
                                    if (flexibleAllowed) AppUpdateType.FLEXIBLE
                                    else if (immediateAllowed) AppUpdateType.IMMEDIATE
                                    else null
                            }
                            if (desiredType != null) {
                                started = launchFlow(info, desiredType, launcher)
                            }
                        }
                        if (autoStartMode != null) {
                            onAutoStarted?.invoke(started)
                        }
                        onComplete?.invoke(next)
                    }
                    else -> {
                        val next = if (isInstalledFromPlayStore()) {
                            PlayInAppUpdateState.UpToDateOnPlay
                        } else {
                            PlayInAppUpdateState.NotManagedByPlay(
                                "This build was installed outside Google Play. Automatic inside-app updating activates automatically when installed from the Play Store."
                            )
                        }
                        _state.value = next
                        onComplete?.invoke(next)
                    }
                }
            }
            .addOnFailureListener { error ->
                val installCode = (error as? InstallException)?.errorCode
                val next = if (
                    installCode == InstallErrorCode.ERROR_APP_NOT_OWNED ||
                    installCode == InstallErrorCode.ERROR_PLAY_STORE_NOT_FOUND ||
                    installCode == InstallErrorCode.ERROR_INSTALL_NOT_ALLOWED ||
                    !isInstalledFromPlayStore()
                ) {
                    PlayInAppUpdateState.NotManagedByPlay(
                        "Direct inside-app updates are managed by Google Play once installed from the Play Store."
                    )
                } else {
                    PlayInAppUpdateState.Failed(
                        error.localizedMessage ?: "Could not check Google Play for updates."
                    )
                }
                _state.value = next
                onComplete?.invoke(next)
            }
        }.onFailure {
            val next = PlayInAppUpdateState.NotManagedByPlay(
                "Direct inside-app updates are managed by Google Play once installed from the Play Store."
            )
            _state.value = next
            onComplete?.invoke(next)
        }
    }

    /**
     * Called on Activity ON_RESUME to ensure stalled Immediate updates resume cleanly and
     * completed Flexible downloads prompt the user to finish installing.
     */
    fun resumePendingUpdateIfNeeded(launcher: ActivityResultLauncher<IntentSenderRequest>) {
        runCatching {
            playManager.appUpdateInfo.addOnSuccessListener { info ->
                cachedUpdateInfo = info
                if (info.installStatus() == InstallStatus.DOWNLOADED) {
                    _state.value = PlayInAppUpdateState.DownloadedReadyToInstall
                } else if (info.updateAvailability() == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS) {
                    launchFlow(info, AppUpdateType.IMMEDIATE, launcher)
                }
            }
        }
    }

    /**
     * Starts an in-app update using the user's preferred mode (Automatic Immediate or Manual Flexible).
     * Returns true if the native Play update flow was launched.
     */
    fun startInAppUpdate(
        launcher: ActivityResultLauncher<IntentSenderRequest>,
        preferredMode: InAppUpdateMode
    ): Boolean {
        val info = cachedUpdateInfo ?: return false
        if (info.installStatus() == InstallStatus.DOWNLOADED) {
            completeFlexibleUpdate()
            return true
        }
        if (info.updateAvailability() != UpdateAvailability.UPDATE_AVAILABLE &&
            info.updateAvailability() != UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS
        ) {
            return false
        }

        val desiredType = when (preferredMode) {
            InAppUpdateMode.AUTOMATIC_IMMEDIATE -> {
                if (info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE)) AppUpdateType.IMMEDIATE
                else if (info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE)) AppUpdateType.FLEXIBLE
                else return false
            }
            InAppUpdateMode.MANUAL_FLEXIBLE -> {
                if (info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE)) AppUpdateType.FLEXIBLE
                else if (info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE)) AppUpdateType.IMMEDIATE
                else return false
            }
        }
        return launchFlow(info, desiredType, launcher)
    }

    private fun launchFlow(
        info: AppUpdateInfo,
        @AppUpdateType updateType: Int,
        launcher: ActivityResultLauncher<IntentSenderRequest>
    ): Boolean {
        return runCatching {
            val options = AppUpdateOptions.newBuilder(updateType).build()
            playManager.startUpdateFlowForResult(info, launcher, options)
        }.getOrDefault(false)
    }

    fun completeFlexibleUpdate() {
        _state.value = PlayInAppUpdateState.Installing
        runCatching {
            playManager.completeUpdate()
        }.onFailure { err ->
            _state.value = PlayInAppUpdateState.Failed(
                err.localizedMessage ?: "Unable to complete update installation. Please try again."
            )
        }
    }

    fun onUpdateFlowResult(resultCode: Int) {
        if (resultCode != Activity.RESULT_OK) {
            val info = cachedUpdateInfo
            if (info != null && info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE) {
                _state.value = PlayInAppUpdateState.ReadyToUpdate(
                    availableVersionCode = info.availableVersionCode(),
                    immediateAllowed = info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE),
                    flexibleAllowed = info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE)
                )
            }
        }
    }
}
