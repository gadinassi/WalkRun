package com.example.walkrun

import com.example.walkrun.update.AppUpdate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateTest {
    private val apk = "https://github.com/gadinassi/WalkRun/releases/download/v1.2/WalkRun-1.2.apk"
    private fun release(tag: String, vararg urls: String) =
        """{"tag_name":"$tag","assets":[${urls.joinToString(",") { """{"browser_download_url":"$it"}""" }}]}"""

    @Test
    fun versionsAreComparedByNumbers() {
        assertTrue(AppUpdate.isNewer("1.10", "1.9"))
        assertTrue(AppUpdate.isNewer("2.0", "1.9.5"))
        assertTrue(AppUpdate.isNewer("1.1.1", "1.1"))
        assertFalse(AppUpdate.isNewer("1.1", "1.1"))
        assertFalse(AppUpdate.isNewer("1.1.0", "1.1"))
        assertFalse(AppUpdate.isNewer("1.0", "1.1"))
        assertFalse(AppUpdate.isNewer("", "1.1"))
        assertFalse(AppUpdate.isNewer("nightly", "1.1"))
    }

    @Test
    fun aNewerReleaseGivesItsApkLink() {
        val v = AppUpdate.parse(release("v1.2", "https://github.com/gadinassi/WalkRun/releases/download/v1.2/notes.txt", apk), "1.1")!!
        assertEquals("1.2", v.name)
        assertEquals(apk, v.url)
    }

    @Test
    fun theInstalledVersionIsNotOffered() {
        assertNull(AppUpdate.parse(release("v1.2", apk), "1.2"))
        assertNull(AppUpdate.parse(release("v1.2", apk), "1.3"))
    }

    @Test
    fun aLinkToAnotherPlaceIsNotUsed() {
        val page = "https://github.com/gadinassi/WalkRun/releases/latest"
        assertEquals(page, AppUpdate.parse(release("v1.2", "https://example.com/WalkRun.apk"), "1.1")!!.url)
        assertEquals(page, AppUpdate.parse("""{"tag_name":"v1.2"}""", "1.1")!!.url)
    }
}
