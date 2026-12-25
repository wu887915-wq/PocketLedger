package com.example.pocketledger.auto

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.example.pocketledger.BASE_CURRENCY_CODE
import com.example.pocketledger.CategoryEntity
import com.example.pocketledger.DefaultLedgerSeed
import com.example.pocketledger.LedgerDatabase
import com.example.pocketledger.RateCache
import com.example.pocketledger.RateStatus
import com.example.pocketledger.Transaction
import com.example.pocketledger.formatMoney
import com.example.pocketledger.widget.WidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class PaymentNotificationListenerService : NotificationListenerService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    companion object {
        @Volatile
        var isConnected: Boolean = false
            private set

        fun componentName(context: Context): ComponentName =
            ComponentName(context.applicationContext, PaymentNotificationListenerService::class.java)

        fun requestRebindService(context: Context) {
            runCatching {
                requestRebind(componentName(context))
            }
        }

        /**
         * 强制唤醒已断开的通知监听服务：先短暂禁用再启用组件，并请求系统立即重新绑定。
         */
        fun forceToggleRebind(context: Context) {
            val appContext = context.applicationContext
            val cn = componentName(appContext)
            runCatching {
                val pm = appContext.packageManager
                pm.setComponentEnabledSetting(
                    cn,
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP
                )
                pm.setComponentEnabledSetting(
                    cn,
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    PackageManager.DONT_KILL_APP
                )
                requestRebind(cn)
            }
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        isConnected = true
        AutoBookkeepingPrefs.appendDiagnosticLog(applicationContext, "监听服务已连接")
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        isConnected = false
        AutoBookkeepingPrefs.appendDiagnosticLog(applicationContext, "监听服务断开，已请求系统重连")
        requestRebindService(applicationContext)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val statusBarNotification = sbn ?: return
        if (statusBarNotification.isOngoing) return

        val appContext = applicationContext
        val pkg = statusBarNotification.packageName
        val notification = statusBarNotification.notification ?: return
        val channelId = notification.channelId

        val isWatchedSource = pkg == NotificationPaymentParser.PACKAGE_WECHAT ||
                pkg == NotificationPaymentParser.PACKAGE_ALIPAY ||
                (pkg == NotificationPaymentParser.PACKAGE_SELF_SIMULATOR &&
                        channelId == NotificationPaymentParser.TEST_NOTIFICATION_CHANNEL_ID)
        if (!isWatchedSource) return

        val settings = AutoBookkeepingPrefs.load(appContext)
        if (!settings.enabled) {
            AutoBookkeepingPrefs.appendDiagnosticLog(appContext, "收到通知但自动记账总开关未开启")
            return
        }

        val extras = notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extractNotificationBody(extras)

        val outcome = NotificationPaymentParser.parseWithReason(
            packageName = pkg,
            title = title,
            text = text,
            channelId = channelId,
            wechatEnabled = settings.wechatEnabled,
            alipayEnabled = settings.alipayEnabled
        )

        val parsed = when (outcome) {
            is ParseOutcome.Matched -> outcome.payment
            is ParseOutcome.Ignored -> {
                val preview = "$title / $text".replace("\n", " ").take(42)
                AutoBookkeepingPrefs.appendDiagnosticLog(
                    appContext,
                    "跳过($pkg): ${outcome.reason} · $preview"
                )
                return
            }
        }

        // 真实通知做 60 秒防重，模拟测试按钮跳过防重便于连续验证
        if (!parsed.isSimulator && AutoBookkeepingPrefs.isDuplicateAndRecord(appContext, parsed.fingerprint)) {
            AutoBookkeepingPrefs.appendDiagnosticLog(
                appContext,
                "60秒防重跳过: ${parsed.note}"
            )
            return
        }

        serviceScope.launch {
            runCatching {
                val db = LedgerDatabase.getInstance(appContext)
                val categoryDao = db.categoryDao()
                val currencyDao = db.currencyDao()
                val transactionDao = db.transactionDao()

                val existingCategory = categoryDao.findByTypeAndName(
                    type = parsed.type,
                    name = DefaultLedgerSeed.AUTO_BOOKKEEPING_CATEGORY
                )
                if (existingCategory == null) {
                    categoryDao.upsert(
                        CategoryEntity(
                            name = DefaultLedgerSeed.AUTO_BOOKKEEPING_CATEGORY,
                            type = parsed.type,
                            sortOrder = 999,
                            icon = DefaultLedgerSeed.AUTO_BOOKKEEPING_EMOJI
                        )
                    )
                }

                val currencies = currencyDao.getAll()
                val latestRates = RateCache.loadRates(appContext, currencies)
                val rate = if (parsed.currencyCode == BASE_CURRENCY_CODE) {
                    1.0
                } else {
                    latestRates[parsed.currencyCode]
                        ?: currencies.find { it.code == parsed.currencyCode }?.defaultRateToBase
                        ?: DefaultLedgerSeed.currencies.find { it.code == parsed.currencyCode }?.defaultRateToBase
                        ?: 1.0
                }

                val now = System.currentTimeMillis()
                transactionDao.upsert(
                    Transaction(
                        id = 0L,
                        type = parsed.type,
                        amountInCents = parsed.amountInCents,
                        currency = parsed.currencyCode,
                        exchangeRateToBase = rate,
                        rateStatus = RateStatus.LOCKED,
                        category = DefaultLedgerSeed.AUTO_BOOKKEEPING_CATEGORY,
                        note = parsed.note,
                        timestamp = now
                    )
                )
                currencyDao.recordUsage(parsed.currencyCode, now)
                WidgetUpdater.refreshAll(appContext)

                val symbol = DefaultLedgerSeed.symbolFor(parsed.currencyCode, currencies.associateBy { it.code })
                AutoBookkeepingPrefs.appendDiagnosticLog(
                    appContext,
                    "已入账 ${formatMoney(parsed.amountInCents, symbol)} (${parsed.note})"
                )
            }.onFailure { err ->
                AutoBookkeepingPrefs.appendDiagnosticLog(
                    appContext,
                    "入库失败: ${err.localizedMessage ?: err.javaClass.simpleName}"
                )
            }
        }
    }

    private fun extractNotificationBody(extras: Bundle): String {
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
        if (!bigText.isNullOrBlank()) return bigText

        val normalText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
        if (!normalText.isNullOrBlank()) return normalText

        val textLines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
        if (!textLines.isNullOrEmpty()) {
            val lastLine = textLines.lastOrNull()?.toString()
            if (!lastLine.isNullOrBlank()) return lastLine
        }

        val messages = extras.getParcelableArray(Notification.EXTRA_MESSAGES, Bundle::class.java)
        if (!messages.isNullOrEmpty()) {
            val lastMsg = messages.lastOrNull()?.getCharSequence("text")?.toString()
            if (!lastMsg.isNullOrBlank()) return lastMsg
        }

        return extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString().orEmpty()
    }

    override fun onDestroy() {
        super.onDestroy()
        isConnected = false
        serviceScope.cancel()
    }
}
