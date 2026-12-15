package com.comicreader.app.core.opds

import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.InputStream
import java.net.URI
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Lee catálogos OPDS 1.x (Atom), el formato que sirven Komga, Kavita,
 * Calibre-Web, el servidor de Calibre y otros. Java puro para probarlo en la JVM.
 */
object OpdsParser {

    private const val ATOM = "http://www.w3.org/2005/Atom"
    private const val OPENSEARCH = "http://a9.com/-/spec/opensearch/1.1/"

    class NotOpdsException(message: String) : Exception(message)

    fun parseFeed(input: InputStream, feedUrl: String): OpdsFeed {
        val root = parse(input).documentElement
        if (root.localName != "feed" || root.namespaceURI != ATOM) {
            throw NotOpdsException("La dirección no devuelve un catálogo OPDS")
        }
        val links = children(root, ATOM, "link")
        val title = text(root, "title") ?: "Catálogo"
        val next = links.firstOrNull { it.getAttribute("rel") == "next" }?.href(feedUrl)
        val entries = children(root, ATOM, "entry").mapIndexed { i, e -> parseEntry(e, feedUrl, i) }
        return OpdsFeed(
            url = feedUrl,
            title = title,
            entries = entries,
            nextUrl = next,
            search = searchOf(links, feedUrl)
        )
    }

    /** Plantilla de búsqueda Atom de un documento OpenSearch. */
    fun parseOpenSearch(input: InputStream, descriptionUrl: String): OpdsSearch.Template? {
        val root = parse(input).documentElement
        val urls = children(root, OPENSEARCH, "Url")
        val best = urls.firstOrNull { it.getAttribute("type").contains("atom", ignoreCase = true) }
            ?: urls.firstOrNull()
            ?: return null
        val template = best.getAttribute("template").takeIf { it.isNotBlank() } ?: return null
        return OpdsSearch.Template(resolveTemplate(descriptionUrl, template))
    }

    private fun searchOf(links: List<Element>, base: String): OpdsSearch? {
        val search = links.filter { it.getAttribute("rel") == "search" }
        search.firstOrNull { it.getAttribute("href").contains("{searchTerms}") }?.let {
            return OpdsSearch.Template(resolveTemplate(base, it.getAttribute("href")))
        }
        search.firstOrNull { it.getAttribute("type").contains("opensearchdescription") }?.let {
            return OpdsSearch.Description(resolve(base, it.getAttribute("href")))
        }
        return null
    }

    private fun parseEntry(entry: Element, base: String, index: Int): OpdsEntry {
        val title = text(entry, "title")?.trim().orEmpty().ifEmpty { "Sin título" }
        val links = children(entry, ATOM, "link")
        val authors = children(entry, ATOM, "author").mapNotNull { text(it, "name")?.trim()?.takeIf(String::isNotEmpty) }
        val summary = (text(entry, "summary") ?: text(entry, "content"))?.let(::stripHtml)?.takeIf { it.isNotBlank() }

        var navigation: String? = null
        var thumbnail: String? = null
        var image: String? = null
        val acquisitions = mutableListOf<OpdsAcquisition>()
        for (link in links) {
            val rel = link.getAttribute("rel")
            val type = link.getAttribute("type").takeIf { it.isNotBlank() }
            val href = link.getAttribute("href").takeIf { it.isNotBlank() } ?: continue
            when {
                rel.startsWith("http://opds-spec.org/acquisition") && !rel.endsWith("/borrow") &&
                    !rel.endsWith("/buy") && !rel.endsWith("/subscribe") -> {
                    // Un mismo feed a veces enlaza a otro catálogo como «adquisición»
                    if (type?.contains("atom+xml") == true) { navigation = navigation ?: resolve(base, href); continue }
                    val ext = OpdsFiles.extensionFor(type, href)
                    acquisitions += OpdsAcquisition(
                        url = resolve(base, href),
                        mimeType = type,
                        label = OpdsFiles.labelFor(ext, type),
                        extension = ext,
                        length = link.getAttribute("length").toLongOrNull()
                            ?: link.getAttributeNS("http://purl.org/dc/terms/", "extent").let(OpdsFiles::parseExtent)
                    )
                }
                rel == "http://opds-spec.org/image/thumbnail" || rel == "x-stanza-cover-image-thumbnail" ||
                    rel == "http://opds-spec.org/thumbnail" -> thumbnail = resolve(base, href)
                rel == "http://opds-spec.org/image" || rel == "x-stanza-cover-image" ||
                    rel == "http://opds-spec.org/cover" -> image = resolve(base, href)
                type?.contains("atom+xml") == true && rel != "alternate" && rel != "self" &&
                    navigation == null -> navigation = resolve(base, href)
            }
        }
        // Un mismo formato repetido (p. ej. dos enlaces CBZ) se muestra una vez
        val unique = acquisitions.distinctBy { it.label }
        return OpdsEntry(
            id = text(entry, "id")?.trim()?.takeIf { it.isNotEmpty() } ?: "$base#$index",
            title = title,
            author = authors.joinToString(", ").takeIf { it.isNotEmpty() },
            summary = summary,
            navigationUrl = if (unique.isEmpty()) navigation else null,
            acquisitions = unique,
            thumbnailUrl = thumbnail,
            imageUrl = image
        )
    }

    // ---- Utilidades ----

    private fun parse(input: InputStream) = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
        // Sin DTD ni entidades externas (XXE)
        runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
        runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        isExpandEntityReferences = false
    }.newDocumentBuilder().parse(input)

    private fun children(parent: Element, ns: String, name: String): List<Element> {
        val out = mutableListOf<Element>()
        var node: Node? = parent.firstChild
        while (node != null) {
            if (node is Element && node.localName == name && node.namespaceURI == ns) out += node
            node = node.nextSibling
        }
        return out
    }

    private fun text(parent: Element, name: String): String? =
        children(parent, ATOM, name).firstOrNull()?.textContent

    private fun Element.href(base: String): String? =
        getAttribute("href").takeIf { it.isNotBlank() }?.let { resolve(base, it) }

    /** Resuelve una dirección relativa respecto a la del feed. */
    fun resolve(base: String, href: String): String =
        runCatching { URI(base).resolve(URI(href.trim().replace(" ", "%20"))).toString() }.getOrDefault(href)

    /** Igual que [resolve], pero conservando las llaves de la plantilla. */
    private fun resolveTemplate(base: String, template: String): String {
        val marker = "SEARCHTERMSMARKER"
        val clean = template.replace("{searchTerms}", marker).replace(Regex("\\{[a-zA-Z:]+\\?\\}"), "")
        return resolve(base, clean).replace(marker, "{searchTerms}")
    }

    private fun stripHtml(s: String): String =
        s.replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("</p>", RegexOption.IGNORE_CASE), "\n\n")
            .replace(Regex("<[^>]+>"), "")
            .replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
            .replace("&quot;", "\"").replace("&#39;", "'")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
}
