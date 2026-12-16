package app.brivel.android

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import app.brivel.app.REST_DONE
import app.brivel.app.RestState
import app.brivel.app.restNextText

// El descanso fuera de la app (R4 P-04 A en Android, partida por R12): al salir con un descanso en marcha, una notificación
// en curso con la cuenta atrás, «+15 s» y «Saltar», y a su hora el aviso de que ha acabado. Al volver se quita todo (con
// la app delante ya vibra y avisa la sesión). Alarma exacta si el sistema la permite; si no, la inexacta, que puede llegar
// algo tarde. El descanso lo guarda el núcleo (Rest.kt): las acciones lo cambian ahí y la sesión lo lee al volver.

private const val DONE_CHANNEL = "rest"
private const val LIVE_CHANNEL = "rest-live"
private const val DONE_ID = 2
private const val LIVE_ID = 3
private const val ADD = "app.brivel.rest.ADD"
private const val SKIP = "app.brivel.rest.SKIP"
private const val DATE = "date"
private const val NEXT = "next"
private const val DONE = "done"

/** El aviso a su hora (sin acción) o una acción de la notificación: cada una, su intención (las extras se sustituyen). */
private fun restIntent(context: Context, action: String? = null, date: String? = null, next: String? = null, done: String? = null) =
    PendingIntent.getBroadcast(context, 1, Intent(context, RestReceiver::class.java).setAction(action).putExtra(DATE, date).putExtra(NEXT, next).putExtra(DONE, done),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

/** Tocar la notificación abre la sesión de ese día. La fecha va en la dirección, no en un extra: así es otra PendingIntent. */
private fun openSession(context: Context, date: String?) = PendingIntent.getActivity(context, 2,
    Intent(context, MainActivity::class.java).apply { date?.let { data = Uri.parse("brivel://entrenar/fuerza/$it") } },
    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

/** Sin permiso de alarma exacta (lo normal desde Android 14 en una instalación nueva), el aviso puede llegar algo tarde. */
fun exactAlarms(context: Context) = Build.VERSION.SDK_INT < 31 || context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

/** «Avisarme justo al acabar»: la pantalla del sistema que da la alarma exacta a Brivel (no USE_EXACT_ALARM: crítica de R10a). */
fun askExactAlarms(context: Context) {
    if (Build.VERSION.SDK_INT >= 31) context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}")))
}

/**
 * Fuera de la app con `rest` en marcha: la cuenta atrás en una notificación y el aviso a su hora. `next`: «Después:
 * Press de banca · serie 2». `done`: el cuerpo del aviso de fin («Siguiente: serie 2 de Press de banca», del núcleo). Con null (o acabado), lo quita todo: la notificación, el aviso de fin y la alarma.
 */
fun scheduleRest(context: Context, rest: RestState?, next: String, now: Long = System.currentTimeMillis(), done: String = restNextText(null, 0)) {
    val alarms = context.getSystemService(AlarmManager::class.java)
    val manager = context.getSystemService(NotificationManager::class.java)
    alarms.cancel(restIntent(context))
    manager.cancel(DONE_ID)
    manager.cancel(LIVE_ID)
    if (rest == null || rest.endsAt <= now || !canNotify(context)) return
    val at = restIntent(context, date = rest.date, next = next, done = done)
    if (exactAlarms(context)) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, rest.endsAt, at)
    else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, rest.endsAt, at)
    manager.createNotificationChannel(NotificationChannel(LIVE_CHANNEL, "Descanso en marcha", NotificationManager.IMPORTANCE_LOW))
    fun action(title: String, action: String) =
        Notification.Action.Builder(null, title, restIntent(context, action, rest.date, next, done)).build()
    // El cronómetro lo cuenta y lo lee el sistema: no hace falta repintarla cada segundo
    manager.notify(LIVE_ID, Notification.Builder(context, LIVE_CHANNEL)
        .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
        .setContentTitle("Descanso")
        .setContentText(next)
        .setWhen(rest.endsAt)
        .setShowWhen(true)
        .setUsesChronometer(true)
        .setChronometerCountDown(true)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setCategory(Notification.CATEGORY_PROGRESS)
        .setContentIntent(openSession(context, rest.date))
        .setTimeoutAfter(rest.endsAt - now)  // si la alarma inexacta llega tarde, la cuenta atrás no sigue por debajo de cero
        .addAction(action("+15 s", ADD))
        .addAction(action("Saltar", SKIP))
        .build())
}

class RestReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val date = intent.getStringExtra(DATE)
        val next = intent.getStringExtra(NEXT).orEmpty()
        val done = intent.getStringExtra(DONE) ?: restNextText(null, 0)
        when (intent.action) {
            // Sin «Deshacer»: fuera de la app no hay aviso donde ponerlo; dentro, «Saltar» y «±15 s» siguen a mano
            ADD -> core(context).let { app -> app.adjustRest(15); scheduleRest(context, date?.let(app::rest), next, done = done) }
            SKIP -> { core(context).skipRest(); scheduleRest(context, null, next) }
            else -> finished(context, date, done)
        }
    }

    private fun finished(context: Context, date: String?, done: String) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.cancel(LIVE_ID)
        if (!canNotify(context)) return
        manager.createNotificationChannel(NotificationChannel(DONE_CHANNEL, "Fin del descanso", NotificationManager.IMPORTANCE_HIGH))
        manager.notify(DONE_ID, Notification.Builder(context, DONE_CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(REST_DONE)
            .setContentText(done)
            .setCategory(Notification.CATEGORY_ALARM)
            .setContentIntent(openSession(context, date))
            .setAutoCancel(true)
            .setTimeoutAfter(10 * 60 * 1000L)
            .build())
    }
}
