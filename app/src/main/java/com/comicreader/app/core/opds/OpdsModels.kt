package com.comicreader.app.core.opds

/** Una página de un catálogo OPDS 1.x (feed Atom). */
data class OpdsFeed(
    val url: String,
    val title: String,
    val entries: List<OpdsEntry>,
    /** Siguiente página del mismo listado (rel="next"), ya resuelta a URL absoluta. */
    val nextUrl: String? = null,
    /** Búsqueda: plantilla con {searchTerms} o descripción OpenSearch por leer. */
    val search: OpdsSearch? = null
) {
    /** true si es un listado de títulos (mostrar como portadas) y no de carpetas. */
    val isAcquisition: Boolean get() = entries.isNotEmpty() && entries.count { it.isPublication } * 2 >= entries.size
}

sealed interface OpdsSearch {
    /** URL con {searchTerms} lista para rellenar. */
    data class Template(val template: String) : OpdsSearch {
        fun urlFor(query: String): String =
            template.replace("{searchTerms}", java.net.URLEncoder.encode(query.trim(), "UTF-8").replace("+", "%20"))
                // Parámetros opcionales de OpenSearch que no usamos
                .replace(Regex("\\{[a-zA-Z:]+\\?\\}"), "")
    }

    /** Documento OpenSearch que hay que descargar para obtener la plantilla. */
    data class Description(val url: String) : OpdsSearch
}

data class OpdsEntry(
    val id: String,
    val title: String,
    val author: String? = null,
    val summary: String? = null,
    /** Enlace a otro feed (subsección, serie, estantería…). */
    val navigationUrl: String? = null,
    /** Formatos descargables del título. */
    val acquisitions: List<OpdsAcquisition> = emptyList(),
    val thumbnailUrl: String? = null,
    val imageUrl: String? = null
) {
    val isPublication: Boolean get() = acquisitions.isNotEmpty()

    /** Portada para la cuadrícula: la miniatura si la hay. */
    val coverUrl: String? get() = thumbnailUrl ?: imageUrl
}

data class OpdsAcquisition(
    val url: String,
    val mimeType: String?,
    /** Nombre del formato para el botón («CBZ», «EPUB»…). */
    val label: String,
    /** Extensión con la que se guarda el archivo, si se reconoce. */
    val extension: String?,
    /** Tamaño en bytes si el servidor lo indica (atributo length). */
    val length: Long? = null
)
