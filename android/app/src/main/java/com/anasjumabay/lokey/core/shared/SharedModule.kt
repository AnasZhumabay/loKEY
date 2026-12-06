package com.anasjumabay.lokey.core.shared

import com.anasjumabay.lokey.app.ServiceLocator
import com.anasjumabay.lokey.core.mock.MockBackend
import com.anasjumabay.lokey.core.secure.SecureStore
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.bouncycastle.crypto.agreement.X25519Agreement
import org.bouncycastle.crypto.params.X25519PrivateKeyParameters
import org.bouncycastle.crypto.params.X25519PublicKeyParameters
import java.util.Base64

/**
 * Живой режим: общий секрет X25519 между моей личностью чата и ключом контакта.
 * Читает данные в том же формате, что ChatRepositoryImpl: "chat.identity.<id>" (JSON {p,u} base64 либо сырые 32 байта)
 * и "chat.state.<id>" (контакты с publicKey).
 */
class SecureStoreKeyAgreement(
    private val keys: SecureStore,
    private val myID: suspend () -> String,
) : ChatKeyAgreement {
    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun sharedSecret(contactId: String): ByteArray {
        val me = myID()
        val raw = keys.read("chat.identity.$me") ?: error("no identity")
        val priv = if (raw.size == 32) raw else {
            Base64.getDecoder().decode(json.parseToJsonElement(String(raw, Charsets.UTF_8)).jsonObject["p"]!!.jsonPrimitive.content)
        }
        val state = keys.read("chat.state.$me") ?: error("no contacts")
        val contacts: JsonArray = json.parseToJsonElement(String(state, Charsets.UTF_8)).jsonObject["contacts"]!!.jsonArray
        val c: JsonObject = contacts.map { it.jsonObject }.firstOrNull { it["id"]!!.jsonPrimitive.content == contactId } ?: error("no contact")
        val pub = Base64.getDecoder().decode(c["publicKey"]!!.jsonPrimitive.content)
        return x25519(priv, pub)
    }

    companion object {
        fun x25519(priv: ByteArray, pub: ByteArray): ByteArray {
            require(priv.size == 32 && pub.size == 32)
            val agr = X25519Agreement()
            agr.init(X25519PrivateKeyParameters(priv, 0))
            val out = ByteArray(agr.agreementSize)
            agr.calculateAgreement(X25519PublicKeyParameters(pub, 0), out, 0)
            return out
        }
    }
}

/** Ленивая сборка общих кейсов из [ServiceLocator]: живой API при наличии apiClient, иначе мок в памяти + демо-приглашение. */
object SharedModule {
    val api: SharedCaseApi by lazy {
        val chat = ServiceLocator.chat
        val me: suspend () -> String = { chat.myInvite().userID }
        val client = ServiceLocator.apiClient
        if (client != null) LiveSharedCaseApi(client)
        else DemoSharedCaseApi(InMemorySharedCaseApi(me), me, MockBackend.BOT_ID)
    }

    val service: SharedCaseService by lazy {
        val chat = ServiceLocator.chat
        val keys = ServiceLocator.secureStore
        val agreement = if (ServiceLocator.apiClient != null) SecureStoreKeyAgreement(keys) { chat.myInvite().userID } else null
        SharedCaseServiceImpl(ServiceLocator.repository, chat, api, agreement, keys)
    }
}
