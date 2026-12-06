package com.anasjumabay.lokey.core.security

import com.anasjumabay.lokey.core.crypto.CryptoService
import com.anasjumabay.lokey.core.secure.SecureStore
import com.anasjumabay.lokey.domain.VaultError

/** Только соль + PBKDF2-хэш; открытый PIN нигде не хранится. */
class DuressPINRecord(val salt: ByteArray, val rounds: Int, val hash: ByteArray) {
    fun encode(): ByteArray =
        "$rounds|${CryptoService.hex(salt)}|${CryptoService.hex(hash)}".toByteArray(Charsets.UTF_8)

    companion object {
        fun decode(data: ByteArray): DuressPINRecord? = try {
            val p = data.toString(Charsets.UTF_8).split("|")
            if (p.size != 3) null else DuressPINRecord(CryptoService.fromHex(p[1]), p[0].toInt(), CryptoService.fromHex(p[2]))
        } catch (_: Exception) { null }
    }
}

object DuressPIN {
    const val LENGTH = SecurityRules.DURESS_PIN_LENGTH
    const val DEFAULT_ROUNDS = 150_000

    fun isFormatValid(pin: String) = SecurityRules.isDuressPINFormatValid(pin)

    /** Слишком простые PIN (000000, 123456, 654321) подобрать легче всего. */
    fun isTooSimple(pin: String): Boolean {
        val d = pin.filter { it in '0'..'9' }.map { it - '0' }
        if (d.size != LENGTH) return true
        if (d.toSet().size == 1) return true
        val pairs = d.zipWithNext()
        return pairs.all { (a, b) -> b - a == 1 } || pairs.all { (a, b) -> a - b == 1 }
    }

    fun validate(pin: String) {
        if (!isFormatValid(pin)) throw VaultError.Validation("PIN — ровно 6 цифр")
        if (isTooSimple(pin)) throw VaultError.Validation("Слишком простой PIN. Выберите другой")
    }

    private fun derive(pin: String, salt: ByteArray, rounds: Int) =
        CryptoService.pbkdf2(pin.toByteArray(Charsets.UTF_8), salt, rounds, 32)

    fun make(pin: String, rounds: Int = DEFAULT_ROUNDS): DuressPINRecord {
        val salt = CryptoService.randomBytes(16)
        return DuressPINRecord(salt, rounds, derive(pin, salt, rounds))
    }

    fun verify(pin: String, record: DuressPINRecord): Boolean {
        if (!isFormatValid(pin) || record.rounds <= 0) return false
        return constantTimeEqual(derive(pin, record.salt, record.rounds), record.hash)
    }

    fun constantTimeEqual(a: ByteArray, b: ByteArray): Boolean {
        if (a.size != b.size) return false
        var diff = 0
        for (i in a.indices) diff = diff or (a[i].toInt() xor b[i].toInt())
        return diff == 0
    }
}

/** "duress.pin" в защищённом хранилище. */
class DuressPINStore(private val store: SecureStore, private val rounds: Int = DuressPIN.DEFAULT_ROUNDS) {
    private val account = "duress.pin"
    fun load(): DuressPINRecord? = store.read(account)?.let { DuressPINRecord.decode(it) }
    fun save(pin: String) {
        DuressPIN.validate(pin)
        val ok = try { store.writeDurable(account, DuressPIN.make(pin, rounds).encode()) } catch (_: Exception) { false }
        if (!ok) throw VaultError.Server("Не удалось сохранить PIN в защищённом хранилище")
    }
    fun clear() = store.delete(account)
    val isSet: Boolean get() = load() != null
    fun matches(pin: String): Boolean = load()?.let { DuressPIN.verify(pin, it) } ?: false
}
