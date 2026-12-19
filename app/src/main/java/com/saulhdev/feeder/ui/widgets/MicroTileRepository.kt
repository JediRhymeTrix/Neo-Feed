package com.saulhdev.feeder.ui.widgets

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.saulhdev.feeder.data.widgets.FinnhubQuotes
import com.saulhdev.feeder.data.widgets.MicroTileDefaults
import com.saulhdev.feeder.data.widgets.NflverseSchedule
import com.saulhdev.feeder.data.widgets.StockQuote
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient

@Suppress("DEPRECATION")
internal class MicroTileRepository(context: Context, client: OkHttpClient) {
    private val secretPrefs by lazy {
        val master = MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
        EncryptedSharedPreferences.create(
            context, "micro_tile_keys", master,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }
    private val version = MutableStateFlow(0)
    val keyVersion = version.asStateFlow()
    private val nfl = NflverseSchedule(client)
    private val stock = FinnhubQuotes(client)
    private val mutex = Mutex()
    private data class Cache(val key: String, val at: Long, val values: List<MicroTile>, val ttl: Long)
    private var cachedSports: Cache? = null
    private var cachedStocks: Cache? = null
    private val clock = DateTimeFormatter.ofPattern("MMM d, HH:mm").withZone(ZoneId.systemDefault())
    private val symbolPattern = Regex("[A-Z0-9][A-Z0-9.-]{0,11}")
    private val teamPattern = Regex("[A-Z]{2,3}")

    suspend fun setQuoteKey(raw: String): Boolean = withContext(Dispatchers.IO) {
        val key = raw.trim()
        if (key.isNotEmpty() && !Regex("[A-Za-z0-9_-]{1,128}").matches(key)) return@withContext false
        try {
            val editor = secretPrefs.edit()
            if (key.isBlank()) editor.remove("finnhub") else editor.putString("finnhub", key)
            if (!editor.commit()) return@withContext false
            mutex.withLock { cachedStocks = null; version.value += 1 }
            true
        } catch (_: Exception) { false }
    }

    fun preview(markets: Boolean, sports: Boolean, rawSymbols: String, rawTeams: String, city: String): List<MicroTile> =
        (if (markets) symbolList(rawSymbols).map { marketTile(it, null) } else emptyList()) +
            (if (sports) teamList(rawTeams, city).map { MicroTile(it, "NFL schedule", sportsUrl(it)) } else emptyList())

    suspend fun load(markets: Boolean, sports: Boolean, rawSymbols: String, rawTeams: String, city: String): List<MicroTile> =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val now = System.currentTimeMillis()
                val syms = symbolList(rawSymbols)
                val teams = teamList(rawTeams, city)
                val marketKey = syms.joinToString(",") + ":" + version.value
                val sportsKey = teams.joinToString(",")
                coroutineScope {
                    val m = async {
                        if (!markets) return@async emptyList()
                        cachedStocks?.takeIf { it.key == marketKey && now - it.at < it.ttl }?.let { return@async it.values }
                        val token = runCatching { secretPrefs.getString("finnhub", null) }.getOrNull()
                        val quotes = if (token.isNullOrBlank()) emptyMap() else coroutineScope {
                            syms.map { s -> async { s to attempt { stock.quote(s, token) } } }.map { it.await() }.toMap()
                        }
                        val rows = syms.sortedByDescending { quotes[it]?.percent?.let { n -> kotlin.math.abs(n) } ?: -1.0 }
                            .map { marketTile(it, quotes[it]) }
                        cachedStocks = Cache(marketKey, now, rows, 15 * 60_000L)
                        rows
                    }
                    val s = async {
                        if (!sports) return@async emptyList()
                        cachedSports?.takeIf { it.key == sportsKey && now - it.at < it.ttl }?.let { return@async it.values }
                        val results = attempt { nfl.games(teams.toSet()) }
                        val rows = results?.let { r ->
                            (r.upcoming.take(3) + r.recent.take(3)).map { g ->
                                val subtitle = if (g.scored) "${g.awayScore}–${g.homeScore} · posted"
                                else g.kickoff?.let(clock::format) ?: "${g.date} ET"
                                MicroTile("${g.away} @ ${g.home}", "$subtitle · nflverse", sportsUrl("${g.away} ${g.home}"))
                            }
                        }.orEmpty().ifEmpty {
                            teams.map { MicroTile(it, "NFL schedule · no current result", sportsUrl(it)) }
                        }
                        cachedSports = Cache(sportsKey, now, rows, if (results == null) 15 * 60_000L else 60 * 60_000L)
                        rows
                    }
                    m.await() + s.await()
                }
            }
        }

    private suspend inline fun <T> attempt(block: () -> T): T? = try { block() }
    catch (e: CancellationException) { throw e } catch (_: Exception) { null }

    private fun symbolList(raw: String) = split(raw, symbolPattern).ifEmpty { MicroTileDefaults.stockSymbols }.take(6)
    private fun teamList(raw: String, city: String) = split(raw, teamPattern).ifEmpty { MicroTileDefaults.nflTeams(city) }.take(6)
    private fun split(raw: String, pattern: Regex) = raw.split(',', '\n', ' ')
        .map { it.trim().uppercase(Locale.ROOT) }.filter { pattern.matches(it) }.distinct()

    private fun marketTile(symbol: String, quote: StockQuote?): MicroTile {
        val line = quote?.let {
            val price = String.format(Locale.US, "%.2f", it.price)
            val pct = it.percent?.let { n -> String.format(Locale.US, " %+.1f%%", n) }.orEmpty()
            "$price$pct · ${clock.format(it.asOf)} · Finnhub"
        } ?: "Watchlist · open quote"
        return MicroTile(symbol, line, "https://finance.yahoo.com/quote/$symbol/")
    }

    private fun sportsUrl(term: String) = "https://www.nfl.com/schedules/"
}
