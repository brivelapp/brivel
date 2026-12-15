package app.brivel.android

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import app.brivel.app.SYNC_ACTIVE
import app.brivel.app.SYNC_AGE
import app.brivel.app.SYNC_ACCEPT
import app.brivel.app.SYNC_CONSENT
import app.brivel.app.SYNC_POLICY_CHANGED
import app.brivel.app.SYNC_INTRO
import app.brivel.app.SYNC_JOIN_NOTE
import app.brivel.app.SYNC_NO_RECOVERY
import app.brivel.app.BrivelApp

private enum class SyncView { IDLE, CREATE, JOIN }

/** El código en grupos de 3 para leerlo y copiarlo sin errores. */
internal fun grouped(code: String) = code.chunked(3).joinToString(" ")

/** Lo que se escribe en el campo del código: en mayúsculas y sin espacios, que es lo que va al núcleo (UX T6, P9). */
internal fun typedCode(input: String) = input.filter { !it.isWhitespace() }.uppercase()

/** Enseña lo escrito en grupos de tres, con el cursor donde estaba: lo guardado va sin espacios. */
private object GroupedCode : VisualTransformation {
    override fun filter(text: AnnotatedString) = TransformedText(AnnotatedString(grouped(text.text)), object : OffsetMapping {
        override fun originalToTransformed(offset: Int) = if (offset == 0) 0 else offset + (offset - 1) / 3
        override fun transformedToOriginal(offset: Int) = (offset - offset / 4).coerceIn(0, text.length)
    })
}

@Composable
internal fun Consent(text: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    // Toda la fila marca la casilla: el texto es largo y tocar solo el cuadro cuesta
    Row(Modifier.toggleable(checked, role = Role.Checkbox, onValueChange = onChange), verticalAlignment = Alignment.Top) {
        Checkbox(checked, null, colors = CheckboxDefaults.colors(checkedColor = Palette.ok), modifier = Modifier.padding(Space.group))
        Text(text, fontSize = Type.secondary, modifier = Modifier.padding(top = Space.group))
    }
}

/**
 * Usar en otros dispositivos (docs/SINCRONIZACION.md), como web/src/Sync.tsx. Activar pide el consentimiento explícito
 * para datos de salud (RGPD art. 9.2.a) y la edad mínima, sin marcar. `allowCreate`: false en la bienvenida, donde
 * solo tiene sentido unirse a una copia que ya existe.
 */
@Composable
fun SyncCard(app: BrivelApp, act: Act, @Suppress("UNUSED_PARAMETER") version: Int, allowCreate: Boolean = true, joinNow: Boolean = false) {
    // `joinNow`: abierta desde «Unirlo» del aviso del 401, directa a unirse aunque el móvil aún guarde el código viejo
    var view by rememberSaveable { mutableStateOf(if (joinNow) SyncView.JOIN else SyncView.IDLE) }
    var consent by rememberSaveable { mutableStateOf(false) }
    var adult by rememberSaveable { mutableStateOf(false) }
    var typed by rememberSaveable { mutableStateOf("") }
    var showCode by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }

    Module {
        val code = app.syncCode
        when {
            code != null && view != SyncView.JOIN && app.syncNeedsConsent -> {
                SectionTitle("Sincronización en pausa")
                Secondary(SYNC_POLICY_CHANGED)
                Button(onClick = { app.acceptSyncPolicy(); act.syncNow() }) { Text(SYNC_ACCEPT) }
                TextButton(onClick = { act.run("Este móvil ya no sincroniza. La copia sigue en el servidor") { app.forgetSync() } }) {
                    LinkText("Dejar de sincronizar aquí")
                }
                TextButton(onClick = { confirmDelete = true }) { LinkText("Borrar la copia del servidor", color = Palette.danger) }
            }
            code != null && view != SyncView.JOIN -> {
                SectionTitle("Sincronización activada")
                Secondary(SYNC_ACTIVE)
                if (showCode) {
                    SelectionContainer { Text(grouped(code), fontFamily = Mono, fontSize = Num.M, fontWeight = FontWeight.SemiBold) }
                    Secondary("Escríbelo en el otro dispositivo, en «Usar en otros dispositivos» → «Tengo un código».")
                }
                ChipRow {
                    Button(onClick = { act.syncNow() }) { Text("Sincronizar ahora") }
                    TonalButton(onClick = { showCode = !showCode }) { Text(if (showCode) "Ocultar código" else "Ver código") }
                }
                TextButton(onClick = { act.run("Este móvil ya no sincroniza. La copia sigue en el servidor") { app.forgetSync() } }) {
                    LinkText("Dejar de sincronizar aquí")
                }
                TextButton(onClick = { confirmDelete = true }) { LinkText("Borrar la copia del servidor", color = Palette.danger) }
            }
            view == SyncView.IDLE -> {
                SectionTitle(if (allowCreate) "Usar en otros dispositivos" else "¿Ya usas Brivel en otro dispositivo?")
                Secondary(if (allowCreate) SYNC_INTRO else "Únete con su código y tendrás aquí los mismos datos.")
                ChipRow {
                    if (allowCreate) Button(onClick = { view = SyncView.CREATE }) { Text("Activar") }
                    TonalButton(onClick = { view = SyncView.JOIN }) { Text("Tengo un código") }
                }
            }
            else -> {
                val joining = view == SyncView.JOIN
                SectionTitle(if (joining) "Unirse con un código" else "Activar la sincronización")
                if (joining) {
                    OutlinedTextField(typed, { typed = typedCode(it) }, label = { Text("Código del otro dispositivo") }, singleLine = true,
                        textStyle = androidx.compose.ui.text.TextStyle(fontFamily = Mono, fontSize = Num.M),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false),
                        visualTransformation = GroupedCode, modifier = Modifier.fillMaxWidth())
                    Secondary(SYNC_JOIN_NOTE)
                }
                Consent(SYNC_CONSENT, consent) { consent = it }
                Consent(SYNC_AGE, adult) { adult = it }
                if (!joining) Secondary(SYNC_NO_RECOVERY)
                ChipRow {
                    Button(enabled = consent && adult && (!joining || typed.isNotBlank()), onClick = {
                        if (joining) act.suspend("Sincronizado: se han juntado los datos de este móvil con los de la copia") {
                            app.joinSync(typed)
                            view = SyncView.IDLE
                        } else act.suspend("Activada. Apunta el código: lo necesitas para añadir otro dispositivo") {
                            app.createSync()
                            view = SyncView.IDLE
                            showCode = true
                        }
                    }) { Text(if (joining) "Unirse" else "Activar") }
                    TonalButton(onClick = { view = SyncView.IDLE }) { Text("Cancelar") }
                }
            }
        }
    }
    if (confirmDelete) {
        AlertDialog(onDismissRequest = { confirmDelete = false },
            title = { Text("¿Borrar la copia del servidor?") },
            text = { Text("Los demás dispositivos dejarán de sincronizar. Los datos de este móvil se quedan.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    act.suspend("Copia borrada del servidor. Tus datos siguen en este móvil") { app.deleteSync() }
                }) { Text("Borrar", color = Palette.danger) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancelar") } })
    }
}
