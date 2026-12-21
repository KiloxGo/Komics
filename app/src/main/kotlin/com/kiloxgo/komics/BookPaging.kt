package com.kiloxgo.komics

internal data class BookPage(val page: Int, val books: List<OnlineBook>, val ended: Boolean)

/** An empty filtered page is not the end of the source's pagination. */
internal suspend fun nextBookPage(
    after: Int, books: List<OnlineBook>, visible: (List<OnlineBook>) -> List<OnlineBook>,
    load: suspend (Int) -> List<OnlineBook>,
): BookPage {
    var page = after
    var previous: List<String>? = null
    while (true) {
        val found = load(++page)
        val keys = found.map(OnlineBook::key)
        if (keys.isEmpty() || keys == previous) return BookPage(page, books, true)
        previous = keys
        val merged = (books + visible(found)).distinctBy(OnlineBook::key)
        if (merged.size > books.size) return BookPage(page, merged, false)
    }
}
