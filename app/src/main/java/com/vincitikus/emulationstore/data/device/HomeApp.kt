package com.vincitikus.emulationstore.data.device

import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import android.provider.Settings
import androidx.core.graphics.drawable.toBitmap

/**
 * The app as Android's home screen, the one the Home button opens.
 *
 * Android lists an app among the home screens as soon as it offers itself as one, and may then ask
 * which to use. So the offer (an alias of the main activity) stays off until the user wants it.
 */
object HomeApp {
    private fun alias(context: Context) = ComponentName(context.packageName, "com.vincitikus.emulationstore.HomeScreenActivity")

    /** Whether the Home button opens this app now. */
    fun isDefault(context: Context): Boolean = runCatching {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        context.packageManager.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName == context.packageName
    }.getOrDefault(false)

    /** Offers the app to Android as a home screen. It stays on the list; which one is used is the user's choice. */
    fun offer(context: Context) = context.packageManager.setComponentEnabledSetting(
        alias(context), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP,
    )

    /** Android's own question whether this app may be the home screen, or its page to pick one where it has no such question. */
    fun askIntent(context: Context): Intent {
        if (Build.VERSION.SDK_INT >= 29) {
            val roles = context.getSystemService(RoleManager::class.java)
            if (roles?.isRoleAvailable(RoleManager.ROLE_HOME) == true) return roles.createRequestRoleIntent(RoleManager.ROLE_HOME)
        }
        return pickIntent()
    }

    /** Android's page to pick the home screen. An app can't hand the place over by itself. */
    fun pickIntent() = Intent(Settings.ACTION_HOME_SETTINGS)
}

/** An app on this device that can be opened. */
class DeviceApp(val name: String, val component: ComponentName, val icon: Bitmap?)

object DeviceApps {
    private const val IconSize = 144

    /** Every app Android would show in an app list except this one, by name. Reads all icons: not for the main thread. */
    fun list(context: Context): List<DeviceApp> {
        val packages = context.packageManager
        return packages.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .filter { it.activityInfo.packageName != context.packageName }
            .distinctBy { it.activityInfo.packageName to it.activityInfo.name }
            .map {
                DeviceApp(
                    it.loadLabel(packages).toString(), ComponentName(it.activityInfo.packageName, it.activityInfo.name),
                    runCatching { it.loadIcon(packages).toBitmap(IconSize, IconSize) }.getOrNull(),
                )
            }
            .sortedBy { it.name.lowercase() }
    }

    fun intent(app: DeviceApp): Intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(app.component)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
}
