package com.example.walkrun

import com.example.walkrun.data.Turn
import com.example.walkrun.util.Lang
import com.example.walkrun.util.t
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LangTest {
    @After fun back() = Lang.force(Lang.AUTO)

    @Test fun switches() {
        Lang.force(Lang.EN)
        assertEquals("Run", t("ריצה", "Run"))
        assertEquals("Turn right", Turn(0.0, 90.0).speech)
        Lang.force(Lang.HE)
        assertEquals("ריצה", t("ריצה", "Run"))
        assertEquals("פונים ימינה", Turn(0.0, 90.0).speech)
    }

    @Test fun autoFollowsLocale() {
        Lang.force(Lang.AUTO)
        assertTrue(Lang.isHebrew) // The test JVM runs in Hebrew (see build.gradle.kts).
    }
}
