package io.github.sukantcodes.hachiandroid

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import javax.crypto.KeyGenerator

class EncryptedSecretStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private fun store(name: String = "s.json") = EncryptedSecretStore(tmp.root.resolve(name), AesGcmCipher { key })

    @Test fun roundTripDeleteAndMissing() {
        val s = store()
        assertNull(s.get("hachi", "a"))
        s.set("hachi", "a", "sk-secret-1")
        assertEquals("sk-secret-1", s.get("hachi", "a"))
        assertTrue(s.delete("hachi", "a"))
        assertFalse(s.delete("hachi", "a"))
        assertNull(s.get("hachi", "a"))
    }

    @Test fun plaintextNeverOnDisk() {
        val s = store()
        s.set("hachi", "a", "sk-PLAINTEXT-CANARY")
        assertFalse(tmp.root.resolve("s.json").readText().contains("sk-PLAINTEXT-CANARY"))
    }

    @Test fun persistsAcrossInstances() {
        store().set("hachi", "a", "v")
        assertEquals("v", store().get("hachi", "a"))
    }

    @Test fun ciphertextCannotBeSwappedBetweenEntries() {
        val s = store()
        s.set("hachi", "a", "value-a")
        s.set("hachi", "b", "value-b")
        val f = tmp.root.resolve("s.json")
        val o = org.json.JSONObject(f.readText())
        val ka = "hachi\u0000a"; val kb = "hachi\u0000b"
        val tmpA = o.getString(ka)
        o.put(ka, o.getString(kb)); o.put(kb, tmpA)
        f.writeText(o.toString())
        assertThrows(Exception::class.java) { s.get("hachi", "a") }
    }

    @Test fun corruptFileIsNeverOverwritten() {
        val f = tmp.root.resolve("s.json")
        f.writeText("{not json")
        val s = store()
        assertThrows(IllegalStateException::class.java) { s.set("hachi", "a", "v") }
        assertEquals("{not json", f.readText())
    }
}
