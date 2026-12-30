package app.brivel.android

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import app.brivel.app.BrivelApp
import app.brivel.app.FINISH_RECORDING
import app.brivel.app.RECORD_SPORTS
import app.brivel.app.SPORT_LABEL
import kotlinx.coroutines.delay

/**
 * Graba con el GPS mientras la pantalla está apagada o la app en segundo plano: un servicio en primer plano con su aviso
 * fijo. Solo entrega los puntos al núcleo (Recorder.kt), que los filtra y los guarda; la ubicación no sale del móvil.
 * Usa el GPS del sistema (LocationManager), sin los servicios de Google.
 */
class RecordService : Service(), LocationListener {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notifications = getSystemService(NotificationManager::class.java)
        notifications.createNotificationChannel(NotificationChannel(CHANNEL, "Grabación de actividad", NotificationManager.IMPORTANCE_LOW))
        // Al tocarlo, a Entrenar › Grabar con GPS (UX-R10a-021). La ruta va en la dirección: con un extra, la misma
        // PendingIntent que la del descanso (RestAlert.kt) se quedaría con los extras de la primera
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).setData(android.net.Uri.parse("brivel://entrenar/record")),
            PendingIntent.FLAG_IMMUTABLE)
        val notification = Notification.Builder(this, CHANNEL).setContentTitle("Brivel está grabando tu actividad")
            .setContentText("El GPS sigue activo hasta que la termines. Pulsa para volver.").setSmallIcon(R.drawable.ic_sport_running)
            .setOngoing(true).setContentIntent(open).build()
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            else startForeground(ID, notification)
            if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                getSystemService(LocationManager::class.java).requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, this, Looper.getMainLooper())
            } else stopSelf()
        } catch (_: Exception) {
            // Sin permiso o sin GPS: no se graba; la tarjeta de Entrenar lo vuelve a intentar al abrirse
            stopSelf()
        }
        // Si el sistema lo cierra, no puede volver solo: desde Android 12 no se arranca un servicio de ubicación desde segundo
        // plano (R12 y R10a sobre R4 P-06). La grabación sigue en el núcleo y RecordCard reanuda el servicio al abrir la app
        return START_NOT_STICKY
    }

    override fun onLocationChanged(l: Location) = Core.get(this).recordPoint(l.time / 1000, l.latitude, l.longitude,
        if (l.hasAltitude()) l.altitude else null, if (l.hasAccuracy()) l.accuracy.toDouble() else 999.0)

    // Sin cuerpo por defecto antes de Android 11
    override fun onProviderEnabled(provider: String) {}
    override fun onProviderDisabled(provider: String) {}
    @Deprecated("Solo lo llama Android 9 y 10") override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}

    override fun onDestroy() {
        getSystemService(LocationManager::class.java).removeUpdates(this)
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "grabacion"
        private const val ID = 41

        fun allowed(context: Context) = context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

        /** Arranca (o deja como está) el servicio; sin permiso no hace nada. */
        fun start(context: Context) {
            if (allowed(context)) context.startForegroundService(Intent(context, RecordService::class.java))
        }

        fun stop(context: Context) = context.stopService(Intent(context, RecordService::class.java))
    }
}

private fun now() = System.currentTimeMillis() / 1000

/** Entrenar: grabar una carrera, una salida en bici o una caminata con el GPS del móvil. */
@Composable
fun RecordCard(app: BrivelApp, act: Act, version: Int) {
    val context = LocalContext.current
    var tick by remember { mutableLongStateOf(now()) }  // no se guarda: es el reloj
    val view = remember(version, tick) { app.recordingView(tick) }
    var sport by rememberSaveable { mutableStateOf(RECORD_SPORTS.first()) }
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    var opened by rememberSaveable { mutableStateOf<String?>(null) }
    fun begin() = act.run {
        app.startRecording(sport, now())
        RecordService.start(context)
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        if (granted[Manifest.permission.ACCESS_FINE_LOCATION] == true) begin()
        else act.run { throw IllegalArgumentException("Para grabar el recorrido hace falta la ubicación precisa. Actívala en los ajustes del móvil: Aplicaciones → Brivel → Permisos → Ubicación.") }
    }
    // Mientras se graba: el tiempo corre cada segundo y el servicio sigue en marcha aunque la app se hubiera cerrado
    LaunchedEffect(view != null) {
        if (view != null) RecordService.start(context)
        while (view != null) { delay(1000); tick = now() }
    }
    opened?.let { ActivitySheet(app, act, it) { opened = null } }
    Module {
        if (view == null) {
            Secondary("La ubicación solo se usa mientras grabas y el recorrido se queda en este móvil.")
            ChipRow {
                RECORD_SPORTS.forEach { s -> Chip(selected = sport == s, label = { Text(SPORT_LABEL[s] ?: s) }, onClick = { sport = s }) }
            }
            PrimaryButton("Empezar a grabar", Modifier.fillMaxWidth()) {
                if (RecordService.allowed(context)) begin()
                else permission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            }
        } else {
            Text("${SPORT_LABEL[view.sport] ?: view.sport}${if (view.paused) " · en pausa" else ""}", fontWeight = FontWeight.Bold)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                listOf("Tiempo" to view.time, "Distancia" to view.distance, (if (view.sport == "cycling") "Velocidad" else "Ritmo") to view.pace).forEach { (label, value) ->
                    Column {
                        Text(label, fontSize = Type.caption, color = Palette.muted)
                        Text(value, fontFamily = Mono, fontSize = Type.title, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            if (!view.hasSignal) Secondary("Buscando la señal del GPS: sal a cielo abierto. La distancia empieza a contar con el primer punto.")
            else if (!RecordService.allowed(context)) Secondary("Brivel ya no tiene permiso de ubicación: actívalo en los ajustes del móvil para seguir grabando.", Palette.caution)
            // Terminar va en dos pasos (decisión 5 del director, R4 P-06): en marcha solo «Pausar», y en pausa «Terminar y
            // guardar», sin «Deshacer». Un toque sudado ya no termina la carrera (UX-R04-007)
            if (!view.paused) TonalButton(onClick = { act.run { app.pauseRecording(now()) } }, modifier = Modifier.fillMaxWidth()) { Text("Pausar") }
            else Row(horizontalArrangement = Arrangement.spacedBy(Space.inCard)) {
                TonalButton(onClick = { act.run { app.resumeRecording(now()) } }, modifier = Modifier.weight(1f)) { Text("Seguir") }
                PrimaryButton(FINISH_RECORDING, Modifier.weight(1f)) {
                    act.run("Actividad guardada") {
                        opened = app.finishRecording()
                        RecordService.stop(context)
                    }
                }
            }
            ActionButton(onClick = { confirmDiscard = true }) { ActionText("Descartar la grabación") }
        }
    }
    if (confirmDiscard) AlertDialog(onDismissRequest = { confirmDiscard = false }, containerColor = Palette.surface,
        title = { Text("¿Descartar la grabación?") }, text = { Text("Se borra lo grabado hasta ahora.") },
        confirmButton = { TextButton(onClick = {
            confirmDiscard = false
            act.run("Grabación descartada") { app.discardRecording(); RecordService.stop(context) }
        }) { Text("Descartar") } },
        dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("Cancelar") } })
}
