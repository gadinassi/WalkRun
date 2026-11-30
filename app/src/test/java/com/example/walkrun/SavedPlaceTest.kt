package com.example.walkrun

import com.example.walkrun.data.SavedPlace
import com.example.walkrun.tracking.LatLon
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SavedPlaceTest {
    @Test fun roundTrip() {
        val p = SavedPlace(LatLon(32.0853, 34.781768), "הרצל 5|תל אביב")
        val back = SavedPlace.decode(p.encode())!!
        assertEquals(32.0853, back.point.lat, 1e-6)
        assertEquals(34.781768, back.point.lon, 1e-6)
        assertEquals("הרצל 5 תל אביב", back.label)
    }

    @Test fun badText() {
        assertNull(SavedPlace.decode(null))
        assertNull(SavedPlace.decode(""))
        assertNull(SavedPlace.decode("abc|x"))
    }
}
