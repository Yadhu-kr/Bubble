package com.manglish.app.data.cache

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.atomic.AtomicLong

/**
 * Thread-safe bounded LRU translation cache persisted atomically to app cache storage.
 */
class TranslationCacheStore(
    private val cacheFile: File,
    private val maxEntries: Int = 300
) {
    private val lock = Any()
    private val entries = object : LinkedHashMap<String, String>(128, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean {
            return size > maxEntries
        }
    }
    private val hits = AtomicLong(0L)
    private val misses = AtomicLong(0L)
    private var loaded = false

    companion object {
        private const val CACHE_FILE_NAME = "translation_cache_v1.json"

        @Volatile
        private var instance: TranslationCacheStore? = null

        fun shared(context: Context): TranslationCacheStore {
            return instance ?: synchronized(this) {
                instance ?: TranslationCacheStore(
                    cacheFile = File(context.applicationContext.cacheDir, CACHE_FILE_NAME)
                ).also {
                    it.loadFromDisk()
                    instance = it
                }
            }
        }
    }

    fun get(key: String): String? {
        val value = synchronized(lock) { entries[key] }
        if (value != null) hits.incrementAndGet() else misses.incrementAndGet()
        return value
    }

    fun put(key: String, value: String) {
        if (key.isBlank() || value.isBlank()) return
        synchronized(lock) {
            entries[key] = value
        }
    }

    fun size(): Int = synchronized(lock) { entries.size }
    fun hitCount(): Long = hits.get()
    fun missCount(): Long = misses.get()

    fun clear() {
        synchronized(lock) {
            entries.clear()
            hits.set(0L)
            misses.set(0L)
            try {
                if (cacheFile.exists()) cacheFile.delete()
            } catch (_: Exception) {}
        }
    }

    fun loadFromDisk() {
        synchronized(lock) {
            if (loaded) return
            loaded = true
            if (!cacheFile.exists()) return
            try {
                val raw = cacheFile.readText(Charsets.UTF_8)
                val arr = JSONArray(raw)
                entries.clear()
                val start = (arr.length() - maxEntries).coerceAtLeast(0)
                for (i in start until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val k = obj.optString("k", "")
                    val v = obj.optString("v", "")
                    if (k.isNotBlank() && v.isNotBlank()) {
                        entries[k] = v
                    }
                }
            } catch (_: Exception) {
                entries.clear()
            }
        }
    }

    fun saveToDisk() {
        val snapshot: List<Pair<String, String>> = synchronized(lock) {
            entries.entries.map { it.key to it.value }
        }
        try {
            val parent = cacheFile.parentFile
            if (parent != null && !parent.exists()) parent.mkdirs()
            val arr = JSONArray()
            for ((k, v) in snapshot) {
                arr.put(JSONObject().apply {
                    put("k", k)
                    put("v", v)
                })
            }
            val tmp = File(cacheFile.parentFile, "${cacheFile.name}.tmp")
            tmp.writeText(arr.toString(), Charsets.UTF_8)
            if (!tmp.renameTo(cacheFile)) {
                cacheFile.writeText(arr.toString(), Charsets.UTF_8)
                tmp.delete()
            }
        } catch (_: Exception) {}
    }
}
