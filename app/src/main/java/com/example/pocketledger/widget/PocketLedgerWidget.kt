package com.example.pocketledger.widget

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.material3.ColorProviders
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.example.pocketledger.LedgerDatabase
import com.example.pocketledger.MainActivity
import com.example.pocketledger.MonthlyStatsCalculator
import com.example.pocketledger.QuickAddDeepLink
import com.example.pocketledger.RateCache
import com.example.pocketledger.YearMonthKey
import com.example.pocketledger.formatMoney
import com.example.pocketledger.ui.theme.PocketLedgerDarkColorScheme
import com.example.pocketledger.ui.theme.PocketLedgerLightColorScheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val PocketLedgerGlanceColors = ColorProviders(
    light = PocketLedgerLightColorScheme,
    dark = PocketLedgerDarkColorScheme
)

class PocketLedgerWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snapshot = withContext(Dispatchers.IO) {
            loadWidgetSnapshot(context)
        }

        provideContent {
            GlanceTheme(colors = PocketLedgerGlanceColors) {
                PocketLedgerWidgetContent(
                    context = context,
                    snapshot = snapshot
                )
            }
        }
    }

    private suspend fun loadWidgetSnapshot(context: Context): WidgetSnapshot {
        val db = LedgerDatabase.getInstance(context)
        val currentMonth = YearMonthKey.current()
        val (startMillis, endMillis) = currentMonth.toMillisRange()

        val currencies = db.currencyDao().getAll()
        val latestRates = RateCache.loadRates(context, currencies)
        val monthlyTxs = db.transactionDao().getByDateRange(startMillis, endMillis)
        val report = MonthlyStatsCalculator.calculate(currentMonth, monthlyTxs, latestRates)

        return WidgetSnapshot(
            monthTitle = "${currentMonth.month}月收支",
            monthlyExpenseCents = report.totalExpenseCents,
            monthlyIncomeCents = report.totalIncomeCents
        )
    }
}

private data class WidgetSnapshot(
    val monthTitle: String,
    val monthlyExpenseCents: Long,
    val monthlyIncomeCents: Long
)

@Composable
private fun PocketLedgerWidgetContent(
    context: Context,
    snapshot: WidgetSnapshot
) {
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(GlanceTheme.colors.surface)
            .cornerRadius(20.dp)
            .padding(12.dp)
    ) {
        Text(
            text = snapshot.monthTitle,
            style = TextStyle(
                color = GlanceTheme.colors.onSurfaceVariant,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            ),
            maxLines = 1
        )

        Spacer(modifier = GlanceModifier.height(6.dp))

        Text(
            text = "支 ${formatMoney(snapshot.monthlyExpenseCents, "¥")}",
            style = TextStyle(
                color = GlanceTheme.colors.error,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            ),
            maxLines = 1
        )

        Spacer(modifier = GlanceModifier.height(3.dp))

        Text(
            text = "收 ${formatMoney(snapshot.monthlyIncomeCents, "¥")}",
            style = TextStyle(
                color = GlanceTheme.colors.secondary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium
            ),
            maxLines = 1
        )

        Spacer(modifier = GlanceModifier.defaultWeight())

        Box(
            modifier = GlanceModifier
                .fillMaxWidth()
                .background(GlanceTheme.colors.primary)
                .cornerRadius(12.dp)
                .clickable(actionStartActivity(buildQuickAddIntent(context)))
                .padding(vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "+ 记一笔",
                style = TextStyle(
                    color = GlanceTheme.colors.onPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                ),
                maxLines = 1
            )
        }
    }
}

private fun buildQuickAddIntent(context: Context): Intent {
    return Intent(context, MainActivity::class.java).apply {
        action = Intent.ACTION_VIEW
        data = Uri.parse(QuickAddDeepLink.buildUriString(templateId = null))
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
    }
}
