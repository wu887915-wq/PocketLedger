package com.example.pocketledger.auto

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.example.pocketledger.BASE_CURRENCY_CODE
import com.example.pocketledger.CategoryEntity
import com.example.pocketledger.DefaultLedgerSeed
import com.example.pocketledger.LedgerDatabase
import com.example.pocketledger.RateCache
import com.example.pocketledger.RateStatus
import com.example.pocketledger.Transaction
import com.example.pocketledger.widget.WidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class PaymentNotificationListenerService : NotificationListenerService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val statusBarNotification = sbn ?: return
        if (statusBarNotification.isOngoing) return

        val appContext = applicationContext
        val settings = AutoBookkeepingPrefs.load(appContext)
        if (!settings.enabled) return

        val notification = statusBarNotification.notification ?: return
        val extras = notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
        val normalText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val text = if (!bigText.isNullOrBlank()) bigText else normalText

        val parsed = NotificationPaymentParser.parse(
            packageName = statusBarNotification.packageName,
            title = title,
            text = text,
            channelId = notification.channelId,
            wechatEnabled = settings.wechatEnabled,
            alipayEnabled = settings.alipayEnabled
        ) ?: return

        if (AutoBookkeepingPrefs.isDuplicateAndRecord(appContext, parsed.fingerprint)) {
            return
        }

        serviceScope.launch {
            runCatching {
                val db = LedgerDatabase.getInstance(appContext)
                val categoryDao = db.categoryDao()
                val currencyDao = db.currencyDao()
                val transactionDao = db.transactionDao()

                // 自动确保「🤖 自动记账」分类存在（无需修改表结构）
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
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
    }
}
