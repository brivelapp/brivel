package app.brivel.app

import kotlin.test.Test
import kotlin.test.assertEquals

/** «Editar Hoy» (d2): los anuncios de posición y el sitio en que queda un widget, iguales en las tres plataformas. */
class WidgetEditTest {
    private val slots = listOf(WidgetSlot("week", true), WidgetSlot("sleep", false), WidgetSlot("hrv", false), WidgetSlot("steps", false))

    @Test fun `el anuncio dice la posicion en la lista y no en la rejilla`() {
        assertEquals("Sueño, ahora 2.º de 4", widgetPositionText("Sueño", 1, 4))
        assertEquals("Esta semana, ahora 1.º de 4", widgetPositionText("Esta semana", 0, 4))
    }

    @Test fun `coger un widget dice como moverlo`() {
        assertEquals("Sueño cogido, 2.º de 4. Mueve con las flechas, suelta con espacio, cancela con escape.", widgetPickedText("Sueño", 1, 4))
    }

    @Test fun `donde queda tras moverlo sigue a moveSlot y se queda dentro de la lista`() {
        for (to in listOf(-3, 0, 1, 2, 3, 99)) {
            val moved = moveSlot(slots, "sleep", to)
            assertEquals(moved.indexOfFirst { it.key == "sleep" }, slotIndexAfterMove(slots, "sleep", to), "to=$to")
        }
        assertEquals(-1, slotIndexAfterMove(slots, "no-existe", 0))
    }
}
