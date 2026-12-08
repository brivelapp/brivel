package app.brivel.android

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue

/** Las cinco pestañas, por orden. El nombre es el de la ruta (brivel://entrenar/record) y el de web/e2e/mapa.ts. */
enum class Tab { HOY, CALENDARIO, ENTRENAR, PROGRESO, PERFIL }

/**
 * Dónde está la persona (UX-R10a-022): la pestaña y la subpantalla abierta en cada una («settings/health» es Ajustes ›
 * Health Connect). Vive en Root y se guarda: sobrevive a girar, al modo oscuro, al tamaño de letra y a que el sistema
 * cierre la app, y cada pestaña sigue donde estaba al volver a ella. Cualquier pantalla o notificación abre una
 * subpantalla de otra pestaña con [open], y atrás vuelve a la de origen.
 */
@Stable
class Nav(tab: Tab = Tab.HOY, pages: Map<Tab, String> = emptyMap(), from: Tab? = null) {
    var tab by mutableStateOf(tab)
        private set
    /** La pestaña desde la que se abrió esta (Progreso › «Ir a Ajustes»): atrás vuelve allí, no a Hoy. */
    var from by mutableStateOf(from)
        private set
    private val pages = mutableStateMapOf<Tab, String>().apply { putAll(pages) }

    /** La subpantalla abierta en [tab], o null si está en su raíz. */
    fun page(tab: Tab = this.tab): String? = pages[tab]

    /** Tocar una pestaña. Si ya es la activa, vuelve a su raíz (UX-R10a-009). */
    fun select(tab: Tab) {
        if (tab == this.tab) pages.remove(tab)
        this.tab = tab
        from = null
    }

    /** Abre [page] en [tab] (su raíz con null). Desde otra pestaña, atrás vuelve a la de origen. */
    fun open(tab: Tab, page: String? = null) {
        from = when { tab != this.tab -> this.tab; pages[tab] == null -> null; else -> from }
        this.tab = tab
        if (page == null) pages.remove(tab) else pages[tab] = page
    }

    /** Abre una ruta «pestaña/subpantalla» (brivel://entrenar/record, desde una notificación). Si no existe, nada. */
    fun open(route: String) {
        val tab = Tab.entries.firstOrNull { it.name.equals(route.substringBefore('/'), ignoreCase = true) } ?: return
        open(tab, route.substringAfter('/', "").ifEmpty { null })
    }

    /** Hay algo que cerrar antes de salir de la app: una subpantalla, o una pestaña que no es Hoy. */
    val canGoBack: Boolean get() = pages[tab] != null || tab != Tab.HOY

    /**
     * Atrás: Ajustes › página → Ajustes → Perfil; lo abierto desde otra pestaña vuelve a ella; la raíz de una pestaña que
     * no es Hoy, a Hoy (UX-R10a-008). En Hoy sin nada abierto no hace nada: ese atrás es del sistema y sale de la app.
     */
    fun back() {
        val page = pages[tab]
        if (page != null) {
            val up = page.substringBeforeLast('/', "")
            if (up.isNotEmpty()) { pages[tab] = up; return }
            pages.remove(tab)
            if (from == null) return
        }
        tab = from ?: Tab.HOY
        from = null
    }

    companion object {
        /** Para rememberSaveable: la pestaña, la de origen y la subpantalla de cada una, como texto. */
        val Saver = listSaver<Nav, String>(
            save = { n -> listOf(n.tab.name, n.from?.name.orEmpty()) + Tab.entries.map { n.pages[it].orEmpty() } },
            restore = { l ->
                Nav(Tab.valueOf(l[0]), Tab.entries.zip(l.drop(2)).filter { it.second.isNotEmpty() }.toMap(),
                    l[1].ifEmpty { null }?.let(Tab::valueOf))
            },
        )
    }
}

@Composable
fun rememberNav(): Nav = rememberSaveable(saver = Nav.Saver) { Nav() }

/** Una ruta pedida desde fuera (una notificación). Es un objeto nuevo en cada petición: la misma ruta dos veces, dos veces. */
class Opening(val route: String)
