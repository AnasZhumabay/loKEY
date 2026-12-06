package com.anasjumabay.lokey.domain

import com.anasjumabay.lokey.core.api.Base64Serializer
import com.anasjumabay.lokey.core.api.InstantSerializer
import kotlinx.serialization.Serializable
import java.time.Instant

/** Модели чата (зеркало iOS Domain/Chat.swift). UI не знает про ключи, конверты и сеть. Время жизни — секунды (Double). */
data class ChatContact(
    val id: String,
    val username: String,
    val name: String,
    val safetyNumber: String,
    val verified: Boolean,
    /** null — сообщения не исчезают. */
    val disappearAfter: Double?,
    val theme: String? = null,
    val pinned: Boolean = false,
)

@Serializable
enum class ChatMessageState { Sending, Sent, Failed }

@Serializable
class ChatAttachment(
    val name: String,
    val bytes: Int,
    @Serializable(with = Base64Serializer::class) val data: ByteArray? = null,
) {
    override fun equals(other: Any?): Boolean =
        other is ChatAttachment && name == other.name && bytes == other.bytes && java.util.Arrays.equals(data, other.data)
    override fun hashCode(): Int = 31 * (31 * name.hashCode() + bytes) + (data?.contentHashCode() ?: 0)

    companion object {
        const val MAX_BYTES = 5_000_000
        fun of(name: String, data: ByteArray) = ChatAttachment(name, data.size, data)
    }
}

@Serializable data class ChatReaction(val emoji: String, val fromMe: Boolean)

/** Цитата сообщения, на которое отвечают. */
@Serializable data class ChatReply(val id: String, val text: String, val fromMe: Boolean)

/** Служебная строка в ленте (не сообщение). */
@Serializable
sealed interface ChatSystemLine {
    /** seconds = null — исчезающие сообщения выключены. */
    @Serializable data class Disappear(val seconds: Double?) : ChatSystemLine
}

/** Пресеты таймера исчезновения. */
object ChatDisappearPreset {
    val all: List<Pair<String, Double?>> = listOf(
        "Выкл" to null, "30 сек" to 30.0, "5 мин" to 300.0, "1 час" to 3600.0, "1 день" to 86400.0, "1 неделя" to 604800.0,
    )
    const val MAX_SECONDS = 31 * 86400.0

    fun title(seconds: Double?): String {
        if (seconds == null) return "Выкл"
        all.firstOrNull { it.second == seconds }?.let { return it.first }
        return when {
            seconds < 60 -> "${seconds.toInt()} сек"
            seconds < 3600 -> "${(seconds / 60).toInt()} мин"
            seconds < 86400 -> "${(seconds / 3600).toInt()} ч"
            else -> "${(seconds / 86400).toInt()} дн"
        }
    }

    /** null для <=0 и не-конечных; иначе в [1 с, 31 день]. */
    fun clamp(s: Double?): Double? {
        if (s == null || !s.isFinite() || s <= 0) return null
        return minOf(maxOf(s, 1.0), MAX_SECONDS)
    }
}

/** Параметры отправки одного сообщения. overridesTTL = true — ttl перекрывает таймер чата (null = «не исчезает»). */
data class ChatSendOptions(
    val overridesTTL: Boolean = false,
    val ttl: Double? = null,
    val noForward: Boolean = false,
) {
    companion object {
        val chatDefault = ChatSendOptions()
        fun ttl(t: Double?, noForward: Boolean = false) = ChatSendOptions(true, t, noForward)
    }
}

enum class ChatVerifyOutcome { Match, Mismatch, WrongContact, Invalid }

@Serializable
data class ChatMessage(
    val id: String,
    val contactID: String,
    val fromMe: Boolean,
    val text: String,
    val attachment: ChatAttachment? = null,
    @Serializable(with = InstantSerializer::class) val at: Instant,
    val state: ChatMessageState,
    @Serializable(with = InstantSerializer::class) val expiresAt: Instant? = null,
    val sticker: String? = null,
    val reply: ChatReply? = null,
    val reactions: List<ChatReaction> = emptyList(),
    val edited: Boolean = false,
    val deleted: Boolean = false,
    /** Номер ключа в цепочке и размер шифртекста (экран «Сведения»). */
    val counter: Int? = null,
    val cipherBytes: Int = 0,
    /** Срок жизни, сек. У входящего таймер стартует при первом показе (messageShown), у исходящего при отправке. */
    val ttl: Double? = null,
    val noForward: Boolean = false,
    val system: ChatSystemLine? = null,
) {
    val canForward: Boolean get() = !noForward && !deleted && system == null
}

data class ChatThread(val contact: ChatContact, val last: ChatMessage?, val unread: Int) {
    val id: String get() = contact.id
}

/** Приглашение: строка lokey://add?..., её же кодирует QR. */
class ChatInvite(val userID: String, val username: String, val publicKey: ByteArray, val string: String)

sealed class ChatError(override val message: String) : Exception(message) {
    data object NotReady : ChatError("Чат ещё настраивается. Попробуйте через секунду.")
    data object InvalidInvite : ChatError("Это не приглашение loKEY. Отсканируйте код из раздела «Мой код».")
    data object SelfInvite : ChatError("Это ваш собственный код. Отсканируйте код собеседника.")
    data object AlreadyAdded : ChatError("Этот контакт уже добавлен.")
    data object UnknownContact : ChatError("Контакт не найден.")
    data object TooLarge : ChatError("Вложение слишком большое (до 5 МБ).")
    data object CannotEdit : ChatError("Сообщение можно изменить только в течение 15 минут.")
    data object NotImplemented : ChatError("Не реализовано: групповые чаты появятся позже.")
    data class Server(val text: String) : ChatError(text)
}
