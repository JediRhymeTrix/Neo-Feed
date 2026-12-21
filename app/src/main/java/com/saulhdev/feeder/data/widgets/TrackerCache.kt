package com.saulhdev.feeder.data.widgets

import android.content.Context
import java.time.Instant
import java.time.LocalDate
import kotlinx.serialization.*
import kotlinx.serialization.descriptors.*
import kotlinx.serialization.encoding.*
import kotlinx.serialization.json.Json

internal object InstantCodec : KSerializer<Instant> {
    override val descriptor = PrimitiveSerialDescriptor("Instant", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: Instant) = encoder.encodeString(value.toString())
    override fun deserialize(decoder: Decoder): Instant = Instant.parse(decoder.decodeString())
}

internal object DateCodec : KSerializer<LocalDate> {
    override val descriptor = PrimitiveSerialDescriptor("LocalDate", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: LocalDate) = encoder.encodeString(value.toString())
    override fun deserialize(decoder: Decoder): LocalDate = LocalDate.parse(decoder.decodeString())
}

@Serializable
internal data class SavedData<T>(val data: T, val updated: Long, val fetched: Long)

internal fun <T> SavedData<T>?.refresh(value: T, time: Long) =
    SavedData(value, if (this != null && data == value) updated else time, time)

// Only decoded public data and wall-clock stamps. Elapsed retry deadlines are process-local.
internal class TrackerCache(context: Context) {
    private val prefs = context.getSharedPreferences("tracker_cache", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    fun stocks(source: String): Map<String, SavedData<StockQuote>> = runCatching {
        json.decodeFromString<Map<String, SavedData<StockQuote>>>(prefs.getString(source, null) ?: "{}")
    }.getOrDefault(emptyMap())

    fun saveStocks(source: String, values: Map<String, SavedData<StockQuote>>) {
        prefs.edit().putString(source, json.encodeToString(values)).apply()
    }

    fun games(teams: String): SavedData<NflGames>? = runCatching {
        if (prefs.getString("teams", null) != teams) return null
        json.decodeFromString<SavedData<NflGames>>(prefs.getString("games", null) ?: return null)
    }.getOrNull()

    fun saveGames(teams: String, value: SavedData<NflGames>) {
        prefs.edit().putString("teams", teams).putString("games", json.encodeToString(value)).apply()
    }
}
