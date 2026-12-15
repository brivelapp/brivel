package app.brivel.app

import kotlin.test.Test
import kotlin.test.assertEquals

/** Los textos de los permisos denegados (UX T6, P12) son del núcleo: Android e iOS los pintan tal cual. */
class PermissionTextsTest {
    @Test fun everyDenialSaysWhereToGo() {
        assertEquals("No llega nada: revisa en Salud → Acceso a datos que Brivel pueda leer.", PERMISSION_APPLE_HEALTH_EMPTY)
        assertEquals("Abrir ajustes", PERMISSION_OPEN_SETTINGS)
        assertEquals("Abrir Ajustes", PERMISSION_OPEN_SETTINGS_IOS)
        assertEquals("Abrir Health Connect", PERMISSION_OPEN_HEALTH_CONNECT)
        assertEquals("Instalar Health Connect", PERMISSION_INSTALL_HEALTH_CONNECT)
        assertEquals("Sin permiso para avisarte. Actívalo en los ajustes de notificaciones de Brivel.", PERMISSION_NOTIFICATIONS_DENIED)
    }
}
