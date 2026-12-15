package com.comicreader.app.core.metadata

import java.text.Normalizer

/**
 * Traduce al inglés los títulos de cómics publicados en español, para buscarlos
 * en Metron, que cataloga las ediciones originales estadounidenses.
 *
 * - Primero, títulos completos conocidos: «El regreso del Caballero Oscuro» →
 *   «The Dark Knight Returns».
 * - Si no, se cambian los nombres de personajes y equipos y los adjetivos que
 *   los acompañan: «El Asombroso Hombre Araña» → «The Amazing Spider-Man»,
 *   «Patrulla-X» → «X-Men».
 *
 * Devuelve null si no reconoce nada, para buscar con el título tal cual.
 * Kotlin puro para poder probarlo en la JVM.
 */
object SpanishTitles {

    /** Títulos completos (clave normalizada → título original). */
    private val fullTitles: Map<String, String> = mapOf(
        "el regreso del caballero oscuro" to "The Dark Knight Returns",
        "batman el regreso del caballero oscuro" to "The Dark Knight Returns",
        "el caballero oscuro regresa" to "The Dark Knight Returns",
        "batman el caballero oscuro regresa" to "The Dark Knight Returns",
        "el contraataque del caballero oscuro" to "The Dark Knight Strikes Again",
        "batman ano uno" to "Batman: Year One",
        "batman la broma asesina" to "Batman: The Killing Joke",
        "la broma asesina" to "Batman: The Killing Joke",
        "batman el largo halloween" to "Batman: The Long Halloween",
        "el largo halloween" to "Batman: The Long Halloween",
        "batman victoria oscura" to "Batman: Dark Victory",
        "batman silencio" to "Batman: Hush",
        "batman el tribunal de los buhos" to "Batman",
        "superman hijo rojo" to "Superman: Red Son",
        "superman para todas las estaciones" to "Superman for All Seasons",
        "all star superman" to "All-Star Superman",
        "crisis en tierras infinitas" to "Crisis on Infinite Earths",
        "crisis infinita" to "Infinite Crisis",
        "crisis final" to "Final Crisis",
        "noche mas oscura" to "Blackest Night",
        "la noche mas oscura" to "Blackest Night",
        "el dia mas brillante" to "Brightest Day",
        "punto de inflexion" to "Flashpoint",
        "reino del manana" to "Kingdom Come",
        "venganza de los mutantes" to "Inferno",
        "la saga de fenix oscura" to "Uncanny X-Men",
        "dias del futuro pasado" to "Uncanny X-Men",
        "guerra civil" to "Civil War",
        "invasion secreta" to "Secret Invasion",
        "reinado oscuro" to "Dark Reign",
        "asedio" to "Siege",
        "las guerras secretas" to "Secret Wars",
        "guerras secretas" to "Secret Wars",
        "el guantelete del infinito" to "The Infinity Gauntlet",
        "la guerra del infinito" to "The Infinity War",
        "la cruzada del infinito" to "The Infinity Crusade",
        "dinastia de m" to "House of M",
        "la casa de m" to "House of M",
        "planeta hulk" to "Planet Hulk",
        "hulk planeta hulk" to "Planet Hulk",
        "los muertos vivientes" to "The Walking Dead",
        "the walking dead los muertos vivientes" to "The Walking Dead",
        "la cosa del pantano" to "Swamp Thing",
        "la saga de la cosa del pantano" to "Saga of the Swamp Thing",
        "v de vendetta" to "V for Vendetta",
        "desde el infierno" to "From Hell",
        "la liga de los caballeros extraordinarios" to "The League of Extraordinary Gentlemen",
        "predicador" to "Preacher",
        "los invisibles" to "The Invisibles",
        "fabulas" to "Fables",
        "y el ultimo hombre" to "Y: The Last Man",
        "los perdedores" to "The Losers",
        "100 balas" to "100 Bullets",
        "cien balas" to "100 Bullets",
        "invencible" to "Invincible",
        "las aventuras de tintin" to "Tintin"
    )

    /**
     * Personajes, equipos y adjetivos. Las claves están normalizadas y van de
     * más larga a más corta al aplicarlas, para que «la imposible patrulla x»
     * gane a «patrulla x».
     */
    private val phrases: Map<String, String> = mapOf(
        // Spider-Man
        "el asombroso hombre arana" to "The Amazing Spider-Man",
        "el sorprendente hombre arana" to "The Amazing Spider-Man",
        "el espectacular hombre arana" to "The Spectacular Spider-Man",
        "el sensacional hombre arana" to "Sensational Spider-Man",
        "el increible hombre arana" to "The Amazing Spider-Man",
        "el asombroso spiderman" to "The Amazing Spider-Man",
        "el asombroso spider man" to "The Amazing Spider-Man",
        "el espectacular spiderman" to "The Spectacular Spider-Man",
        "el espectacular spider man" to "The Spectacular Spider-Man",
        "el hombre arana" to "Spider-Man",
        "hombre arana" to "Spider-Man",
        "mujer arana" to "Spider-Woman",
        "chica arana" to "Spider-Girl",
        "spiderman" to "Spider-Man",
        // Mutantes
        "la imposible patrulla x" to "Uncanny X-Men",
        "imposible patrulla x" to "Uncanny X-Men",
        "la patrulla x" to "X-Men",
        "patrulla x" to "X-Men",
        "los nuevos mutantes" to "New Mutants",
        "nuevos mutantes" to "New Mutants",
        "factor x" to "X-Factor",
        "fuerza x" to "X-Force",
        "lobezno" to "Wolverine",
        "masacre" to "Deadpool",
        // Marvel
        "los vengadores" to "Avengers",
        "vengadores" to "Avengers",
        "los nuevos vengadores" to "New Avengers",
        "los vengadores de la costa oeste" to "West Coast Avengers",
        "los jovenes vengadores" to "Young Avengers",
        "los vengadores secretos" to "Secret Avengers",
        "los poderosos vengadores" to "Mighty Avengers",
        "los cuatro fantasticos" to "Fantastic Four",
        "cuatro fantasticos" to "Fantastic Four",
        "los 4 fantasticos" to "Fantastic Four",
        "4 fantasticos" to "Fantastic Four",
        "el capitan america" to "Captain America",
        "capitan america" to "Captain America",
        "la capitana marvel" to "Captain Marvel",
        "capitana marvel" to "Captain Marvel",
        "el capitan marvel" to "Captain Marvel",
        "capitan marvel" to "Captain Marvel",
        "el poderoso thor" to "The Mighty Thor",
        "el increible hulk" to "The Incredible Hulk",
        "el increible hulka" to "She-Hulk",
        "la sensacional hulka" to "The Sensational She-Hulk",
        "hulka" to "She-Hulk",
        "la masa" to "Hulk",
        "el invencible iron man" to "The Invincible Iron Man",
        "el invencible hombre de hierro" to "The Invincible Iron Man",
        "el hombre de hierro" to "Iron Man",
        "hombre de hierro" to "Iron Man",
        "dan defensor" to "Daredevil",
        "el castigador" to "The Punisher",
        "castigador" to "The Punisher",
        "la pantera negra" to "Black Panther",
        "pantera negra" to "Black Panther",
        "la viuda negra" to "Black Widow",
        "viuda negra" to "Black Widow",
        "ojo de halcon" to "Hawkeye",
        "la bruja escarlata" to "Scarlet Witch",
        "bruja escarlata" to "Scarlet Witch",
        "el caballero luna" to "Moon Knight",
        "caballero luna" to "Moon Knight",
        "el motorista fantasma" to "Ghost Rider",
        "motorista fantasma" to "Ghost Rider",
        "el doctor extrano" to "Doctor Strange",
        "doctor extrano" to "Doctor Strange",
        "el doctor muerte" to "Doctor Doom",
        "doctor muerte" to "Doctor Doom",
        "estela plateada" to "Silver Surfer",
        "el surfista plateado" to "Silver Surfer",
        "surfista plateado" to "Silver Surfer",
        "los guardianes de la galaxia" to "Guardians of the Galaxy",
        "guardianes de la galaxia" to "Guardians of the Galaxy",
        "los defensores" to "Defenders",
        "los eternos" to "Eternals",
        "los inhumanos" to "Inhumans",
        "los thunderbolts" to "Thunderbolts",
        "el hombre hormiga" to "Ant-Man",
        "hombre hormiga" to "Ant-Man",
        "la avispa" to "Wasp",
        "puno de hierro" to "Iron Fist",
        "la cosa" to "The Thing",
        "la antorcha humana" to "Human Torch",
        "conan el barbaro" to "Conan the Barbarian",
        "la espada salvaje de conan" to "The Savage Sword of Conan",
        "la tumba de dracula" to "Tomb of Dracula",
        // DC
        "la liga de la justicia de america" to "Justice League of America",
        "liga de la justicia de america" to "Justice League of America",
        "la liga de la justicia" to "Justice League",
        "liga de la justicia" to "Justice League",
        "la sociedad de la justicia" to "Justice Society of America",
        "sociedad de la justicia" to "Justice Society of America",
        "los jovenes titanes" to "Teen Titans",
        "jovenes titanes" to "Teen Titans",
        "los nuevos titanes" to "The New Teen Titans",
        "nuevos titanes" to "The New Teen Titans",
        "los titanes" to "Titans",
        "linterna verde" to "Green Lantern",
        "los green lantern corps" to "Green Lantern Corps",
        "flecha verde" to "Green Arrow",
        "la mujer maravilla" to "Wonder Woman",
        "mujer maravilla" to "Wonder Woman",
        "el escuadron suicida" to "Suicide Squad",
        "escuadron suicida" to "Suicide Squad",
        "la patrulla condenada" to "Doom Patrol",
        "patrulla condenada" to "Doom Patrol",
        "detective marciano" to "Martian Manhunter",
        "el detective marciano" to "Martian Manhunter",
        "batichica" to "Batgirl",
        "la batichica" to "Batgirl",
        "batimujer" to "Batwoman",
        "gatubela" to "Catwoman",
        "hiedra venenosa" to "Poison Ivy",
        "el guason" to "Joker",
        "guason" to "Joker",
        "el joker" to "Joker",
        "el caballero oscuro" to "Dark Knight",
        "caballero oscuro" to "Dark Knight",
        "el hombre de acero" to "Man of Steel",
        "hombre de acero" to "Man of Steel",
        "superchica" to "Supergirl",
        "el sandman" to "Sandman",
        "la cosa del pantano" to "Swamp Thing",
        "cosa del pantano" to "Swamp Thing",
        // Adjetivos sueltos delante de un nombre ya en inglés
        "el asombroso" to "The Amazing",
        "la asombrosa" to "The Amazing",
        "el espectacular" to "The Spectacular",
        "el sensacional" to "The Sensational",
        "la sensacional" to "The Sensational",
        "el increible" to "The Incredible",
        "la increible" to "The Incredible",
        "el invencible" to "The Invincible",
        "el poderoso" to "The Mighty",
        "la poderosa" to "The Mighty",
        "el imposible" to "Uncanny",
        "la imposible" to "Uncanny",
        "los nuevos" to "New",
        "las nuevas" to "New",
        "los ultimates" to "The Ultimates",
        "ultimate el hombre arana" to "Ultimate Spider-Man",
        "ultimate patrulla x" to "Ultimate X-Men",
        "ultimate los cuatro fantasticos" to "Ultimate Fantastic Four"
    )

    /** Frases como listas de palabras, de más larga a más corta. */
    private val phraseTokens: List<Pair<List<String>, String>> = phrases.entries
        .map { (k, v) -> k.split(' ') to v }
        .sortedByDescending { it.first.size }

    /** Palabras sueltas que solo sobran en la consulta en inglés. */
    private val leftoverArticles = setOf("el", "la", "los", "las", "de", "del", "y")

    /**
     * Título en inglés para [title], o null si no se reconoce nada. No traduce
     * lo que ya está en inglés: «Batman» o «Saga» devuelven null.
     */
    fun toEnglish(title: String): String? {
        val tokens = tokenize(title)
        if (tokens.isEmpty()) return null
        val key = tokens.joinToString(" ") { it.key }
        fullTitles[key]?.let { return it }

        val out = mutableListOf<String>()
        var replaced = false
        var i = 0
        while (i < tokens.size) {
            val match = phraseTokens.firstOrNull { (words, _) ->
                i + words.size <= tokens.size && words.indices.all { tokens[i + it].key == words[it] }
            }
            if (match != null) {
                out += match.second
                replaced = true
                i += match.first.size
            } else {
                out += tokens[i].text
                i++
            }
        }
        if (!replaced) return null
        // «Spider-Man de los X-Men» → «Spider-Man X-Men»: los artículos sueltos no ayudan
        return out.filterNot { it.lowercase().let(::stripAccents) in leftoverArticles }
            .joinToString(" ")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .takeIf { it.isNotEmpty() && !it.equals(title.trim(), ignoreCase = true) }
    }

    private data class Token(val text: String, val key: String)

    /** Palabras del título con su forma normalizada (minúsculas, sin acentos ni signos). */
    private fun tokenize(title: String): List<Token> =
        title.split(Regex("""[^\p{L}\p{N}]+"""))
            .filter { it.isNotEmpty() }
            .map { Token(it, stripAccents(it.lowercase())) }

    private fun stripAccents(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("""\p{M}+"""), "")
}
