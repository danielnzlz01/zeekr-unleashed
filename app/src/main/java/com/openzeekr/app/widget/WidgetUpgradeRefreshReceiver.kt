package com.openzeekr.app.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.openzeekr.app.btautosentry.SentryLockWidget
import com.openzeekr.app.parkgate.ValetLockWidget
import com.openzeekr.app.smartclimate.SmartClimateLockWidget
import com.openzeekr.app.util.Logx
import com.openzeekr.app.voice.JarvisVoiceWidgetReceiver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Re-pushes fresh [android.widget.RemoteViews] to EVERY home/lock-screen widget (both Jetpack Glance
 * [QuickActionWidget] and all classic [android.appwidget.AppWidgetProvider]s) immediately after an
 * APK update (`ACTION_MY_PACKAGE_REPLACED`) or reboot (`ACTION_BOOT_COMPLETED`).
 *
 * Why this is needed: whenever a new APK adds/removes resources, AAPT2 reassigns `R.layout.*` /
 * `R.id.*` / `R.drawable.*` integers. Android launchers keep the old serialized `RemoteViews` until
 * the app explicitly pushes fresh ones, otherwise showing "Can't load widget" / "Couldn't refresh
 * widget" and forcing the user to delete and re-add the widget.
 */
class WidgetUpgradeRefreshReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_MY_PACKAGE_REPLACED && action != Intent.ACTION_BOOT_COMPLETED) {
            return
        }
        val appCtx = context.applicationContext
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                Logx.d(TAG, "$action -> refreshing all widgets with fresh resource IDs")
                refreshAllWidgetsSuspend(appCtx)
                recordRefreshedVersion(appCtx)
            } catch (t: Throwable) {
                Logx.w(TAG, "widget upgrade refresh failed: ${t.message}")
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val TAG = "widget_upgrade"
        private const val PREFS_NAME = "oz_widget_upgrade_v1"
        private const val KEY_LAST_VERSION_CODE = "last_version_code"

        /**
         * Belt-and-suspenders hook called from [com.openzeekr.app.App.onCreate]: if the launcher/OS
         * delayed or dropped `MY_PACKAGE_REPLACED` after an update, the first app launch immediately
         * detects the new `versionCode` and re-pushes fresh RemoteViews to every widget.
         */
        fun refreshIfAppUpdated(context: Context, scope: CoroutineScope) {
            val appCtx = context.applicationContext
            val curVc = currentVersionCode(appCtx)
            if (curVc <= 0L) return
            val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val prevVc = prefs.getLong(KEY_LAST_VERSION_CODE, -1L)
            if (prevVc == curVc) return
            scope.launch(Dispatchers.IO) {
                runCatching {
                    Logx.d(TAG, "versionCode $prevVc -> $curVc: refreshing all widgets")
                    refreshAllWidgetsSuspend(appCtx)
                    prefs.edit().putLong(KEY_LAST_VERSION_CODE, curVc).apply()
                }.onFailure { t ->
                    Logx.w(TAG, "onCreate widget refresh failed: ${t.message}")
                }
            }
        }

        internal suspend fun refreshAllWidgetsSuspend(appCtx: Context) {
            runCatching { SentryLockWidget.refreshAll(appCtx) }
            runCatching { SmartClimateLockWidget.refreshAll(appCtx) }
            runCatching { ValetLockWidget.refreshAll(appCtx) }
            runCatching { GroupedLockWidgets.refreshAll(appCtx) }
            runCatching { JarvisVoiceWidgetReceiver.refreshAll(appCtx) }
            runCatching { QuickActionWidget.refreshAll(appCtx) }
        }

        private fun recordRefreshedVersion(appCtx: Context) {
            val curVc = currentVersionCode(appCtx)
            if (curVc > 0L) {
                appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putLong(KEY_LAST_VERSION_CODE, curVc)
                    .apply()
            }
        }

        @Suppress("DEPRECATION")
        private fun currentVersionCode(appCtx: Context): Long = runCatching {
            val pi = appCtx.packageManager.getPackageInfo(appCtx.packageName, 0)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) pi.longVersionCode else pi.versionCode.toLong()
        }.getOrDefault(0L)
    }
}
