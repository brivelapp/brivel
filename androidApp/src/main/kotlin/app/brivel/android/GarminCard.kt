package app.brivel.android

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.brivel.app.BrivelApp
import app.brivel.app.GARMIN_ACCEPT
import app.brivel.app.GARMIN_CONSENT
import app.brivel.app.GARMIN_DISCONNECT
import app.brivel.app.GARMIN_HOW
import app.brivel.app.GARMIN_INTRO
import app.brivel.app.GARMIN_PAUSED_TITLE
import app.brivel.app.GARMIN_POLICY_CHANGED
import app.brivel.app.GARMIN_TITLE
import app.brivel.app.SYNC_AGE
import app.brivel.app.garminStatus

/**
 * Garmin Connect™ (política de privacidad, apartado 5), como web/src/Garmin.tsx. Conectar pide el consentimiento
 * explícito para datos de salud y la edad mínima, sin marcar; después los datos llegan solos (Root: al abrir y al
 * deslizar hacia abajo). La vuelta desde Garmin llega a MainActivity por brivel://garmin.
 */
@Composable
fun GarminCard(app: BrivelApp, act: Act, @Suppress("UNUSED_PARAMETER") version: Int) {
    var asking by rememberSaveable { mutableStateOf(false) }
    var consent by rememberSaveable { mutableStateOf(false) }
    var adult by rememberSaveable { mutableStateOf(false) }
    var confirm by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current

    Module {
        // Nombre completo de la app y su icono, como piden las normas de marca de Garmin al conectar
        Row(horizontalArrangement = Arrangement.spacedBy(Space.inCard), verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.drawable.garmin_connect), contentDescription = null,
                modifier = Modifier.size(28.dp).clip(RoundedCornerShape(7.dp)))  // fuera de la escala: el logotipo de Garmin lo pide así
            SectionTitle(GARMIN_TITLE)
        }
        when {
            app.garminConnected -> {
                if (app.garminNeedsConsent) {
                    SectionTitle(GARMIN_PAUSED_TITLE)
                    Secondary(GARMIN_POLICY_CHANGED)
                    PrimaryButton(GARMIN_ACCEPT) { act.suspend("Garmin sigue conectado") { app.acceptGarminPolicy(); app.pullGarmin() } }
                } else {
                    Secondary(garminStatus(app.garminSyncedAt()))
                }
                ActionButton(onClick = { confirm = true }) { ActionText("Desconectar Garmin", color = Palette.danger) }
            }
            !asking -> {
                Secondary(GARMIN_INTRO)
                TonalButton(onClick = { asking = true }) { Text("Conectar Garmin Connect™") }
            }
            else -> {
                Secondary(GARMIN_HOW)
                Consent(GARMIN_CONSENT, consent) { consent = it }
                Consent(SYNC_AGE, adult) { adult = it }
                ChipRow {
                    PrimaryButton("Ir a Garmin", enabled = consent && adult) {
                        act.suspend(null) {
                            val url = app.startGarmin()
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                            asking = false
                        }
                    }
                    TonalButton(onClick = { asking = false }) { Text("Cancelar") }
                }
            }
        }
    }
    if (confirm) {
        AlertDialog(onDismissRequest = { confirm = false }, containerColor = Palette.surface,
            title = { Text("¿Desconectar Garmin?") },
            text = { Text(GARMIN_DISCONNECT) },
            confirmButton = { TextButton(onClick = {
                    confirm = false
                    act.suspend("Garmin desconectado") { app.disconnectGarmin() }
                }) { Text("Desconectar", color = Palette.danger) } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancelar") } })
    }
}
