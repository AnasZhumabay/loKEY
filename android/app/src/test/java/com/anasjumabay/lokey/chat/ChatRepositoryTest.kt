package com.anasjumabay.lokey.chat

import com.anasjumabay.lokey.core.chat.ChatRepositoryImpl
import com.anasjumabay.lokey.core.chat.InMemoryChatHistoryStore
import com.anasjumabay.lokey.core.mock.MockBackend
import com.anasjumabay.lokey.core.secure.InMemorySecureStore
import com.anasjumabay.lokey.core.api.RegisterRequest
import com.anasjumabay.lokey.domain.ChatAttachment
import com.anasjumabay.lokey.domain.ChatError
import com.anasjumabay.lokey.domain.ChatMessage
import com.anasjumabay.lokey.domain.ChatSendOptions
import com.anasjumabay.lokey.domain.ChatSystemLine
import com.anasjumabay.lokey.domain.ChatVerifyOutcome
import com.anasjumabay.lokey.domain.LoginOutcome
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.time.Instant

class ChatRepositoryTest {
    private val backend = MockBackend(latencyMs = null).also { it.botDelayMs = 30 }
    private val botTexts = MockBackend.BOT_REPLIES

    private suspend fun signInAnna(): String {
        val out = backend.login(com.anasjumabay.lokey.core.api.LoginRequest("anna", "secret1"))
        return out.session!!.account.id
    }

    private suspend fun waitFor(repo: ChatRepositoryImpl, cid: String, cond: (List<ChatMessage>) -> Boolean): List<ChatMessage> {
        repeat(100) {
            repo.sync()
            val m = repo.messages(cid)
            if (cond(m)) return m
            delay(20)
        }
        fail("timeout"); error("unreachable")
    }

    @Test fun botFlow() = runBlocking {
        val id = signInAnna()
        val repo = ChatRepositoryImpl(backend, InMemorySecureStore(), persist = true)
        repo.configure(id, "anna")
        val demo = repo.demoInvite()!!
        val c = repo.addContact(demo)
        assertEquals("bot-alisa", c.id); assertEquals("alisa_demo", c.username)
        assertFalse(c.verified)
        val sent = repo.send("Привет", to = c.id)
        assertEquals(0, sent.counter)
        // реакция (индекс 0 — чётный) и ответ
        val m = waitFor(repo, c.id) { l -> l.any { !it.fromMe } && l.first { it.fromMe }.reactions.isNotEmpty() }
        val mine = m.first { it.fromMe }
        assertEquals("❤️", mine.reactions.single().emoji); assertFalse(mine.reactions.single().fromMe)
        assertEquals(botTexts[0], m.first { !it.fromMe }.text)
        assertEquals(1, repo.unreadTotal())
        repo.markRead(c.id); assertEquals(0, repo.unreadTotal())
        // стикер -> стикер-ответ (индекс 1: без реакции)
        repo.send("", sticker = "heart", to = c.id)
        val m2 = waitFor(repo, c.id) { l -> l.count { !it.fromMe } >= 2 }
        assertEquals("heart", m2.last { !it.fromMe }.sticker); assertEquals("", m2.last { !it.fromMe }.text)
        // свои реакции/правка/удаление видны локально
        repo.react(mine.id, "👍", c.id)
        assertEquals("👍", repo.messages(c.id).first { it.id == mine.id }.reactions.single { it.fromMe }.emoji)
        repo.react(mine.id, null, c.id)
        assertTrue(repo.messages(c.id).first { it.id == mine.id }.reactions.none { it.fromMe })
        repo.edit(mine.id, "Привет!", c.id)
        assertEquals(true, repo.messages(c.id).first { it.id == mine.id }.edited)
        repo.delete(mine.id, forEveryone = true, contactID = c.id)
        assertTrue(repo.messages(c.id).first { it.id == mine.id }.deleted)
        assertTrue(repo.threads().isNotEmpty())
    }

    @Test fun androidToAndroidFeatures() = runBlocking {
        val annaID = signInAnna()
        val store = InMemorySecureStore()
        val history = InMemoryChatHistoryStore()
        val repoA = ChatRepositoryImpl(backend, store, persist = true, historyStore = history)
        repoA.configure(annaID, "anna")
        val bob = backend.register(RegisterRequest("bob@example.com", "bobby", "password1")).account
        val repoB = ChatRepositoryImpl(backend, InMemorySecureStore(), persist = true)
        repoB.configure(bob.id, "bobby")
        val inviteB = repoB.myInvite()
        assertTrue(inviteB.string.startsWith("lokey://add?id="))
        backend.login(com.anasjumabay.lokey.core.api.LoginRequest("anna", "secret1"))
        val cb = repoA.addContact(inviteB.string)
        try { repoA.addContact(repoA.myInvite().string); fail() } catch (e: ChatError) { assertEquals(ChatError.SelfInvite, e) }
        try { repoA.send("x", ChatAttachment("big", 5_000_001), to = cb.id); fail() } catch (e: ChatError) { assertEquals(ChatError.TooLarge, e) }

        // таймер чата 30 с -> сообщение с ttl; вложение + noForward
        repoA.setDisappear(30.0, cb.id)
        assertEquals(30.0, repoA.contact(cb.id)!!.disappearAfter!!, 0.0)
        val m1 = repoA.send("секрет", ChatAttachment.of("a.txt", byteArrayOf(1, 2, 3)), options = ChatSendOptions(noForward = true), to = cb.id)
        assertEquals(30.0, m1.ttl!!, 0.0); assertNotNull(m1.expiresAt)
        val m2 = repoA.send("бессрочно", options = ChatSendOptions.ttl(null), to = cb.id)
        assertNull(m2.ttl); assertNull(m2.expiresAt)
        repoA.react(m2.id, "🔥", cb.id)

        // Боб получает: контакт создаётся автоматически из серверного ключа
        backend.login(com.anasjumabay.lokey.core.api.LoginRequest("bobby", "password1"))
        assertEquals(2, repoB.sync())
        val inbox = repoB.messages(annaID)
        assertEquals(listOf("секрет", "бессрочно"), inbox.filter { it.system == null }.map { it.text })
        assertTrue(inbox.any { it.system == ChatSystemLine.Disappear(30.0) })
        val r1 = inbox.first { it.text == "секрет" }
        assertTrue(r1.noForward); assertFalse(r1.canForward)
        assertArrayEq(byteArrayOf(1, 2, 3), r1.attachment!!.data!!)
        assertNull(r1.expiresAt)                                  // таймер стартует только при показе
        assertEquals(30.0, repoB.contact(annaID)!!.disappearAfter!!, 0.0)
        assertEquals("🔥", inbox.first { it.text == "бессрочно" }.reactions.single().emoji)
        assertEquals(2, repoB.unreadTotal())
        assertFalse(repoB.contact(annaID)!!.verified)
        val shownAt = Instant.now()
        repoB.messageShown(listOf(r1.id), annaID)
        val exp = repoB.messages(annaID).first { it.id == r1.id }.expiresAt!!
        assertTrue(exp.isAfter(shownAt.plusSeconds(25)))
        assertEquals(0, repoB.expireDue(shownAt))
        assertEquals(1, repoB.expireDue(shownAt.plusSeconds(31)))
        assertTrue(repoB.messages(annaID).none { it.id == r1.id })

        // проверка кода безопасности: QR Анны подходит Бобу
        assertEquals(repoB.contact(annaID)!!.safetyNumber, repoA.contact(bob.id)!!.safetyNumber)
        backend.login(com.anasjumabay.lokey.core.api.LoginRequest("anna", "secret1"))
        val qrA = repoA.verificationQR(bob.id)!!
        assertEquals(ChatVerifyOutcome.Match, repoB.verify(qrA, annaID))
        assertTrue(repoB.contact(annaID)!!.verified)
        assertEquals(ChatVerifyOutcome.WrongContact, repoA.verify(qrA, bob.id))
        assertEquals(ChatVerifyOutcome.Invalid, repoA.verify("garbage", bob.id))

        // правка и удаление у всех
        repoA.edit(m2.id, "правка", cb.id)
        repoA.delete(m2.id, forEveryone = true, contactID = cb.id)
        backend.login(com.anasjumabay.lokey.core.api.LoginRequest("bobby", "password1"))
        repoB.sync()
        val after = repoB.messages(annaID).first { it.id == m2.id }
        assertTrue(after.deleted); assertEquals("", after.text); assertTrue(after.reactions.isEmpty())
        // Боб отвечает и ставит реакцию; Анна видит
        val reply = repoB.send("ответ", replyTo = m2.id, to = annaID)
        assertEquals("Сообщение удалено", reply.reply!!.text)
        backend.login(com.anasjumabay.lokey.core.api.LoginRequest("anna", "secret1"))
        assertEquals(1, repoA.sync())
        assertEquals("ответ", repoA.messages(bob.id).last().text)

        // история зашифрована на диске (в тесте — блоб в памяти) и восстанавливается новым репозиторием
        assertTrue(history.files.isNotEmpty())
        val repoA2 = ChatRepositoryImpl(backend, store, persist = true, historyStore = history)
        repoA2.configure(annaID, "anna")
        assertEquals(repoA.messages(bob.id).map { it.id }, repoA2.messages(bob.id).map { it.id })
        assertEquals(repoA.myInvite().string, repoA2.myInvite().string)
        // сессия сохранена: новое сообщение расшифровывается Бобом
        repoA2.send("после перезапуска", to = bob.id)
        backend.login(com.anasjumabay.lokey.core.api.LoginRequest("bobby", "password1"))
        assertEquals(1, repoB.sync())
        assertEquals("после перезапуска", repoB.messages(annaID).last().text)
        repoB.clearHistory(annaID)
        assertTrue(repoB.messages(annaID).isEmpty())
        repoB.removeContact(annaID)
        assertNull(repoB.contact(annaID))
    }

    private fun assertArrayEq(a: ByteArray, b: ByteArray) = org.junit.Assert.assertArrayEquals(a, b)

    @Test fun identityConflictResets() = runBlocking {
        val id = signInAnna()
        val r1 = ChatRepositoryImpl(backend, InMemorySecureStore(), persist = true)
        r1.configure(id, "anna")
        val r2 = ChatRepositoryImpl(backend, InMemorySecureStore(), persist = true)   // новая установка: другой ключ -> 409 -> reset
        r2.configure(id, "anna")
        assertEquals(r2.myInvite().publicKey.toList(), backend.chatFindUser(id).identityKey.toList())
        assertTrue(r1.myInvite().publicKey.toList() != r2.myInvite().publicKey.toList())
    }
}
