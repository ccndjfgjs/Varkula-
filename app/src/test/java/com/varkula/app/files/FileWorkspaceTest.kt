package com.varkula.app.files

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FileWorkspaceTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun writeReadListDelete() {
        val fs = FileWorkspace(tmp.root)
        fs.write("site/index.html", "<h1>x</h1>")
        assertEquals("<h1>x</h1>", fs.read("site/index.html"))
        assertEquals(listOf("site/index.html"), fs.list(""))
        assertTrue(fs.delete("site/index.html"))
        assertNull(fs.read("site/index.html"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun pathOutsideWorkspaceIsRejected() {
        FileWorkspace(tmp.root).read("../secret.txt")
    }
}
