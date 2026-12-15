package com.comicreader.app.core.reader

/**
 * Avance y retroceso de la lectura guiada. Kotlin puro para poder probarlo en
 * la JVM.
 *
 * Las viñetas se detectan por página y bajo demanda, así que al saltar a una
 * página aún sin detectar no se sabe cuántas tiene. Al retroceder a ella se usa
 * [LAST], que significa «la última viñeta», y se resuelve con [resolve] cuando
 * llega la detección.
 */
object GuidedNavigation {

    /** «Última viñeta de la página», mientras no se sepa cuántas tiene. */
    const val LAST = Int.MAX_VALUE

    data class Position(val page: Int, val panel: Int)

    /**
     * [panelCount] devuelve cuántas viñetas tiene una página, o null si aún no
     * se han detectado (entonces la página cuenta como una sola viñeta).
     */
    fun next(pos: Position, pageCount: Int, panelCount: (Int) -> Int?): Position {
        val count = panelCount(pos.page) ?: 1
        val panel = resolve(pos.panel, count)
        return when {
            panel < count - 1 -> Position(pos.page, panel + 1)
            pos.page < pageCount - 1 -> Position(pos.page + 1, 0)
            else -> Position(pos.page, panel)
        }
    }

    fun previous(pos: Position, panelCount: (Int) -> Int?): Position {
        val count = panelCount(pos.page) ?: 1
        val panel = resolve(pos.panel, count)
        return when {
            panel > 0 -> Position(pos.page, panel - 1)
            pos.page > 0 -> {
                val prev = panelCount(pos.page - 1)
                Position(pos.page - 1, if (prev == null) LAST else (prev - 1).coerceAtLeast(0))
            }
            else -> Position(pos.page, 0)
        }
    }

    /** Ajusta un índice de viñeta (que puede ser [LAST]) a una página de [count] viñetas. */
    fun resolve(panel: Int, count: Int): Int = panel.coerceIn(0, (count - 1).coerceAtLeast(0))
}
