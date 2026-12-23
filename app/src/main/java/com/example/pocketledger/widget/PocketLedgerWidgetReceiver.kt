package com.example.pocketledger.widget

import android.content.Context
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class PocketLedgerWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = PocketLedgerWidget()
}

object WidgetUpdater {
    suspend fun refreshAll(context: Context) {
        withContext(Dispatchers.IO) {
            runCatching {
                PocketLedgerWidget().updateAll(context.applicationContext)
            }
        }
    }
}
