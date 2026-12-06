package com.anasjumabay.lokey.domain

import com.anasjumabay.lokey.core.chat.ChatHistoryStore
import java.time.Instant

/** Интерфейс чата для UI (зеркало iOS ChatRepository). Ошибки — [ChatError]. */
interface ChatRepository {
    /** После входа: готовит ключи, публикует публичный ключ (409 -> reset), подключает историю. Повторный вызов допустим. */
    suspend fun configure(accountID: String, username: String, historyStore: ChatHistoryStore? = null)
    suspend fun reset()

    suspend fun myInvite(): ChatInvite
    /** Только мок: приглашение демо-собеседницы «Алиса»; в живом режиме null. */
    suspend fun demoInvite(): String?
    suspend fun addContact(invite: String): ChatContact

    suspend fun threads(): List<ChatThread>
    suspend fun contact(id: String): ChatContact?
    suspend fun messages(contactID: String): List<ChatMessage>
    /** Забирает и расшифровывает входящие. Возвращает число новых сообщений. */
    suspend fun sync(): Int
    suspend fun markRead(contactID: String)

    suspend fun send(
        text: String,
        attachment: ChatAttachment? = null,
        sticker: String? = null,
        replyTo: String? = null,
        options: ChatSendOptions = ChatSendOptions.chatDefault,
        to: String,
    ): ChatMessage
    /** Только свои текстовые сообщения, не позже 15 минут. */
    suspend fun edit(messageID: String, text: String, contactID: String)
    suspend fun delete(messageID: String, forEveryone: Boolean, contactID: String)
    /** emoji = null снимает вашу реакцию. */
    suspend fun react(messageID: String, emoji: String?, contactID: String)
    suspend fun setTheme(id: String?, contactID: String)
    suspend fun setPinned(pinned: Boolean, contactID: String)
    suspend fun setDisappear(seconds: Double?, contactID: String)
    suspend fun markVerified(contactID: String, verified: Boolean)
    suspend fun clearHistory(contactID: String)
    suspend fun removeContact(id: String)
    suspend fun unreadTotal(): Int

    /** Удаляет из памяти и с диска сообщения, чей срок вышел к [now]. Возвращает сколько удалено. */
    suspend fun expireDue(now: Instant = Instant.now()): Int
    /** Входящие впервые показаны: стартует их таймер исчезновения. */
    suspend fun messageShown(ids: List<String>, contactID: String)
    /** "lokey://verify?a=<мой id>&b=<id собеседника>&h=<хэш>" */
    suspend fun verificationQR(contactID: String): String?
    /** Сверяет отсканированный QR; match -> verified=true, mismatch -> verified=false. */
    suspend fun verify(scanned: String, contactID: String): ChatVerifyOutcome
}
