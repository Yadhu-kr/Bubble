package com.manglish.app.engine

import com.manglish.app.data.preferences.Provider
import com.manglish.app.data.preferences.UserPreferences
import com.manglish.app.data.preferences.UserPreferencesRepository
import com.manglish.app.domain.engine.ApiKeyPool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class ApiKeyPoolTest {

    @Test
    fun `pickNextKey rotates sequentially away from rate-limited and auth-failed keys`() {
        var now = 1_000L
        val pool = ApiKeyPool(clockMs = { now }, random = Random(42))
        val keys = listOf("key-1", "key-2", "key-3")

        val first = pool.pickNextKey(keys)
        assertEquals("key-1", first)

        pool.recordFailure("key-1", "Gemini API Error (429): RESOURCE_EXHAUSTED")
        val after429 = pool.pickNextKey(keys, tried = setOf("key-1"))
        assertEquals("key-2", after429)

        pool.recordFailure("key-2", "Gemini API Error (403): API_KEY_INVALID")
        val after403 = pool.pickNextKey(keys, tried = setOf("key-1", "key-2"))
        assertEquals("key-3", after403)

        pool.markSuccess("key-3")
        // Preferred healthy key stays active on subsequent calls
        assertEquals("key-3", pool.pickNextKey(keys))

        // After rate-limit expires (60s), key-1 is eligible again while key-2 stays on auth cooldown (300s)
        now += 61_000L
        val nextWithoutKey3 = pool.pickNextKey(keys, tried = setOf("key-3"))
        assertEquals("key-1", nextWithoutKey3)
    }

    @Test
    fun `pickRandomUntried excludes tried keys and returns null when exhausted`() {
        val pool = ApiKeyPool(random = Random(7))
        val keys = listOf("key-1", "key-2", "key-3")

        val chosen = pool.pickRandomUntried(keys, tried = setOf("key-1"))
        assertTrue(chosen == "key-2" || chosen == "key-3")
        assertFalse(chosen == "key-1")

        assertNull(pool.pickRandomUntried(keys, tried = keys.toSet()))
    }

    @Test
    fun `parseKeyList and serializeKeyList trim, deduplicate, and drop blanks`() {
        val serialized = UserPreferencesRepository.serializeKeyList(
            listOf("  keyA  ", "", "keyB", "keyA", "   ", "keyC")
        )
        val parsed = UserPreferencesRepository.parseKeyList(serialized)
        assertEquals(listOf("keyA", "keyB", "keyC"), parsed)
        assertEquals(emptyList<String>(), UserPreferencesRepository.parseKeyList("not-json"))
    }

    @Test
    fun `UserPreferences activeKeys helpers merge legacy single key with multi-key lists`() {
        val prefs = UserPreferences(
            selectedProvider = Provider.GEMINI,
            customApiKey = "gem-legacy",
            geminiApiKeys = listOf("gem-1", "gem-2"),
            groqApiKey = "groq-legacy",
            groqApiKeys = emptyList()
        )
        assertEquals(listOf("gem-1", "gem-2", "gem-legacy"), prefs.activeGeminiKeys())
        assertEquals(listOf("groq-legacy"), prefs.activeGroqKeys())
        assertEquals(listOf("gem-1", "gem-2", "gem-legacy"), prefs.activeKeysForSelectedProvider())
        assertEquals(Provider.GROQ, prefs.secondaryProvider())
        assertEquals(listOf("groq-legacy"), prefs.activeKeysForSecondaryProvider())
    }

    @Test
    fun `getHealthSummary accurately counts healthy and cooling keys`() {
        var now = 10_000L
        val pool = ApiKeyPool(clockMs = { now })
        val keys = listOf("a", "b", "c")
        pool.recordFailure("b", "429 quota exceeded")
        val h1 = pool.getHealthSummary(keys)
        assertEquals(3, h1.total)
        assertEquals(2, h1.healthy)
        assertEquals(1, h1.coolingDown)

        now += 61_000L
        val h2 = pool.getHealthSummary(keys)
        assertEquals(3, h2.healthy)
        assertEquals(0, h2.coolingDown)
    }
}
