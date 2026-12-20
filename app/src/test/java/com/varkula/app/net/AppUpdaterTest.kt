package com.varkula.app.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdaterTest {

    @Test
    fun comparesVersionsNumerically() {
        assertTrue(isNewerVersion("0.2.0", "0.1.9"))
        assertTrue(isNewerVersion("v1.0", "0.9.9"))
        assertTrue(isNewerVersion("0.1.10", "0.1.9"))
        assertFalse(isNewerVersion("0.1.0", "0.1.0"))
        assertFalse(isNewerVersion("0.1.0", "0.2.0"))
    }

    @Test
    fun parsesReleaseWithApkAsset() {
        val json = """
            {"tag_name":"v0.2.0","body":"- Память\n- Меню","assets":[
              {"name":"notes.txt","browser_download_url":"https://x/notes.txt"},
              {"name":"varkula-release.apk","browser_download_url":"https://x/a.apk"}]}
        """.trimIndent()
        val r = parseRelease(json)!!
        assertEquals("0.2.0", r.version)
        assertEquals("- Память\n- Меню", r.notes)
        assertEquals("https://x/a.apk", r.apkUrl)
    }

    @Test
    fun releaseWithoutApkIsIgnored() {
        assertNull(parseRelease("""{"tag_name":"v0.2.0","assets":[]}"""))
    }
}
