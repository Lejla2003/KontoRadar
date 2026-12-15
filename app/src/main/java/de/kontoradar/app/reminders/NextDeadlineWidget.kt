package de.kontoradar.app.reminders

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.app.PendingIntent
import android.widget.RemoteViews
import de.kontoradar.app.MainActivity
import de.kontoradar.app.R
import de.kontoradar.app.data.ContractStatus
import de.kontoradar.app.data.DeadlineCalculator
import de.kontoradar.app.data.Fmt
import de.kontoradar.app.data.KontoRadarStore
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** Home-Screen-Widget: zeigt die nächste Kündigungsfrist. */
class NextDeadlineWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        val views = buildViews(context)
        appWidgetIds.forEach { manager.updateAppWidget(it, views) }
    }

    companion object {
        fun buildViews(context: Context): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_next_deadline)
            val today = LocalDate.now()
            val snapshot = KontoRadarStore(context).load()
            val next = snapshot.contracts
                .filter { it.status == ContractStatus.ACTIVE }
                .mapNotNull { c -> DeadlineCalculator.compute(c, today)?.takeIf { !it.anytime }?.let { c to it } }
                .minByOrNull { it.second.lastNoticeDate }

            if (next == null) {
                views.setTextViewText(R.id.widget_title, "Keine offene Frist")
                views.setTextViewText(R.id.widget_detail, "Alles im grünen Bereich")
            } else {
                val (contract, deadline) = next
                val days = deadline.lastNoticeDate.let { java.time.temporal.ChronoUnit.DAYS.between(today, it) }
                views.setTextViewText(R.id.widget_title, contract.name)
                views.setTextViewText(
                    R.id.widget_detail,
                    when {
                        days < 0 -> "Frist abgelaufen"
                        days == 0L -> "Heute kündigen"
                        else -> "Noch $days Tage · bis ${deadline.lastNoticeDate.format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))}"
                    }
                )
                views.setTextViewText(R.id.widget_amount, Fmt.eur(contract.amount))
            }

            val open = Intent(context, MainActivity::class.java)
            views.setOnClickPendingIntent(
                R.id.widget_root,
                PendingIntent.getActivity(context, 0, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            )
            return views
        }
    }
}
