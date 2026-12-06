package com.anasjumabay.lokey.core.reminders

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.UUID

/** Вид документа (iOS ReminderKind). */
@Serializable
enum class ReminderKind(val title: String) {
    Passport("Паспорт"), Id("Удостоверение личности"), License("Водительские права"),
    Insurance("Страховка"), Card("Банковская карта"), Other("Другой документ");

    companion object {
        /** Грубая классификация по имени файла и тексту. */
        fun classify(text: String): ReminderKind {
            val t = text.lowercase()
            fun has(vararg w: String) = w.any { t.contains(it) }
            return when {
                has("паспорт", "passport") -> Passport
                has("водительск", "права", "driver", "licence", "license") -> License
                has("удостоверение", "id card", "id-card", "identity") -> Id
                has("страхов", "полис", "insurance", "policy") -> Insurance
                has("карта", "карты", "card") -> Card
                else -> Other
            }
        }
    }
}

@Serializable
enum class ReminderSource { Auto, Manual }

object IsoLocalDateSerializer : KSerializer<LocalDate> {
    override val descriptor = PrimitiveSerialDescriptor("LocalDateIso", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: LocalDate) = encoder.encodeString(value.toString())
    override fun deserialize(decoder: Decoder): LocalDate = LocalDate.parse(decoder.decodeString())
}

@Serializable
data class DocumentReminder(
    val id: String = UUID.randomUUID().toString(),
    val fileId: String? = null,
    val caseId: String? = null,
    val caseName: String = "",
    val fileName: String,
    val kind: ReminderKind = ReminderKind.Other,
    @Serializable(with = IsoLocalDateSerializer::class) val expiresOn: LocalDate,
    val source: ReminderSource = ReminderSource.Manual,
    val notifyDaysBefore: List<Int> = DEFAULT_NOTIFY_DAYS,
    val enabled: Boolean = true,
) {
    /** Дней до срока по календарным дням (отрицательное — просрочен). */
    fun daysLeft(today: LocalDate): Int = ChronoUnit.DAYS.between(today, expiresOn).toInt()

    companion object { val DEFAULT_NOTIFY_DAYS = listOf(30, 7, 1) }
}

enum class ReminderAuth { NotDetermined, Granted, Denied }
