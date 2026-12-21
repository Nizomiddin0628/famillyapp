package uz.famillyapp.child

import android.Manifest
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

/** The permissions the app needs, how to check them and where to turn them on. */
object Permissions {

    @Suppress("DEPRECATION")
    fun hasUsageAccess(context: Context): Boolean {
        val ops = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = if (Build.VERSION.SDK_INT >= 29) {
            ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        } else {
            ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        }
        // Some phones (Xiaomi) answer "default"; then the permission itself decides.
        return if (mode == AppOpsManager.MODE_DEFAULT) {
            context.checkSelfPermission(Manifest.permission.PACKAGE_USAGE_STATS) == PackageManager.PERMISSION_GRANTED
        } else {
            mode == AppOpsManager.MODE_ALLOWED
        }
    }

    fun hasOverlay(context: Context): Boolean = Settings.canDrawOverlays(context)

    /** Enough for the blocking to work. */
    fun ready(context: Context): Boolean = hasUsageAccess(context) && hasOverlay(context)

    /** Everything the setup screen marks as required. */
    fun complete(context: Context): Boolean = ready(context) && hasNotifications(context) && Places.allowed(context)

    /**
     * Installed from a file instead of an app store. On Android 13 and newer such an app must first be
     * allowed "restricted settings" on its App info page before the special permissions can be turned on.
     */
    fun installedFromFile(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 33) return false
        return try {
            val installer = context.packageManager.getInstallSourceInfo(context.packageName).installingPackageName
            installer == null || installer !in STORES
        } catch (e: Exception) {
            false
        }
    }

    private val STORES = setOf("com.android.vending", "com.huawei.appmarket", "com.xiaomi.mipicks", "com.sec.android.app.samsungapps")

    fun notificationScreen(context: Context): Intent =
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)

    fun hasNotifications(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun ignoresBatteryLimits(context: Context): Boolean {
        val power = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        return power.isIgnoringBatteryOptimizations(context.packageName)
    }

    fun usageAccessScreen(): Intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)

    fun overlayScreen(context: Context): Intent =
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))

    /**
     * The phone's list of apps and their battery limits, where Birga is set to "not optimised". Not
     * the one-tap question (ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS): its permission is one
     * Google Play reviews app by app and often refuses (0.13).
     */
    @Suppress("UNUSED_PARAMETER")
    fun batteryScreen(context: Context): Intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)

    fun appDetailsScreen(context: Context): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))

    /** Phone makers that stop background apps unless "autostart" is allowed in their own settings. */
    private val autostartScreens = listOf(
        ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
        ComponentName("com.transsion.phonemaster", "com.cyin.himgr.autostart.AutoStartActivity"),
        ComponentName("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
        ComponentName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"),
        ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
    )

    /** The maker's autostart screen if this phone has one, otherwise the app's own settings page. */
    fun autostartScreen(context: Context): Intent {
        for (component in autostartScreens) {
            val intent = Intent().setComponent(component)
            if (intent.resolveActivity(context.packageManager) != null) return intent
        }
        return appDetailsScreen(context)
    }

    fun isXiaomi(): Boolean = Build.MANUFACTURER.equals("Xiaomi", ignoreCase = true) ||
        Build.BRAND.equals("Redmi", ignoreCase = true) || Build.BRAND.equals("POCO", ignoreCase = true)

    /** Xiaomi keeps "pop-up windows while running in the background" in its own permission editor. */
    fun xiaomiOtherPermissions(context: Context): Intent =
        Intent("miui.intent.action.APP_PERM_EDITOR")
            .setClassName("com.miui.securitycenter", "com.miui.permcenter.permissions.PermissionsEditorActivity")
            .putExtra("extra_pkgname", context.packageName)
}
