package com.comicreader.app.core.metadata

/**
 * ISBN: validación por dígito de control y búsqueda en texto (páginas de
 * créditos, identificadores del OPF). Siempre devuelve ISBN-13.
 */
object Isbn {

    /** "ISBN 978-84-..." o "ISBN-10: 0-441-..." */
    private val labeled = Regex("""(?i)\bISBN(?:-1[03])?\s*[:：]?\s*([0-9][0-9\- ]{8,16}[0-9Xx])""")
    /** 13 dígitos que empiezan por 978/979, con o sin guiones, sin etiqueta. */
    private val bare13 = Regex("""(?<![0-9])(97[89](?:[\- ]?[0-9]){10})(?![0-9])""")

    /** Normaliza a ISBN-13 si es válido; null si no lo es. */
    fun normalize(raw: String): String? {
        val digits = raw.uppercase().filter { it.isDigit() || it == 'X' }
        return when {
            digits.length == 13 && digits.all { it.isDigit() } && valid13(digits) -> digits
            digits.length == 10 && valid10(digits) -> to13(digits)
            else -> null
        }
    }

    /** ISBN válidos que aparecen en el texto, primero los etiquetados, sin repetir. */
    fun findAll(text: String): List<String> {
        val found = LinkedHashSet<String>()
        labeled.findAll(text).forEach { m -> normalize(m.groupValues[1])?.let(found::add) }
        bare13.findAll(text).forEach { m -> normalize(m.groupValues[1])?.let(found::add) }
        return found.toList()
    }

    fun find(text: String): String? = findAll(text).firstOrNull()

    /** Una búsqueda escrita por el usuario que en realidad es un ISBN. */
    fun fromQuery(query: String): String? {
        val q = query.trim().removePrefix("isbn:").removePrefix("ISBN").trim(':', ' ')
        return if (q.all { it.isDigit() || it == '-' || it == ' ' || it == 'X' || it == 'x' }) normalize(q) else null
    }

    private fun valid13(d: String): Boolean {
        val sum = d.mapIndexed { i, c -> (c - '0') * if (i % 2 == 0) 1 else 3 }.sum()
        return sum % 10 == 0
    }

    private fun valid10(d: String): Boolean {
        if (d.take(9).any { !it.isDigit() }) return false
        val sum = d.mapIndexed { i, c -> (if (c == 'X') 10 else c - '0') * (10 - i) }.sum()
        return sum % 11 == 0
    }

    private fun to13(isbn10: String): String {
        val body = "978" + isbn10.take(9)
        val sum = body.mapIndexed { i, c -> (c - '0') * if (i % 2 == 0) 1 else 3 }.sum()
        return body + ((10 - sum % 10) % 10)
    }
}
