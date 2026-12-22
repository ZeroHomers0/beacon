package io.github.beacon.app

import android.app.Application
import android.content.ComponentName
import android.content.pm.PackageManager
import android.content.res.Configuration as DeviceConfiguration
import androidx.work.Configuration
import io.github.beacon.app.core.currentProcessName

/** No UI or reception initialization here; WorkManager is created on demand in :runtime only. */
class BeaconApplication : Application(), Configuration.Provider {
    private var lastNightMode = DeviceConfiguration.UI_MODE_NIGHT_UNDEFINED

    override fun onCreate() {
        super.onCreate()
        syncLauncherIcon(resources.configuration)
    }

    override fun onConfigurationChanged(newConfig: DeviceConfiguration) {
        super.onConfigurationChanged(newConfig)
        syncLauncherIcon(newConfig)
    }

    private fun syncLauncherIcon(config: DeviceConfiguration) {
        val night = config.uiMode and DeviceConfiguration.UI_MODE_NIGHT_MASK
        if (night == lastNightMode) return
        // MainActivity is enabled in the manifest. Both states keep its identity and
        // availability intact while notifying launchers to reload the adaptive icon.
        val desired = when (night) {
            DeviceConfiguration.UI_MODE_NIGHT_YES -> PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            DeviceConfiguration.UI_MODE_NIGHT_NO -> PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
            else -> return
        }
        val launcher = ComponentName(this, MainActivity::class.java)
        try {
            val current = packageManager.getComponentEnabledSetting(launcher)
            if (current != desired && (current == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT ||
                    current == PackageManager.COMPONENT_ENABLED_STATE_ENABLED)) {
                packageManager.setComponentEnabledSetting(launcher, desired, PackageManager.DONT_KILL_APP)
            }
            lastNightMode = night
        } catch (_: SecurityException) {
            // A device policy may restrict component changes. Keep the resource fallback.
        }
    }

    override val workManagerConfiguration: Configuration
        get() {
            check(currentProcessName() == packageName + ":runtime") {
                "WorkManager must only be initialized in the communication process"
            }
            return Configuration.Builder().setDefaultProcessName(packageName + ":runtime").build()
        }
}
