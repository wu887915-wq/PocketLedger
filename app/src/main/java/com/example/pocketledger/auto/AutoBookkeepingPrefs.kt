package com.example.pocketledger.auto

import android.content.ComponentName
import android.content.Context
import android.provider.Settings

data class AutoBookkeepingSettings(
    val enabled: Boolean,
    val wechatEnabled: Boolean,
    val alipayEnabled: Boolean
)

object AutoBookkeepingPrefs {
    private const val PREF_NAME = "pocket_ledger_auto_bookkeeping"
    private const val KEY_ENABLED = "auto_enabled"
    private const val KEY_WECHAT = "auto_wechat"
    private const val KEY_ALIPAY = "auto_alipay"
    private const val KEY_LAST_FINGERPRINT = "last_fingerprint"
    private const val KEY_LAST_TIME = "last_time"
    private const val DEDUP_WINDOW_MS = 60_000L

    fun load(context: Context): AutoBookkeepingSettings {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        return AutoBookkeepingSettings(
            enabled = prefs.getBoolean(KEY_ENABLED, false),
            wechatEnabled = prefs.getBoolean(KEY_WECHAT, true),
            alipayEnabled = prefs.getBoolean(KEY_ALIPAY, true)
        )
    }

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ENABLED, enabled)
            .apply()
    }

    fun setWechatEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_WECHAT, enabled)
            .apply()
    }

    fun setAlipayEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ALIPAY, enabled)
            .apply()
    }

    @Synchronized
    fun isDuplicateAndRecord(
        context: Context,
        fingerprint: String,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val lastFp = prefs.getString(KEY_LAST_FINGERPRINT, null)
        val lastTime = prefs.getLong(KEY_LAST_TIME, 0L)
        if (lastFp == fingerprint && (nowMillis - lastTime) in 0L..DEDUP_WINDOW_MS) {
            return true
        }
        prefs.edit()
            .putString(KEY_LAST_FINGERPRINT, fingerprint)
            .putLong(KEY_LAST_TIME, nowMillis)
            .apply()
        return false
    }

    fun isNotificationAccessGranted(context: Context): Boolean {
        val enabledListeners = Settings.Secure.getString(
            context.contentResolver,
            "enabled_notification_listeners"
        ) ?: return false
        val targetComponent = ComponentName(context, PaymentNotificationListenerService::class.java)
        val flatName = targetComponent.flattenToString()
        val shortName = targetComponent.flattenToShortString()
        return enabledListeners.split(':').any { entry ->
            entry.equals(flatName, ignoreCase = true) || entry.equals(shortName, ignoreCase = true)
        }
    }
}
