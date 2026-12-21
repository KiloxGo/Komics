package com.kiloxgo.komics

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class BookPagingTest {
    private fun book(id: String) = OnlineBook(id, id, null, "", "test")

    @Test fun skipsFilteredAndDuplicatePages() = runBlocking {
        val old = book("old")
        val next = book("new")
        val pages = listOf(listOf(book("blocked")), listOf(old), listOf(next))
        val result = nextBookPage(0, listOf(old), { books -> books.filter { it.id != "blocked" } }) {
            pages.getOrElse(it - 1) { emptyList() }
        }
        assertEquals(3, result.page)
        assertEquals(listOf(old, next), result.books)
        assertFalse(result.ended)
        assertTrue(nextBookPage(3, result.books, { it }) { emptyList() }.ended)
    }
    @Test fun stopsWhenSourceRepeatsItsLastPage() = runBlocking {
        val old = book("old")
        val result = nextBookPage(1, listOf(old), { it }) { listOf(old) }
        assertEquals(3, result.page)
        assertTrue(result.ended)
    }
}
