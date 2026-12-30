package com.manglish.app.data

import com.manglish.app.data.security.KeyCipher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.crypto.KeyGenerator

class KeyCipherTest {

    private fun testKey() = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    @Test
    fun `encrypt and decrypt round-trip produces original plaintext with prefix`() {
        val cipher = KeyCipher(keyOverride = testKey())
        val secret = "sk-test-secret-value-12345"

        val encrypted = cipher.encrypt(secret)
        assertTrue(encrypted.startsWith(KeyCipher.PREFIX))
        assertFalse(encrypted.contains(secret))
        assertEquals(secret, cipher.decrypt(encrypted))
    }

    @Test
    fun `decrypt returns legacy plaintext unchanged for seamless migration`() {
        val cipher = KeyCipher(keyOverride = testKey())
        assertEquals("legacy_plain_key", cipher.decrypt("legacy_plain_key"))
        assertEquals("", cipher.decrypt(""))
        assertEquals("", cipher.encrypt("   "))
    }

    @Test
    fun `encrypt is idempotent when value is already encrypted`() {
        val cipher = KeyCipher(keyOverride = testKey())
        val once = cipher.encrypt("my-key")
        val twice = cipher.encrypt(once)
        assertEquals(once, twice)
        assertEquals("my-key", cipher.decrypt(twice))
    }

    @Test
    fun `decrypt fails closed when encrypted with a different key`() {
        val c1 = KeyCipher(keyOverride = testKey())
        val c2 = KeyCipher(keyOverride = testKey())
        val encrypted = c1.encrypt("secret")
        assertEquals("", c2.decrypt(encrypted))
    }
}
