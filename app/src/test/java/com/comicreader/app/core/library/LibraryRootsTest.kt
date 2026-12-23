package com.comicreader.app.core.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryRootsTest {

    @Test
    fun `subfolders collapse into their parent folder`() {
        val roots = LibraryRoots.fromFiles(
            listOf(
                "/storage/emulated/0/Comics/Batman/Batman 01.cbz",
                "/storage/emulated/0/Comics/Batman/Batman 02.cbz",
                "/storage/emulated/0/Comics/Saga.cbr",
                "/storage/emulated/0/Comics/Spawn/Vol 1/Spawn 01.cbz",
                "/storage/1234-ABCD/Manga/One Piece 01.cbz"
            )
        )
        assertEquals(listOf("/storage/1234-ABCD/Manga", "/storage/emulated/0/Comics"), roots)
    }

    @Test
    fun `sibling folders stay separate`() {
        val roots = LibraryRoots.fromFiles(
            listOf("/sd/Comics/Batman/a.cbz", "/sd/Comics/Spawn/b.cbz")
        )
        assertEquals(listOf("/sd/Comics/Batman", "/sd/Comics/Spawn"), roots)
    }

    @Test
    fun `internal copies are ignored`() {
        val roots = LibraryRoots.fromFiles(
            listOf("/data/user/0/com.comicreader.app/files/library/x.cbz", "/sd/Download/y.cbz"),
            excludedPrefixes = listOf("/data/user/0/com.comicreader.app/files/library")
        )
        assertEquals(listOf("/sd/Download"), roots)
    }

    @Test
    fun `similar names are not nested`() {
        assertEquals(listOf("/sd/Comic", "/sd/Comics"), LibraryRoots.minimal(listOf("/sd/Comics", "/sd/Comic")))
        assertFalse(LibraryRoots.contains("/sd/Comic", "/sd/Comics/a.cbz"))
        assertTrue(LibraryRoots.contains("/sd/Comics/", "/sd/Comics/a.cbz"))
    }
}
