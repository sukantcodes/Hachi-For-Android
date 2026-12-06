package io.github.sukantcodes.hachiandroid

import org.json.JSONObject
import java.io.File
import java.util.Base64

/** Name -> encrypted value, persisted in one JSON file inside app-private storage. Values never touch disk in plaintext. */
class EncryptedSecretStore(private val file: File, private val cipher: SecretCipher) {
    private val lock = Any()

    private fun entryKey(service: String, username: String) = "$service\u0000$username"

    /** Throws on a corrupt file instead of returning empty, so a later write cannot silently destroy stored secrets. */
    private fun load(): JSONObject {
        if (!file.exists()) return JSONObject()
        return try {
            JSONObject(file.readText(Charsets.UTF_8))
        } catch (e: Exception) {
            throw IllegalStateException("secret store is corrupt; refusing to overwrite", e)
        }
    }

    private fun save(obj: JSONObject) {
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(obj.toString(), Charsets.UTF_8)
        if (!tmp.renameTo(file)) {
            tmp.delete()
            throw IllegalStateException("could not atomically replace secret store")
        }
    }

    fun get(service: String, username: String): String? = synchronized(lock) {
        val k = entryKey(service, username)
        val b64 = load().optString(k, "").ifEmpty { return null }
        String(cipher.decrypt(Base64.getDecoder().decode(b64), k.toByteArray()), Charsets.UTF_8)
    }

    fun set(service: String, username: String, value: String) = synchronized(lock) {
        val k = entryKey(service, username)
        val obj = load()
        val blob = cipher.encrypt(value.toByteArray(Charsets.UTF_8), k.toByteArray())
        obj.put(k, Base64.getEncoder().encodeToString(blob))
        save(obj)
    }

    fun delete(service: String, username: String): Boolean = synchronized(lock) {
        val k = entryKey(service, username)
        val obj = load()
        if (!obj.has(k)) return false
        obj.remove(k)
        save(obj)
        true
    }
}
