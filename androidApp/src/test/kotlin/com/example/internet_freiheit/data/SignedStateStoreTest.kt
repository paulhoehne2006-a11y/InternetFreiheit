package com.example.internet_freiheit.data

import com.example.internet_freiheit.data.security.SignedKey
import com.example.internet_freiheit.data.security.SignedStateStorage
import com.example.internet_freiheit.data.security.SignedStateStore
import com.example.internet_freiheit.data.security.StateSigner
import com.example.internet_freiheit.data.security.StateValueKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyStoreException
import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

class SignedStateStoreTest {
    private val count = SignedKey("count", StateValueKind.INT)
    private val name = SignedKey("name", StateValueKind.STRING)
    private val resetFlag = SignedKey("reset", StateValueKind.BOOLEAN)
    private val keys = listOf(count, name, resetFlag)

    /** Behaves like SharedPreferences: one atomic edit per write. */
    private class MemoryStorage : SignedStateStorage {
        val entries = LinkedHashMap<String, Any?>()

        override fun readAll(): Map<String, Any?> = LinkedHashMap(entries)

        override fun write(
            keys: Collection<String>,
            values: Map<String, Any?>,
            signatureKey: String,
            signature: String,
            clearOthers: Boolean,
            commit: Boolean,
        ) {
            if (clearOthers) entries.clear()
            for (key in keys) {
                val value = values[key]
                if (value == null) entries.remove(key) else entries[key] = value
            }
            entries[signatureKey] = signature
        }
    }

    /** A real HMAC whose key, like a Keystore key, only exists after the first signature. */
    private class FakeSigner : StateSigner {
        private val secret = SecretKeySpec(ByteArray(32) { it.toByte() }, "HmacSHA256")
        var keyExists = false
        var signFailure: Exception? = null
        var keyStoreFailure: Exception? = null

        override fun hasKey(): Boolean {
            keyStoreFailure?.let { throw it }
            return keyExists
        }

        override fun sign(payload: ByteArray): ByteArray {
            signFailure?.let { throw it }
            keyExists = true
            return mac(payload)
        }

        override fun verify(payload: ByteArray, signature: ByteArray): Boolean {
            keyStoreFailure?.let { throw it }
            return keyExists && MessageDigest.isEqual(mac(payload), signature)
        }

        private fun mac(payload: ByteArray): ByteArray = Mac.getInstance("HmacSHA256").apply { init(secret) }.doFinal(payload)
    }

    private fun open(storage: MemoryStorage, signer: FakeSigner) = SignedStateStore(
        storage = storage,
        signer = signer,
        keys = keys,
        signatureKey = "sig",
        payload = { state -> keys.joinToString("\n") { "${it.name}=${state[it.name]}" }.toByteArray() },
        onTampered = { mapOf(resetFlag.name to true) },
    )

    private fun signedStorageWithCount(signer: FakeSigner, value: Int): MemoryStorage {
        val storage = MemoryStorage()
        open(storage, signer).edit(commit = true) { put(count.name, value) }
        return storage
    }

    @Test
    fun aFreshInstallSignsItsFirstValuesAndReadsThemBackAfterARestart() {
        val signer = FakeSigner()
        val storage = signedStorageWithCount(signer, 7)

        assertNotNull(storage.entries["sig"])
        val restarted = open(storage, signer)
        assertEquals(7, restarted.snapshot()[count.name])
        assertTrue(restarted.isVerified)
        assertNull(restarted.snapshot()[resetFlag.name])
    }

    @Test
    fun valuesChangedBehindItsBackAreDetectedAndReplaced() {
        val signer = FakeSigner()
        val storage = signedStorageWithCount(signer, 7)
        storage.entries[count.name] = 99

        val restarted = open(storage, signer)

        assertNull(restarted.snapshot()[count.name])
        assertEquals(true, restarted.snapshot()[resetFlag.name])
        // The replacement is signed: the next start trusts it again.
        assertEquals(true, open(storage, signer).snapshot()[resetFlag.name])
        assertTrue(open(storage, signer).isVerified)
    }

    @Test
    fun aFailedSignatureNeverLeavesNewValuesWithTheOldSignatureOnDisk() {
        val signer = FakeSigner()
        val storage = signedStorageWithCount(signer, 1)
        val store = open(storage, signer)

        signer.signFailure = KeyStoreException("keystore busy")
        store.edit { put(count.name, 2) }

        assertEquals(2, store.snapshot()[count.name])
        assertEquals(1, storage.entries[count.name])
        // A restart now sees the old, still consistent state: no false tampering alarm.
        signer.signFailure = null
        val afterRestart = open(storage, signer).snapshot()
        assertEquals(1, afterRestart[count.name])
        assertNull(afterRestart[resetFlag.name])

        // The next successful write also persists the held-back change.
        store.edit { put(name.name, "x") }
        val restarted = open(storage, signer)
        assertEquals(2, restarted.snapshot()[count.name])
        assertEquals("x", restarted.snapshot()[name.name])
        assertNull(restarted.snapshot()[resetFlag.name])
    }

    @Test
    fun anUnavailableKeyStoreAtStartIsNotMistakenForTampering() {
        val signer = FakeSigner()
        val storage = signedStorageWithCount(signer, 1)
        val diskBefore = LinkedHashMap(storage.entries)

        signer.keyStoreFailure = KeyStoreException("keystore not ready")
        val store = open(storage, signer)

        assertEquals(1, store.snapshot()[count.name])
        assertFalse(store.isVerified)
        assertNull(store.snapshot()[resetFlag.name])
        store.edit { put(count.name, 3) }
        assertEquals(3, store.snapshot()[count.name])
        assertEquals(diskBefore, storage.entries)

        // Once the key store answers again, the state is verified and the held-back change saved.
        signer.keyStoreFailure = null
        assertEquals(3, store.snapshot()[count.name])
        assertTrue(store.isVerified)
        assertEquals(3, open(storage, signer).snapshot()[count.name])
    }

    @Test
    fun unsignedValuesFromBeforeSigningExistedAreKeptAndSigned() {
        val signer = FakeSigner()
        val storage = MemoryStorage().apply { entries[count.name] = 5 }

        assertEquals(5, open(storage, signer).snapshot()[count.name])

        assertNotNull(storage.entries["sig"])
        val restarted = open(storage, signer)
        assertEquals(5, restarted.snapshot()[count.name])
        assertNull(restarted.snapshot()[resetFlag.name])
    }

    @Test
    fun aValueOfTheWrongTypeCountsAsTampering() {
        val signer = FakeSigner()
        val storage = signedStorageWithCount(signer, 1)
        storage.entries[count.name] = "one"

        val restarted = open(storage, signer)

        assertNull(restarted.snapshot()[count.name])
        assertEquals(true, restarted.snapshot()[resetFlag.name])
    }

    @Test
    fun aRemovedSignatureWhileTheKeyExistsCountsAsTampering() {
        val signer = FakeSigner()
        val storage = signedStorageWithCount(signer, 1)
        storage.entries.remove("sig")

        val restarted = open(storage, signer)

        assertNull(restarted.snapshot()[count.name])
        assertEquals(true, restarted.snapshot()[resetFlag.name])
    }
}
