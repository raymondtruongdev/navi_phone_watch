package dev.gpsmock.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.AppOpsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import dev.gpsmock.sim.MockLocationProvider

enum class Step { LOCATION, NOTIFICATIONS, DEVELOPER, MOCK_APP, BATTERY, AUTOSTART }

/** [done] is null when Android offers no way to read the setting. */
data class SetupItem(val step: Step, val done: Boolean?, val required: Boolean)

/** What has to be allowed on the phone before simulating works. */
object Setup {
    /** Xiaomi, Redmi and POCO freeze background apps unless told otherwise. */
    val isXiaomi = Build.MANUFACTURER.equals("Xiaomi", ignoreCase = true)

    fun items(context: Context): List<SetupItem> {
        fun granted(permission: String) =
            context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
        val mock = MockLocationProvider.isAllowed(context)
        val developer = Settings.Global.getInt(
            context.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0,
        ) == 1
        val unrestricted = context.getSystemService(PowerManager::class.java)
            .isIgnoringBatteryOptimizations(context.packageName)
        return listOfNotNull(
            SetupItem(Step.LOCATION, granted(Manifest.permission.ACCESS_FINE_LOCATION), required = true),
            if (Build.VERSION.SDK_INT >= 33) {
                SetupItem(Step.NOTIFICATIONS, granted(Manifest.permission.POST_NOTIFICATIONS), required = false)
            } else null,
            // Being the mock app already proves developer options were set up.
            SetupItem(Step.DEVELOPER, developer || mock, required = true),
            SetupItem(Step.MOCK_APP, mock, required = true),
            // On HyperOS, choosing "No restrictions" also puts the app on this exemption list.
            SetupItem(Step.BATTERY, unrestricted, required = false),
            if (isXiaomi) SetupItem(Step.AUTOSTART, autostartAllowed(context), required = false) else null,
        )
    }

    /**
     * Autostart is a Xiaomi-only app op with no public API, so it is read through a hidden method.
     * Returns null if a system version no longer allows that.
     */
    @SuppressLint("DiscouragedPrivateApi")
    private fun autostartAllowed(context: Context): Boolean? = runCatching {
        val int = Int::class.javaPrimitiveType
        val check = AppOpsManager::class.java.getMethod("checkOpNoThrow", int, int, String::class.java)
        val ops = context.getSystemService(AppOpsManager::class.java)
        val mode = check.invoke(ops, MIUI_OP_AUTOSTART, Process.myUid(), context.packageName)
        mode == AppOpsManager.MODE_ALLOWED
    }.getOrNull()

    private const val MIUI_OP_AUTOSTART = 10008

    /** Opens the settings page for [step], falling back to more general pages. */
    @SuppressLint("BatteryLife")
    fun openSettings(context: Context, step: Step) {
        val app = Uri.fromParts("package", context.packageName, null)
        val details = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app)
        val wanted = when (step) {
            Step.LOCATION -> details
            Step.NOTIFICATIONS -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            Step.DEVELOPER -> Intent(Settings.ACTION_DEVICE_INFO_SETTINGS)
            Step.MOCK_APP -> Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
            Step.BATTERY -> if (isXiaomi) {
                Intent().setComponent(
                    ComponentName("com.miui.powerkeeper", "com.miui.powerkeeper.ui.HiddenAppsConfigActivity")
                )
                    .putExtra("package_name", context.packageName)
                    .putExtra("package_label", "Navi Watch")
            } else {
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, app)
            }
            Step.AUTOSTART -> Intent().setComponent(
                ComponentName(
                    "com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity",
                )
            )
        }
        for (intent in listOf(wanted, details, Intent(Settings.ACTION_SETTINGS))) {
            if (runCatching { context.startActivity(intent) }.isSuccess) return
        }
    }
}
