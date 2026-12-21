@file:kotlinx.serialization.UseSerializers(InstantCodec::class, DateCodec::class)

package com.saulhdev.feeder.data.widgets

import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

@kotlinx.serialization.Serializable
internal data class StockHistoryPoint(
    val date: LocalDate,
    val close: Double,
    val open: Double? = null,
    val high: Double? = null,
    val low: Double? = null,
    val volume: Long? = null,
)

@kotlinx.serialization.Serializable
internal data class StockQuote(
    val price: Double,
    val percent: Double?,
    /** Provider quote time, or exchange-local midnight for a Twelve Data daily session. */
    val asOf: Instant,
    val change: Double? = null,
    val open: Double? = null,
    val high: Double? = null,
    val low: Double? = null,
    val previousClose: Double? = null,
    val history: List<StockHistoryPoint> = emptyList(),
    val currency: String = "USD",
    val exchange: String? = null,
    val volume: Long? = null,
    val provider: String = STOCK_PROVIDER_FINNHUB,
)

internal const val STOCK_PROVIDER_FINNHUB = "finnhub"
internal const val STOCK_PROVIDER_TWELVE_DATA = "twelve_data"

internal fun stockProviderId(provider: String): String =
    if (provider == STOCK_PROVIDER_TWELVE_DATA) STOCK_PROVIDER_TWELVE_DATA else STOCK_PROVIDER_FINNHUB

internal fun isStockProviderKey(provider: String, key: String): Boolean =
    when (stockProviderId(provider)) {
        STOCK_PROVIDER_TWELVE_DATA -> isTwelveDataKey(key)
        else -> KEY_PATTERN.matches(key) && !key.equals("demo", ignoreCase = true)
    }

internal data class StockHistoryBatch(val quotes: Map<String, StockQuote>, val rateLimited: Boolean = false)

internal class TwelveDataStockHistory(client: OkHttpClient) {
    private val safeClient = client.stockDataClient()

    suspend fun load(symbols: List<String>, key: String): StockHistoryBatch = withContext(Dispatchers.IO) {
        val selected = symbols.distinct()
        require(selected.size in 1..6 && selected.all(STOCK_SYMBOL_PATTERN::matches))
        require(isTwelveDataKey(key))
        val endpoint = "https://api.twelvedata.com/time_series".toHttpUrl().newBuilder()
            .addQueryParameter("symbol", selected.joinToString(","))
            .addQueryParameter("interval", "1day")
            .addQueryParameter("outputsize", "31")
            .build()
        // Credentials are never put in URLs, follow-up requests, cache keys, or errors.
        val request = Request.Builder().url(endpoint)
            .header("Authorization", "apikey $key")
            .header("Accept", "application/json")
            .build()
        val call = safeClient.newCall(request)
        call.timeout().timeout(10, TimeUnit.SECONDS)
        call.execute().use { response ->
            if (response.code == 429) return@withContext StockHistoryBatch(emptyMap(), rateLimited = true)
            if (!response.isSuccessful) throw IOException("Daily stock data is unavailable.")
            val payload = response.peekBody(MAX_HISTORY_BYTES + 1).bytes()
            if (payload.size > MAX_HISTORY_BYTES) throw IOException("Daily stock data exceeded the size limit.")
            parseTwelveDataHistory(payload.decodeToString(), selected)
        }
    }

    private companion object {
        const val MAX_HISTORY_BYTES = 512L * 1024
    }
}

/** Finnhub returns timestamped quote snapshots; it does not supply chart history here. */
internal class FinnhubStockQuotes(client: OkHttpClient) {
    private val safeClient = client.stockDataClient()

    suspend fun load(symbols: List<String>, key: String): StockHistoryBatch = coroutineScope {
        val selected = symbols.distinct()
        require(selected.size in 1..6 && selected.all(STOCK_SYMBOL_PATTERN::matches))
        require(isStockProviderKey(STOCK_PROVIDER_FINNHUB, key))
        val outcomes = selected.map { symbol -> async(Dispatchers.IO) { requestQuote(symbol, key) } }.awaitAll()
        StockHistoryBatch(
            quotes = selected.zip(outcomes).mapNotNull { (symbol, outcome) ->
                outcome.quote?.let { symbol to it }
            }.toMap(),
            rateLimited = outcomes.any { it.rateLimited },
        )
    }

    private data class Outcome(val quote: StockQuote? = null, val rateLimited: Boolean = false)

    private fun requestQuote(symbol: String, key: String): Outcome {
        val endpoint = "https://finnhub.io/api/v1/quote".toHttpUrl().newBuilder()
            .addQueryParameter("symbol", symbol)
            .build()
        val call = safeClient.newCall(Request.Builder().url(endpoint)
            .header("X-Finnhub-Token", key)
            .header("Accept", "application/json")
            .build())
        call.timeout().timeout(8, TimeUnit.SECONDS)
        return try {
            call.execute().use { response ->
                if (response.code == 429) return Outcome(rateLimited = true)
                if (!response.isSuccessful) return Outcome()
                val payload = response.peekBody(8193).bytes()
                if (payload.size > 8192) return Outcome()
                Outcome(parseFinnhubQuote(payload.decodeToString()))
            }
        } catch (_: IOException) {
            Outcome()
        }
    }
}

internal fun parseFinnhubQuote(body: String): StockQuote? {
    val payload = try {
        Json.parseToJsonElement(body) as? JsonObject
    } catch (_: IllegalArgumentException) {
        null
    } ?: return null
    val price = payload.price("c") ?: return null
    val timestamp = payload.text("t")?.toLongOrNull()?.takeIf { it > 0 } ?: return null
    val asOf = runCatching { Instant.ofEpochSecond(timestamp) }.getOrNull() ?: return null
    return StockQuote(
        price = price,
        percent = payload.number("dp"),
        asOf = asOf,
        change = payload.number("d"),
        open = payload.price("o"),
        high = payload.price("h"),
        low = payload.price("l"),
        previousClose = payload.price("pc"),
        provider = STOCK_PROVIDER_FINNHUB,
    )
}

private fun OkHttpClient.stockDataClient(): OkHttpClient = newBuilder()
    .followRedirects(false)
    .followSslRedirects(false)
    .retryOnConnectionFailure(false)
    .cache(null)
    .build()

internal val STOCK_SYMBOL_PATTERN = Regex("[A-Z0-9][A-Z0-9.-]{0,11}")
private val KEY_PATTERN = Regex("[A-Za-z0-9_-]{1,128}")
private val CURRENCY_PATTERN = Regex("[A-Z]{3}")

internal fun isTwelveDataKey(key: String): Boolean =
    KEY_PATTERN.matches(key) && !key.equals("demo", ignoreCase = true)

internal fun parseTwelveDataHistory(body: String, requested: List<String>): StockHistoryBatch {
    val response = try {
        Json.parseToJsonElement(body) as? JsonObject
    } catch (_: IllegalArgumentException) {
        // Do not expose upstream bodies in exception messages.
        null
    } ?: throw IOException("Unexpected daily stock data.")
    var rateLimited = response.number("code") == 429.0
    val quotes = buildMap {
        for (symbol in requested.distinct()) {
            val nested = response[symbol] as? JsonObject
            val entry = nested ?: if (requested.distinct().size == 1) response else continue
            if (entry.number("code") == 429.0) rateLimited = true
            val quote = entry.toStockQuote(symbol) ?: continue
            put(symbol, quote)
        }
    }
    return StockHistoryBatch(quotes, rateLimited)
}

private fun JsonObject.toStockQuote(requestedSymbol: String): StockQuote? {
    if (text("status") == "error") return null
    val meta = this["meta"] as? JsonObject ?: return null
    if (!requestedSymbol.equals(meta.text("symbol"), ignoreCase = true)) return null
    val currency = meta.text("currency")?.uppercase(Locale.ROOT)
        ?.takeIf(CURRENCY_PATTERN::matches) ?: return null
    val exchange = meta.text("exchange")?.takeIf { it.isNotBlank() && it.length <= 40 }
    val zone = meta.text("exchange_timezone")?.let {
        runCatching { ZoneId.of(it) }.getOrNull()
    } ?: ZoneOffset.UTC

    val values = this["values"] as? JsonArray ?: return null
    val bars = values.mapNotNull { item ->
        val row = item as? JsonObject ?: return@mapNotNull null
        val date = row.text("datetime")?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            ?: return@mapNotNull null
        val close = row.price("close") ?: return@mapNotNull null
        StockHistoryPoint(
            date, close, row.price("open"), row.price("high"), row.price("low"),
            row.text("volume")?.toLongOrNull()?.takeIf { it >= 0 },
        )
    }.distinctBy { it.date }.sortedBy { it.date }.takeLast(31)
    val latest = bars.lastOrNull() ?: return null
    val previous = bars.getOrNull(bars.lastIndex - 1)?.close
    val change = previous?.let { (latest.close - it).takeIf(Double::isFinite) }
    val percent = previous?.let { change?.let { d -> (100 * (d / it)).takeIf(Double::isFinite) } }
    return StockQuote(
        price = latest.close,
        percent = percent,
        asOf = latest.date.atStartOfDay(zone).toInstant(),
        change = change,
        open = latest.open,
        high = latest.high,
        low = latest.low,
        previousClose = previous,
        history = bars.takeLast(30),
        currency = currency,
        exchange = exchange,
        volume = latest.volume,
        provider = STOCK_PROVIDER_TWELVE_DATA,
    )
}

private fun JsonObject.text(name: String): String? =
    (this[name] as? JsonPrimitive)?.content?.takeIf { it != "null" }

private fun JsonObject.number(name: String): Double? =
    text(name)?.toDoubleOrNull()?.takeIf(Double::isFinite)

private fun JsonObject.price(name: String): Double? = number(name)?.takeIf { it > 0 }

/** Shared by the single repository, process-scoped; does not infer usage on other clients. */
internal class StockCreditBudget(
    private val minuteLimit: Int = 8,
    private val rollingDayLimit: Int = 800,
) {
    private data class Debit(val atMillis: Long, val credits: Int)
    private val debits = ArrayDeque<Debit>()
    private var dailyCredits = 0

    /** Conservative rolling windows; failed requests also count against the local allowance. */
    fun reserve(credits: Int, nowMillis: Long): Boolean {
        require(credits in 1..6)
        while (debits.firstOrNull()?.let { nowMillis - it.atMillis >= 24L * 60L * 60_000L } == true) {
            dailyCredits -= debits.removeFirst().credits
        }
        val minuteCredits = debits.asReversed().takeWhile { nowMillis - it.atMillis < 60_000L }
            .sumOf { it.credits }
        if (minuteCredits + credits > minuteLimit || dailyCredits + credits > rollingDayLimit) return false
        debits.addLast(Debit(nowMillis, credits))
        dailyCredits += credits
        return true
    }
}
