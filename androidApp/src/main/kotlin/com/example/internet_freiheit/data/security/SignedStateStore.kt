package com.example.internet_freiheit.data.security

import java.util.Base64

/** Types a [SignedStateStore] keeps. */
enum class StateValueKind { BOOLEAN, INT, LONG, STRING }

/** One protected entry of a [SignedStateStore]. */
data class SignedKey(val name: String, val kind: StateValueKind)

/** Raw persistence behind a [SignedStateStore]: SharedPreferences in the app, a map in tests. */
interface SignedStateStorage {
    /** Every stored entry, the signature included. */
    fun readAll(): Map<String, Any?>

    /**
     * Stores [values] for [keys] (null removes an entry) together with [signature] in one atomic
     * edit. [clearOthers] first removes everything else that is stored.
     */
    fun write(
        keys: Collection<String>,
        values: Map<String, Any?>,
        signatureKey: String,
        signature: String,
        clearOthers: Boolean,
        commit: Boolean,
    )
}

/**
 * Signs with a device-bound key. [hasKey] and [verify] throw only while the key store is
 * temporarily unavailable; a key that can never verify again makes [verify] return false.
 */
interface StateSigner {
    fun hasKey(): Boolean

    fun sign(payload: ByteArray): ByteArray

    fun verify(payload: ByteArray, signature: ByteArray): Boolean
}

/**
 * Key-value state whose stored values are always covered by a valid signature, so values edited
 * outside the app (rooted device) are noticed: they are replaced by [onTampered] and the store
 * trusts itself again from there.
 *
 * Two kinds of failure are never taken for tampering:
 * - A failed signature does not write anything. Changes are kept in memory and saved with the next
 *   successful signature, so the stored values and their signature always belong together.
 * - While the key store cannot be asked (an exception, not a wrong signature), the stored values are
 *   used unverified ([isVerified] is false, callers may fail closed) and changes are held back. Every
 *   access asks again.
 *
 * Values stored before signing existed (no key and no signature yet) are taken over and signed.
 * Thread-safe.
 */
class SignedStateStore(
    private val storage: SignedStateStorage,
    private val signer: StateSigner,
    private val keys: List<SignedKey>,
    private val signatureKey: String,
    /** The signed bytes of a state; null if the state can never be valid. */
    private val payload: (Map<String, Any?>) -> ByteArray?,
    /** Replacement for state that was changed behind the app's back. */
    private val onTampered: () -> Map<String, Any?>,
    private val log: (message: String, error: Throwable?) -> Unit = { _, _ -> },
) {
    private enum class Status { UNCHECKED, VERIFIED, UNVERIFIABLE }

    private val lock = Any()
    private val keyKinds = keys.associate { it.name to it.kind }
    private var status = Status.UNCHECKED
    private var persisted: Map<String, Any?> = emptyMap()
    private val pending = LinkedHashMap<String, Any?>()
    private var needsSignature = false
    private var clearOthersOnNextWrite = false

    /** False while the stored values could not be checked against their signature yet. */
    val isVerified: Boolean
        get() = synchronized(lock) {
            ensureChecked()
            status == Status.VERIFIED
        }

    /** All protected values, including changes not saved yet; absent entries are null. */
    fun snapshot(): Map<String, Any?> = synchronized(lock) {
        ensureChecked()
        current()
    }

    /** Applies [mutate] to the current values and saves them signed (or holds them back, see class docs). */
    fun edit(commit: Boolean = false, mutate: MutableMap<String, Any?>.() -> Unit) = synchronized(lock) {
        ensureChecked()
        val before = current()
        val after = HashMap(before).apply(mutate)
        require(after.keys.all { it in keyKinds }) { "Unknown keys: ${after.keys - keyKinds.keys}" }
        for (key in keys) {
            val value = after[key.name]
            require(value == null || value.isOfKind(key.kind)) { "Wrong type for ${key.name}: $value" }
            if (value != before[key.name]) pending[key.name] = value
        }
        save(commit)
    }

    private fun current(): Map<String, Any?> =
        keys.associate { key -> key.name to if (pending.containsKey(key.name)) pending[key.name] else persisted[key.name] }

    private fun ensureChecked() {
        if (status == Status.VERIFIED) return
        val stored = storage.readAll()
        val signature = stored[signatureKey]
        val values = typedValues(stored)
        if (values == null || (signature != null && signature !is String)) {
            replaceTamperedState("Stored state has values of the wrong type")
            return
        }
        persisted = values
        val hasKey = try {
            signer.hasKey()
        } catch (e: Exception) {
            markUnverifiable("Key store unavailable; using the stored state unverified for now", e)
            return
        }
        if (signature == null) {
            if (hasKey) {
                replaceTamperedState("Signature missing")
                return
            }
            // Fresh install, or values stored before signing existed: take them over and sign them.
            status = Status.VERIFIED
            needsSignature = true
            save(commit = true)
            return
        }
        val signatureBytes = try {
            Base64.getDecoder().decode(signature)
        } catch (_: IllegalArgumentException) {
            null
        }
        val payloadBytes = payload(values)
        if (signatureBytes == null || payloadBytes == null) {
            replaceTamperedState("Signature or state malformed")
            return
        }
        val valid = try {
            signer.verify(payloadBytes, signatureBytes)
        } catch (e: Exception) {
            markUnverifiable("Key store unavailable; using the stored state unverified for now", e)
            return
        }
        if (!valid) {
            replaceTamperedState("Signature does not match the stored state")
            return
        }
        status = Status.VERIFIED
        if (pending.isNotEmpty()) save(commit = false)
    }

    private fun markUnverifiable(message: String, error: Exception) {
        if (status != Status.UNVERIFIABLE) log(message, error)
        status = Status.UNVERIFIABLE
    }

    private fun replaceTamperedState(reason: String) {
        log("$reason; replacing it (failing closed)", null)
        status = Status.VERIFIED
        persisted = emptyMap()
        pending.clear()
        pending.putAll(onTampered())
        clearOthersOnNextWrite = true
        needsSignature = true
        save(commit = true)
    }

    /** Writes the current values with a fresh signature; without one, nothing is written. */
    private fun save(commit: Boolean) {
        if (status != Status.VERIFIED) return
        if (pending.isEmpty() && !needsSignature) return
        val values = current()
        val payloadBytes = payload(values) ?: run {
            log("State cannot be signed", null)
            return
        }
        val signature = try {
            Base64.getEncoder().encodeToString(signer.sign(payloadBytes))
        } catch (e: Exception) {
            log("Signing failed; keeping the change in memory until the next save", e)
            return
        }
        storage.write(keys.map { it.name }, values, signatureKey, signature, clearOthersOnNextWrite, commit)
        persisted = values
        pending.clear()
        needsSignature = false
        clearOthersOnNextWrite = false
    }

    /** The protected values of [stored], or null if one has the wrong type. */
    private fun typedValues(stored: Map<String, Any?>): Map<String, Any?>? {
        val result = HashMap<String, Any?>(keys.size)
        for ((name, kind) in keyKinds) {
            val value = stored[name] ?: continue
            if (!value.isOfKind(kind)) return null
            result[name] = value
        }
        return result
    }

    private fun Any.isOfKind(kind: StateValueKind): Boolean = when (kind) {
        StateValueKind.BOOLEAN -> this is Boolean
        StateValueKind.INT -> this is Int
        StateValueKind.LONG -> this is Long
        StateValueKind.STRING -> this is String
    }
}
