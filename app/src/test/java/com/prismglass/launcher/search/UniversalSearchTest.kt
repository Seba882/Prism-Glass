package com.prismglass.launcher.search

import org.junit.Assert.*
import org.junit.Test
import com.prismglass.launcher.ha.HaConnection
import com.prismglass.launcher.ha.HaSettings

/** Entity names and addresses are synthetic test data. */
class UniversalSearchTest {
    @Test fun calculatorHandlesPolishDecimalsPrecedenceAndParentheses() {
        assertEquals(90.0, Calculator.evaluate("12*7,5")!!, 1e-9)
        assertEquals(14.0, Calculator.evaluate("2+3×4")!!, 1e-9)
        assertEquals(20.0, Calculator.evaluate("(2+3)*4")!!, 1e-9)
        assertEquals(1024.0, Calculator.evaluate("2^10")!!, 1e-9)
        assertEquals(-1.0, Calculator.evaluate("-3+2")!!, 1e-9)
        assertEquals("1 234,5", Calculator.format(1234.5).map { if (it.isWhitespace() || it == '\u00A0' || it == '\u202F') ' ' else it }.joinToString(""))
    }
    @Test fun calculatorIgnoresPlainTextAndBrokenInput() {
        assertNull(Calculator.evaluate("teams"))
        assertNull(Calculator.evaluate("2024"))
        assertNull(Calculator.evaluate("2+"))
        assertNull(Calculator.evaluate("1/0"))
        assertNull(Calculator.evaluate("(1+2"))
    }
    @Test fun settingsShortcutsMatchKeywordsWithoutDiacritics() {
        assertEquals("Wi-Fi", SettingsShortcuts.matching("wifi").first().label)
        assertTrue(SettingsShortcuts.matching("jasnosc").any { it.label == "Wyświetlacz" })
        assertTrue(SettingsShortcuts.matching("").isEmpty())
    }
    @Test fun haStatesParseMatchAndBuildServiceCalls() {
        val body = """[{"entity_id":"light.salon","state":"on","attributes":{"friendly_name":"Światło salon"}},
            {"entity_id":"sensor.temp_salon","state":"21.5","attributes":{}},{"bad":1}]"""
        val entities = HaEntities.parse(body)
        assertEquals(2, entities.size)
        val hits = HaEntities.matching(entities, "salon")
        assertEquals("light.salon", hits.first().id)
        val settings = HaSettings(localUrl = "http://192.168.1.10:8123")
        assertEquals("http://192.168.1.10:8123/api/services/light/toggle", HaEntities.serviceUrl(settings, hits.first()).toString())
        assertNull(HaEntities.serviceUrl(settings, entities.last()))
        assertEquals("""{"entity_id":"light.salon"}""", HaEntities.serviceBody(hits.first()))
        assertEquals("turn_on", HaEntity("scene.wieczor", "Wieczór", "x").service)
        val auto = settings.copy(remoteUrl = "https://ha.example.com", connection = HaConnection.AUTO,
            homeWifiNetworks = setOf("my-home"))
        assertEquals("http://192.168.1.10:8123/api/states", HaEntities.statesUrl(auto, "my-home").toString())
        assertEquals("https://ha.example.com/api/services/light/toggle", HaEntities.serviceUrl(auto, hits.first()).toString())
    }
}
