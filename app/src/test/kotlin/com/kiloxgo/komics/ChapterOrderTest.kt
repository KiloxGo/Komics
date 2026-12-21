package com.kiloxgo.komics

import org.junit.Assert.*
import org.junit.Test

class ChapterOrderTest {
    @Test fun sortsNumericPartsWithoutMixingGroups() {
        val raw = listOf(
            OnlineChapter("1", "第10.10话", "单话"),
            OnlineChapter("2", "第2话", "单话"),
            OnlineChapter("3", "第10.2话", "单话"),
            OnlineChapter("4", "第10话", "单话"),
            OnlineChapter("5", "第1卷", "单行本"),
        )
        val normalized = ChapterOrder.fromManhuagui(raw)
        assertEquals(listOf("2", "4", "3", "1", "5"), ChapterOrder.display(normalized).map { it.id })
        assertEquals(listOf("1", "3", "4", "2", "5"), ChapterOrder.display(normalized, true).map { it.id })
        assertEquals("3", ChapterOrder.neighbours(normalized, raw[3]).first?.id)
        assertNull(ChapterOrder.neighbours(normalized, raw[0]).first)
    }

    @Test fun unnumberedChaptersRetainTheirPosition() {
        val raw = listOf(OnlineChapter("1", "第2话", ""), OnlineChapter("2", "番外", ""),
            OnlineChapter("3", "第1话", ""))
        assertEquals(listOf("3", "2", "1"), ChapterOrder.display(ChapterOrder.fromManhuagui(raw)).map { it.id })
    }
}
