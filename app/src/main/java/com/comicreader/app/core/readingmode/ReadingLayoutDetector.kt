package com.comicreader.app.core.readingmode

import com.comicreader.app.data.models.ReadingDirection
import com.comicreader.app.data.models.ReadingMode

/**
 * Modo y dirección de lectura deducidos para un cómic, con el motivo
 * (útil para mostrarlo al usuario y para depurar).
 */
data class ReadingLayout(
    val mode: ReadingMode,
    val direction: ReadingDirection,
    val reason: Reason
) {
    enum class Reason { COMIC_INFO_MANGA, COMIC_INFO_WEBTOON, TALL_PAGES, DEFAULT }
}

/**
 * Detecta si un cómic es americano/europeo, manga o webtoon sin que el usuario
 * configure nada. Kotlin puro para poder probarlo en la JVM.
 *
 * Orden de prioridad:
 * 1. ComicInfo.xml: `<Manga>Yes</Manga>` o `YesAndRightToLeft` → manga (derecha a izquierda);
 *    `Webtoon` en `<Format>`, `<Genre>` o `<Tags>` → webtoon.
 * 2. Proporción de las páginas: si la mediana alto/ancho supera [tallRatio],
 *    son tiras verticales → webtoon.
 * 3. Por defecto: página a página, de izquierda a derecha.
 */
object ReadingLayoutDetector {

    /** Una página A4/cómic ronda 1.4-1.6; las tiras de webtoon superan con creces 2. */
    const val TALL_RATIO = 2.2

    fun detect(comicInfoXml: String?, pageSizes: List<Pair<Int, Int>>): ReadingLayout {
        val info = comicInfoXml?.let { ComicInfo.parse(it) }

        if (info?.isWebtoon == true) {
            return ReadingLayout(ReadingMode.WEBTOON, ReadingDirection.LEFT_TO_RIGHT, ReadingLayout.Reason.COMIC_INFO_WEBTOON)
        }
        if (info?.isManga == true) {
            return ReadingLayout(ReadingMode.PAGE, ReadingDirection.RIGHT_TO_LEFT, ReadingLayout.Reason.COMIC_INFO_MANGA)
        }

        val ratios = pageSizes
            .filter { (w, h) -> w > 0 && h > 0 }
            .map { (w, h) -> h.toDouble() / w }
            .sorted()
        if (ratios.isNotEmpty() && ratios[ratios.size / 2] >= TALL_RATIO) {
            return ReadingLayout(ReadingMode.WEBTOON, ReadingDirection.LEFT_TO_RIGHT, ReadingLayout.Reason.TALL_PAGES)
        }

        return ReadingLayout(ReadingMode.PAGE, ReadingDirection.LEFT_TO_RIGHT, ReadingLayout.Reason.DEFAULT)
    }
}

/**
 * Datos de ComicInfo.xml (formato de ComicRack, usado por Komga, Kavita y la
 * mayoría de herramientas de catalogación). Se usan para detectar el modo de
 * lectura y para la ficha de metadatos.
 */
data class ComicInfo(
    val manga: String? = null,
    val format: String? = null,
    val genre: String? = null,
    val tags: String? = null,
    val title: String? = null,
    val series: String? = null,
    val number: String? = null,
    val volume: String? = null,
    val year: String? = null,
    val writer: String? = null,
    val penciller: String? = null,
    val inker: String? = null,
    val colorist: String? = null,
    val publisher: String? = null,
    val summary: String? = null,
    val language: String? = null
) {

    val isManga: Boolean
        get() = manga?.trim()?.lowercase() in setOf("yes", "yesandrighttoleft")

    val isWebtoon: Boolean
        get() = listOfNotNull(format, genre, tags).any { it.contains("webtoon", ignoreCase = true) }

    companion object {
        fun parse(xml: String) = ComicInfo(
            manga = tag(xml, "Manga"),
            format = tag(xml, "Format"),
            genre = tag(xml, "Genre"),
            tags = tag(xml, "Tags"),
            title = tag(xml, "Title"),
            series = tag(xml, "Series"),
            number = tag(xml, "Number"),
            volume = tag(xml, "Volume"),
            year = tag(xml, "Year"),
            writer = tag(xml, "Writer"),
            penciller = tag(xml, "Penciller"),
            inker = tag(xml, "Inker"),
            colorist = tag(xml, "Colorist"),
            publisher = tag(xml, "Publisher"),
            summary = tag(xml, "Summary"),
            language = tag(xml, "LanguageISO")
        )

        private fun tag(xml: String, name: String): String? =
            Regex("<$name>\\s*([^<]*?)\\s*</$name>", RegexOption.IGNORE_CASE)
                .find(xml)?.groupValues?.get(1)
                ?.takeIf { it.isNotEmpty() }
                ?.let(::unescape)

        private fun unescape(s: String) = s
            .replace("&lt;", "<").replace("&gt;", ">")
            .replace("&quot;", "\"").replace("&apos;", "'")
            .replace("&amp;", "&")
    }
}
