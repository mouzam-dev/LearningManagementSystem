package com.mujassir.daura.core.data.json

import java.time.Instant
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.UUID
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.StructureKind
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/**
 * JSON that the iPhone app can read: required fields are written also at their default (iOS silently drops a record
 * without them), empty optionals are left out, and fields this version does not know are ignored when reading.
 */
val DauraJson = Json {
    encodeDefaults = true
    explicitNulls = false
    ignoreUnknownKeys = true
}

/** Ids inside records are written in capitals, as iOS does, and read in either case. */
object UuidSerializer : KSerializer<UUID> {
    override val descriptor = PrimitiveSerialDescriptor("daura.UUID", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: UUID) = encoder.encodeString(value.toString().uppercase(Locale.ROOT))
    override fun deserialize(decoder: Decoder): UUID = UUID.fromString(decoder.decodeString())
}

/** Dates inside records: whole seconds in UTC, such as 2026-12-22T10:00:00Z. Parts of a second are read too. */
object InstantSerializer : KSerializer<Instant> {
    override val descriptor = PrimitiveSerialDescriptor("daura.Instant", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: Instant) =
        encoder.encodeString(DateTimeFormatter.ISO_INSTANT.format(value.truncatedTo(ChronoUnit.SECONDS)))
    override fun deserialize(decoder: Decoder): Instant = OffsetDateTime.parse(decoder.decodeString()).toInstant()
}

/** Seconds since 1 January 2001 UTC, which iOS uses for `at`. */
fun Instant.toAppleSeconds(): Double = toEpochMilli() / 1000.0 - 978_307_200.0
fun appleSeconds(value: Double): Instant = Instant.ofEpochMilli(((value + 978_307_200.0) * 1000).toLong())

/** The way ids travel outside records, and the way they are kept in the database. */
val UUID.key: String get() = toString()
fun uuidOrNull(text: String?): UUID? = text?.let { runCatching { UUID.fromString(it) }.getOrNull() }

/**
 * A record that remembers the JSON it was read from. A newer iPhone app may have added fields; writing the record back
 * without them would delete them for the whole family.
 */
interface KeepsUnknown<T> {
    val raw: JsonObject?
    fun withRaw(raw: JsonObject?): T
}

fun <T : KeepsUnknown<T>> decodeKeeping(serializer: DeserializationStrategy<T>, json: JsonObject): T =
    DauraJson.decodeFromJsonElement(serializer, json).withRaw(json)

fun <T : KeepsUnknown<T>> encodeKeeping(serializer: KSerializer<T>, value: T): JsonObject {
    val fresh = DauraJson.encodeToJsonElement(serializer, value) as JsonObject
    return value.raw?.let { overlay(it, fresh, serializer.descriptor) } ?: fresh
}

/** [fresh], with the fields of [old] that [descriptor] does not know. */
private fun overlay(old: JsonObject, fresh: JsonObject, descriptor: SerialDescriptor): JsonObject {
    if (descriptor.kind != StructureKind.CLASS) return fresh
    val known = (0 until descriptor.elementsCount).associateBy(descriptor::getElementName)
    val result = LinkedHashMap(fresh)
    for ((name, value) in old) {
        val index = known[name]
        if (index == null) {
            result[name] = value
        } else {
            val now = fresh[name]
            if (value is JsonObject && now is JsonObject) result[name] = overlay(value, now, descriptor.getElementDescriptor(index))
        }
    }
    return JsonObject(result)
}
