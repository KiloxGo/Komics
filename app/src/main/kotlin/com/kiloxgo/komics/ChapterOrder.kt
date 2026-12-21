package com.kiloxgo.komics

/** Source adapters return newest-first; within each group reading order is oldest-first. */
internal object ChapterOrder {
    private val number = Regex("""(?:第\s*)?(\d+(?:\.\d+)*)\s*[话話回卷章集]""")
    private fun parts(title: String): List<Int>? {
        val value = number.find(title)?.groupValues?.get(1) ?: return null
        return value.split('.').map { it.toIntOrNull() ?: return null }
    }

    private fun compare(a: List<Int>, b: List<Int>): Int {
        for (index in 0 until maxOf(a.size, b.size)) {
            val order = (a.getOrNull(index) ?: 0).compareTo(b.getOrNull(index) ?: 0)
            if (order != 0) return order
        }
        return 0
    }

    /** Keep the source's unnumbered chapters in place; never mix volumes with individual chapters. */
    fun fromManhuagui(chapters: List<OnlineChapter>): List<OnlineChapter> {
        val groups = chapters.distinctBy(OnlineChapter::id).groupBy(OnlineChapter::group).values
            .sortedBy { group -> if (group.first().group in setOf("单话", "單話", "连载", "連載", "正篇")) 0 else 1 }
        return groups.flatMap { group ->
            val ascending = group.asReversed()
            val numbered = ascending.filter { parts(it.title) != null }
                .sortedWith { a, b -> compare(parts(a.title)!!, parts(b.title)!!) }.iterator()
            ascending.map { if (parts(it.title) != null) numbered.next() else it }
        }.asReversed()
    }

    fun display(chapters: List<OnlineChapter>, newestFirst: Boolean = false): List<OnlineChapter> =
        chapters.asReversed().groupBy(OnlineChapter::group).values.flatMap { group ->
            if (newestFirst) group.asReversed() else group
        }

    fun neighbours(chapters: List<OnlineChapter>, current: OnlineChapter): Pair<OnlineChapter?, OnlineChapter?> {
        val group = chapters.filter { it.group == current.group }
        val index = group.indexOfFirst { it.id == current.id }
        return if (index < 0) null to null else group.getOrNull(index - 1) to group.getOrNull(index + 1)
    }
}
