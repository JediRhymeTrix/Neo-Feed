package com.saulhdev.feeder.data.widgets

import java.io.IOException
import java.io.Reader
import java.io.PushbackReader
import java.io.PushbackInputStream
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

internal object MicroTileDefaults {
    val stockSymbols = listOf("NVDA", "AAPL", "MSFT", "AMZN", "GOOGL", "SPY")
    fun nflTeams(city: String): List<String> = when (city.trim().substringBefore(',').trim().lowercase(Locale.ROOT)) {
        "denver", "aurora", "boulder", "lakewood", "centennial", "littleton" -> listOf("DEN")
        "houston" -> listOf("HOU")
        "dallas", "arlington", "fort worth" -> listOf("DAL")
        "seattle" -> listOf("SEA")
        "san francisco", "santa clara" -> listOf("SF")
        "los angeles", "inglewood" -> listOf("LA", "LAC")
        "new york", "east rutherford" -> listOf("NYG", "NYJ")
        "boston", "foxborough" -> listOf("NE")
        "miami" -> listOf("MIA")
        "chicago" -> listOf("CHI")
        "philadelphia" -> listOf("PHI")
        "kansas city" -> listOf("KC")
        "buffalo" -> listOf("BUF")
        "las vegas" -> listOf("LV")
        "baltimore" -> listOf("BAL")
        "atlanta" -> listOf("ATL")
        else -> listOf("DEN", "KC", "PHI")
    }
}

internal data class NflGame(
    val id: String,
    val date: LocalDate,
    val kickoff: Instant?,
    val away: String,
    val home: String,
    val awayScore: Int?,
    val homeScore: Int?,
) {
    val scored get() = awayScore != null && homeScore != null
}
internal data class NflGames(val upcoming: List<NflGame>, val recent: List<NflGame>)

internal class NflverseSchedule(private val client: OkHttpClient) {
    suspend fun games(teams: Set<String>): NflGames = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(
            "https://github.com/nflverse/nflverse-data/releases/download/schedules/games.csv.gz"
        ).build()
        val call = client.newCall(request)
        call.timeout().timeout(18, TimeUnit.SECONDS)
        call.execute().use { response ->
            if (!response.isSuccessful) throw IOException("NFL schedule unavailable.")
            val stream = PushbackInputStream(response.body.byteStream(), 2)
            val one = stream.read()
            val two = stream.read()
            if (two >= 0) stream.unread(two)
            if (one >= 0) stream.unread(one)
            val decoded = if (one == 0x1f && two == 0x8b) GZIPInputStream(stream) else stream
            decoded.bufferedReader().use { parseNflSchedule(it, teams, Instant.now()) }
        }
    }
}

internal fun parseNflSchedule(reader: Reader, teams: Set<String>, now: Instant): NflGames {
    val rows = CsvRows(reader)
    val column = rows.next()?.map { it.removePrefix("\uFEFF") }?.withIndex()
        ?.associate { it.value to it.index }.orEmpty()
    require(column.keys.containsAll(setOf("game_id", "gameday", "gametime", "away_team", "home_team", "away_score", "home_score")))
    val east = ZoneId.of("America/New_York")
    val today = now.atZone(east).toLocalDate()
    val upcoming = mutableListOf<NflGame>()
    val scores = mutableListOf<NflGame>()
    repeat(30_001) {
        val row = rows.next() ?: return NflGames(
            upcoming.distinctBy { it.id }.sortedBy { it.kickoff ?: it.date.atStartOfDay(east).toInstant() }.take(8),
            scores.distinctBy { it.id }.sortedByDescending { it.kickoff ?: it.date.atStartOfDay(east).toInstant() }.take(8),
        )
        fun at(key: String) = row.getOrElse(column.getValue(key)) { "" }.trim()
        val away = at("away_team"); val home = at("home_team")
        if (away !in teams && home !in teams) return@repeat
        val date = runCatching { LocalDate.parse(at("gameday")) }.getOrNull() ?: return@repeat
        if (date.isBefore(today.minusDays(120))) return@repeat
        val time = runCatching { LocalTime.parse(at("gametime")).atDate(date).atZone(east).toInstant() }.getOrNull()
        val g = NflGame(at("game_id"), date, time, away, home, at("away_score").toIntOrNull(), at("home_score").toIntOrNull())
        if (g.scored && !date.isAfter(today)) scores.add(g)
        else if (!g.scored && !date.isBefore(today)) upcoming.add(g)
    }
    throw IOException("NFL schedule exceeded the expected size.")
}

private class CsvRows(reader: Reader) {
    private val input = PushbackReader(reader, 1)
    fun next(): List<String>? {
        val row = mutableListOf<String>(); val field = StringBuilder()
        var started = false; var quoted = false
        fun finish(): List<String> { row.add(field.toString()); return row }
        while (true) {
            val value = input.read()
            if (value < 0) {
                if (quoted) throw IOException("Incomplete quoted CSV field.")
                return if (started) finish() else null
            }
            started = true
            val ch = value.toChar()
            if (quoted && ch == '"') {
                val next = input.read()
                if (next == '"'.code) field.append('"')
                else { quoted = false; if (next >= 0) input.unread(next) }
            } else if (quoted) field.append(ch)
            else when (ch) {
                '"' -> if (field.isEmpty()) quoted = true else field.append(ch)
                ',' -> { finish(); field.setLength(0) }
                '\r', '\n' -> {
                    if (ch == '\r') {
                        val next = input.read()
                        if (next >= 0 && next != '\n'.code) input.unread(next)
                    }
                    return finish()
                }
                else -> field.append(ch)
            }
            if (field.length > 32_768 || row.size > 256) throw IOException("Unexpected CSV row size.")
        }
    }
}

internal data class StockQuote(
    val price: Double,
    val percent: Double?,
    val asOf: Instant,
    val change: Double? = null,
    val open: Double? = null,
    val high: Double? = null,
    val low: Double? = null,
    val previousClose: Double? = null,
)
internal class FinnhubQuotes(client: OkHttpClient) {
    private val safeClient = client.newBuilder().followRedirects(false).followSslRedirects(false).build()
    suspend fun quote(symbol: String, key: String): StockQuote = withContext(Dispatchers.IO) {
        require(Regex("[A-Z0-9][A-Z0-9.-]{0,11}").matches(symbol))
        require(Regex("[A-Za-z0-9_-]{1,128}").matches(key))
        val url = "https://finnhub.io/api/v1/quote".toHttpUrl().newBuilder().addQueryParameter("symbol", symbol).build()
        val request = Request.Builder().url(url).header("X-Finnhub-Token", key).build()
        val call = safeClient.newCall(request)
        call.timeout().timeout(8, TimeUnit.SECONDS)
        call.execute().use { response ->
            check(response.isSuccessful) { "Quote unavailable." }
            val p = JSONObject(response.body.string())
            val price = p.optDouble("c")
            val time = p.optLong("t")
            check(price.isFinite() && price > 0 && time > 0) { "No quote available." }
            fun priceField(key: String) = p.optDouble(key).takeIf { it.isFinite() && it > 0 }
            StockQuote(
                price, p.optDouble("dp").takeIf { it.isFinite() }, Instant.ofEpochSecond(time),
                p.optDouble("d").takeIf { it.isFinite() },
                open = priceField("o"), high = priceField("h"), low = priceField("l"),
                previousClose = priceField("pc"),
            )
        }
    }
}
