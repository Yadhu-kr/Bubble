package com.manglish.app.data

import com.manglish.app.data.cache.TranslationCacheStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class TranslationCacheStoreTest {

    @Test
    fun `save and reload persists entries across store instances and tracks hits and misses`() {
        val tmp = File.createTempFile("bubble_cache_test_", ".json")
        try {
            val s1 = TranslationCacheStore(cacheFile = tmp, maxEntries = 3)
            s1.put("k1", "v1")
            s1.put("k2", "v2")
            s1.saveToDisk()

            val s2 = TranslationCacheStore(cacheFile = tmp, maxEntries = 3)
            s2.loadFromDisk()
            assertEquals(2, s2.size())
            assertEquals("v1", s2.get("k1"))
            assertNull(s2.get("missing"))
            assertEquals(1L, s2.hitCount())
            assertEquals(1L, s2.missCount())

            // LRU eviction when maxEntries exceeded (k1 was touched above so k2 evicts first)
            s2.put("k3", "v3")
            s2.put("k4", "v4")
            assertEquals(3, s2.size())
            assertNull(s2.get("k2"))
            assertEquals("v1", s2.get("k1"))
            assertEquals("v4", s2.get("k4"))

            s2.clear()
            assertEquals(0, s2.size())
            assertNull(s2.get("k1"))
        } finally {
            tmp.delete()
        }
    }
}
