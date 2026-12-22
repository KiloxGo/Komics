package com.kiloxgo.komics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ManhuaguiImageUrlTest {
    @Test fun preservesEscapesInFileNamesAndEncodesRawDirectories() {
        val url = Manhuagui.imageUrl("eu", "/ps1/第01话/", "00005-00006%20%E6%8B%B7%E8%B4%9D.jpg.webp",
            "e=123&m=sample%2Bvalue%3D")

        assertEquals("eu.hamreus.com", url.host)
        assertEquals("/ps1/%E7%AC%AC01%E8%AF%9D/00005-00006%20%E6%8B%B7%E8%B4%9D.jpg.webp", url.encodedPath)
        assertEquals("e=123&m=sample%2Bvalue%3D", url.encodedQuery)
    }

    @Test fun preservesEscapesInDirectoriesAndEncodesRawFileNames() {
        val url = Manhuagui.imageUrl("i", "/ps1/%E7%AC%AC01%E8%AF%9D/", "001 #拷贝.webp", null)

        assertEquals("/ps1/%E7%AC%AC01%E8%AF%9D/001%20%23%E6%8B%B7%E8%B4%9D.webp", url.encodedPath)
        assertNull(url.encodedQuery)
    }
}
