package de.kontoradar.app.reminders

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import de.kontoradar.app.MainActivity
import de.kontoradar.app.data.ContractStatus
import de.kontoradar.app.data.DeadlineCalculator
import de.kontoradar.app.data.Fmt
import de.kontoradar.app.data.KontoRadarStore
import de.kontoradar.app.data.RadarAnalysis
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.concurrent.TimeUnit

/**
 * Prüft einmal täglich alle Fristen und meldet sich:
 * zum gewählten Vorlauf, 3 Tage vorher und am Vortag/letzten Tag.
 * Außerdem, wenn eine verschickte Kündigung nach 14 Tagen noch nicht bestätigt ist.
 */
class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val snapshot = KontoRadarStore(applicationContext).load()
        if (!snapshot.settings.remindersEnabled) return Result.success()

        val today = LocalDate.now()
        val prefs = applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val done = prefs.getStringSet(KEY_DONE, emptySet()).orEmpty().toMutableSet()
        val lead = snapshot.settings.reminderLeadDays

        for (c in snapshot.contracts) {
            when (c.status) {
                ContractStatus.ACTIVE -> {
                    val d = DeadlineCalculator.compute(c, today) ?: continue
                    if (d.anytime || d.daysLeft < 0 || d.daysLeft > lead) continue
                    val bucket = when {
                        d.daysLeft <= 1 -> 1
                        d.daysLeft <= 3 -> 3
                        else -> lead
                    }
                    val key = "${c.id}|${d.lastNoticeDate}|$bucket"
                    if (key in done) continue
                    val whenText = when (d.daysLeft) {
                        0L -> "Heute ist der letzte sichere Tag zum Kündigen"
                        1L -> "Morgen ist der letzte sichere Tag zum Kündigen"
                        else -> "Noch ${d.daysLeft} Tage bis zur Kündigungsfrist"
                    }
                    val text = "$whenText (${Fmt.date(d.lastNoticeDate)}). Sonst verlängert sich der Vertrag um " +
                        "${RadarAnalysis.monthsText(d.renewalMonths)} für ${Fmt.eur(c.monthlyAmount * d.renewalMonths)}."
                    if (Notifier.show(applicationContext, key.hashCode(), "Kündigen: ${c.name}", text)) done += key
                }
                ContractStatus.SENT -> {
                    val sent = c.sentDate ?: continue
                    if (ChronoUnit.DAYS.between(sent, today) < RadarAnalysis.CONFIRMATION_WAIT_DAYS) continue
                    val key = "${c.id}|confirm|$sent"
                    if (key in done) continue
                    val text = "Seit ${Fmt.date(sent)} keine Kündigungsbestätigung eingetragen. Hak beim Anbieter nach."
                    if (Notifier.show(applicationContext, key.hashCode(), "Bestätigung fehlt: ${c.name}", text)) done += key
                }
                else -> Unit
            }
        }
        // Alte Einträge nicht endlos sammeln
        val trimmed = if (done.size > 500) done.toList().takeLast(300).toSet() else done
        prefs.edit().putStringSet(KEY_DONE, trimmed).apply()
        return Result.success()
    }

    companion object {
        private const val PREFS = "reminders"
        private const val KEY_DONE = "notified"
        private const val WORK_NAME = "kontoradar-fristen"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<ReminderWorker>(1, TimeUnit.DAYS).build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}

object Notifier {
    private const val CHANNEL_ID = "fristen"

    fun canNotify(context: Context): Boolean {
        val granted = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        return granted && NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    @SuppressLint("MissingPermission")
    fun show(context: Context, id: Int, title: String, text: String): Boolean {
        if (!canNotify(context)) return false
        ensureChannel(context)
        val open = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        return try {
            NotificationManagerCompat.from(context).notify(id, notification)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val manager = context.getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Kündigungsfristen", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Erinnert dich rechtzeitig, bevor sich ein Vertrag verlängert."
                }
            )
        }
    }
}
