package com.comicreader.app.core.recommend

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecommenderTest {

    private var nextId = 1L

    private fun item(
        path: String,
        progress: Float = 0f,
        lastRead: Long = if (progress > 0f) 100 else 0,
        added: Long = 0,
        writers: List<String> = emptyList(),
        artists: List<String> = emptyList(),
        genres: List<String> = emptyList(),
        favorite: Boolean = false,
        ebook: Boolean = false
    ) = RecItem(
        id = nextId++,
        fileName = path.substringAfterLast('/'),
        folder = path.substringBeforeLast('/', "").takeIf { it.isNotEmpty() },
        title = path.substringAfterLast('/').substringBeforeLast('.'),
        isEbook = ebook,
        progress = progress,
        lastRead = lastRead,
        added = added,
        favorite = favorite,
        writers = writers,
        artists = artists,
        genres = genres
    )

    private fun List<RecRow>.row(kind: RecRow.Kind) = firstOrNull { it.kind == kind }
    private fun RecRow.ids() = picks.map { it.id }

    @Test fun `propone el numero siguiente al ultimo terminado`() {
        val s1 = item("Saga/Saga 001.cbz", progress = 1f, lastRead = 10)
        val s2 = item("Saga/Saga 002.cbz", progress = 1f, lastRead = 20)
        val s3 = item("Saga/Saga 003.cbz")
        val s4 = item("Saga/Saga 004.cbz")
        val rows = Recommender.recommend(listOf(s4, s2, s3, s1))
        assertEquals(listOf(s3.id), rows.row(RecRow.Kind.NEXT_IN_SERIES)!!.ids())
    }

    @Test fun `no propone siguiente si hay uno a medias en la serie`() {
        val rows = Recommender.recommend(
            listOf(
                item("Saga/Saga 001.cbz", progress = 1f),
                item("Saga/Saga 002.cbz", progress = 0.4f),
                item("Saga/Saga 003.cbz")
            )
        )
        assertNull(rows.row(RecRow.Kind.NEXT_IN_SERIES))
    }

    @Test fun `porque leiste propone la entrada de series con el mismo guionista`() {
        val seed = item("Saga/Saga 001.cbz", progress = 1f, writers = listOf("Brian K. Vaughan"))
        val y2 = item("Y The Last Man/Y The Last Man 002.cbz", added = 5, writers = listOf("Brian K. Vaughan"))
        val y1 = item("Y The Last Man/Y The Last Man 001.cbz", added = 5, writers = listOf("Brian K. Vaughan"))
        val other = item("Batman/Batman 001.cbz", writers = listOf("Tom King"))
        val rows = Recommender.recommend(listOf(seed, y2, y1, other))
        val because = rows.row(RecRow.Kind.BECAUSE_YOU_READ)!!
        assertEquals("Porque leíste «Saga»", because.title)
        assertEquals(listOf(y1.id), because.ids())
        assertEquals("De Brian K. Vaughan", because.picks.first().reason)
    }

    @Test fun `el guionista pesa mas que el genero`() {
        val seed = item("Saga/Saga 001.cbz", progress = 1f, writers = listOf("Vaughan"), genres = listOf("Ciencia ficción"))
        val byGenre = item("Descender/Descender 001.cbz", genres = listOf("ciencia ficcion"))
        val byWriter = item("Paper Girls/Paper Girls 001.cbz", writers = listOf("Vaughan"))
        val rows = Recommender.recommend(listOf(seed, byGenre, byWriter))
        assertEquals(listOf(byWriter.id, byGenre.id), rows.row(RecRow.Kind.BECAUSE_YOU_READ)!!.ids())
    }

    @Test fun `solo la editorial no basta`() {
        val seed = item("Saga/Saga 001.cbz", progress = 1f, genres = listOf("Drama")).copy(publisher = "Image")
        val sameHouse = item("Spawn/Spawn 001.cbz").copy(publisher = "Image")
        val rows = Recommender.recommend(listOf(seed, sameHouse))
        assertNull(rows.row(RecRow.Kind.BECAUSE_YOU_READ))
        assertNull(rows.row(RecRow.Kind.FOR_YOU))
    }

    @Test fun `para ti no repite lo de porque leiste`() {
        val seed = item("Saga/Saga 001.cbz", progress = 1f, lastRead = 50, writers = listOf("Vaughan"))
        val old = item("Watchmen/Watchmen 001.cbz", progress = 1f, lastRead = 10, writers = listOf("Alan Moore"))
        val older = item("V/V for Vendetta 001.cbz", progress = 1f, lastRead = 5, writers = listOf("Alan Moore"))
        val paper = item("Paper Girls/Paper Girls 001.cbz", writers = listOf("Vaughan"))
        val league = item("League/League 001.cbz", writers = listOf("Alan Moore"))
        val rows = Recommender.recommend(listOf(seed, old, older, paper, league))
        val all = rows.flatMap { it.ids() }
        assertEquals(all.size, all.toSet().size)
        assertTrue(league.id in all)
        assertTrue(paper.id in rows.row(RecRow.Kind.BECAUSE_YOU_READ)!!.ids())
    }

    @Test fun `sin etiquetas propone series sin empezar, favoritas primero`() {
        val a = item("A/Alpha 001.cbz", added = 30)
        val b = item("B/Beta 001.cbz", added = 20, favorite = true)
        val c = item("C/Gamma 001.cbz", added = 10)
        val rows = Recommender.recommend(listOf(a, b, c))
        assertEquals(listOf(b.id, a.id, c.id), rows.row(RecRow.Kind.UNSTARTED)!!.ids())
    }

    @Test fun `porque leiste no mezcla comics con ebooks`() {
        val seed = item("Saga/Saga 001.cbz", progress = 1f, writers = listOf("Neil Gaiman"))
        val novel = item("Libros/American Gods.epub", writers = listOf("Neil Gaiman"), ebook = true)
        val rows = Recommender.recommend(listOf(seed, novel))
        assertNull(rows.row(RecRow.Kind.BECAUSE_YOU_READ))
    }

    @Test fun `separa nombres de autores`() {
        assertEquals(
            listOf("Brian K. Vaughan", "Fiona Staples", "Steve Wands"),
            Recommender.splitNames("Brian K. Vaughan, Fiona Staples & Steve Wands")
        )
        assertEquals(listOf("Alan Moore", "Dave Gibbons"), Recommender.splitNames("Alan Moore y Dave Gibbons"))
        assertEquals(emptyList<String>(), Recommender.splitNames(null))
    }
}
