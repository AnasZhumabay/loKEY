package com.anasjumabay.lokey.core.api

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNamingStrategy
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.encodeToJsonElement
import java.time.Instant
import java.time.OffsetDateTime
import java.time.temporal.ChronoUnit
import java.util.Base64

/** Единый кодек (как LKCoding на iOS): snake_case, null-поля опускаются. */
@OptIn(ExperimentalSerializationApi::class)
val LKJson: Json = Json {
    namingStrategy = JsonNamingStrategy.SnakeCase
    ignoreUnknownKeys = true
    explicitNulls = false
    encodeDefaults = true
    isLenient = false
}

/** Вариант с явными null (нужен для PATCH /v1/account {"backup_email": null}). */
@OptIn(ExperimentalSerializationApi::class)
val LKJsonExplicitNulls: Json = Json(LKJson) { explicitNulls = true }

/** ISO-8601, целые секунды и "Z" на выходе; на входе допускает доли секунды и смещения. */
object InstantSerializer : KSerializer<Instant> {
    override val descriptor = PrimitiveSerialDescriptor("Instant", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: Instant) = encoder.encodeString(formatInstant(value))
    override fun deserialize(decoder: Decoder): Instant = parseInstant(decoder.decodeString())
}

fun formatInstant(i: Instant): String = i.truncatedTo(ChronoUnit.SECONDS).toString()

fun parseInstant(s: String): Instant = try {
    Instant.parse(s)
} catch (e: Exception) {
    OffsetDateTime.parse(s).toInstant()
}

/** Стандартный base64 с паддингом. */
object Base64Serializer : KSerializer<ByteArray> {
    override val descriptor = PrimitiveSerialDescriptor("Base64", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: ByteArray) = encoder.encodeString(Base64.getEncoder().encodeToString(value))
    override fun deserialize(decoder: Decoder): ByteArray = Base64.getDecoder().decode(decoder.decodeString())
}

/** JSON с отсортированными ключами (рекурсивно), компактный, как JSONEncoder.sortedKeys на iOS. */
fun sortKeys(e: JsonElement): JsonElement = when (e) {
    is JsonObject -> JsonObject(e.entries.sortedBy { it.key }.associate { it.key to sortKeys(it.value) })
    is JsonArray -> JsonArray(e.map { sortKeys(it) })
    else -> e
}

inline fun <reified T> Json.encodeSorted(value: T): String = sortKeys(encodeToJsonElement(value)).toString()

/** Журнал: неизвестные виды событий пропускаются молча. */
fun Json.decodeAuditEvents(body: String): List<AuditEventDTO> =
    (parseToJsonElement(body) as JsonArray).mapNotNull { el ->
        try { decodeFromJsonElement(AuditEventDTO.serializer(), el) } catch (e: Exception) { null }
    }
