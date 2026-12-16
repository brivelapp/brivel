package app.brivel.android

import android.Manifest
import android.app.NotificationManager
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.onRoot
import app.brivel.app.BrivelApp
import app.brivel.app.GoalKind
import app.brivel.app.UserProfile
import com.github.takahirom.roborazzi.captureRoboImage
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpStatusCode
import kotlinx.datetime.LocalDate
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.test.assertEquals

// T7.2 (R8 §P8 y §P10): los vacíos que se pulsan, con su captura, y los textos de las notificaciones fijas. Las capturas, en
// build/verificacion/t72/. El paso de «Apunta tu peso» a «Tus medidas» y a la conexión, en NavegacionTest.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h800dp-xxhdpi")
class T72Test {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun losVaciosDeHoyDicenQueHacerYSeVenPulsables() {
        val app = BrivelApp(Memoria(), Memoria(), { LocalDate(2026, 11, 16) }, MockEngine { respondError(HttpStatusCode.ServiceUnavailable) }).apply {
            saveProfile(UserProfile(birthYear = 1990, level = "intermediate", strength = "gym", cardio = listOf("running"),
                days = mapOf("MON" to 60, "WED" to 45, "SAT" to 90)))
            setGoal(GoalKind.FITNESS)
            addWidget("weight", false); addWidget("sleep", false); addWidget("form", false); addWidget("nextRace", false)
        }
        rule.setContent { BrivelTheme { Root(app) } }
        rule.waitForIdle()
        val textos = app.todayWidgets().mapNotNull { it.empty }
        assertEquals(listOf("Apunta tu peso", "Conecta Health Connect o tu reloj", "Conecta intervals.icu", "Sin carrera a la vista · Añadir una en Objetivo"), textos)
        rule.onNodeWithText("Apunta tu peso").performScrollTo().assertHasClickAction()  // el texto es el botón
        rule.onNodeWithText("Conecta Health Connect o tu reloj").assertHasClickAction()
        rule.onNodeWithText("Sin carrera a la vista · Añadir una en Objetivo").performScrollTo()  // para verlos juntos en la captura
        rule.onRoot().captureRoboImage(File(File("build/verificacion/t72").apply { mkdirs() }, "vacios-hoy.png").path)
    }

    @Test fun elCanalDelRecordatorioDiceQueAvisa() {
        val contexto = RuntimeEnvironment.getApplication()
        shadowOf(contexto).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val app = core(contexto).apply {
            saveProfile(UserProfile(birthYear = 1990, level = "intermediate", strength = "gym", cardio = listOf("running"),
                days = mapOf("MON" to 60, "TUE" to 60, "WED" to 60, "THU" to 60, "FRI" to 60, "SAT" to 60, "SUN" to 60)))
            setGoal(GoalKind.FITNESS)
            setReminder(8)
        }
        ReminderReceiver().onReceive(contexto, android.content.Intent("alarma"))
        val canal = contexto.getSystemService(NotificationManager::class.java).getNotificationChannel("daily")
        assertEquals("Un aviso al día con la sesión que te toca. No avisa los días de descanso.", canal.description.toString())
        assertEquals(app.data.reminderHour, 8)
    }

    @Test fun laNotificacionFijaDeGrabarSoloPrometeLoQueCumple() {
        val contexto = RuntimeEnvironment.getApplication()
        val servicio = Robolectric.buildService(RecordService::class.java).create().startCommand(0, 1)
        val n = shadowOf(servicio.get()).lastForegroundNotification
        assertEquals("El GPS sigue activo hasta que la termines. Pulsa para volver.", n.extras.getCharSequence(android.app.Notification.EXTRA_TEXT).toString())
        // «Pulsa para volver» es verdad: el toque abre Entrenar › Grabar con GPS (NavegacionTest.laNotificacionDeGrabarAbreGrabar)
        assertEquals(android.net.Uri.parse("brivel://entrenar/record"), shadowOf(n.contentIntent).savedIntent.data)
        assertEquals(contexto.packageName, shadowOf(n.contentIntent).savedIntent.component?.packageName)
    }
}
