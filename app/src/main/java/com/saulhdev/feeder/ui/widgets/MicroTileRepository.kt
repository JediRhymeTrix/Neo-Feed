package com.saulhdev.feeder.ui.widgets

import android.content.Context
import android.os.SystemClock
import com.saulhdev.feeder.data.widgets.TrackerCache
import com.saulhdev.feeder.data.widgets.SavedData
import com.saulhdev.feeder.data.widgets.refresh
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.saulhdev.feeder.data.widgets.FinnhubStockQuotes
import com.saulhdev.feeder.data.widgets.MicroTileDefaults
import com.saulhdev.feeder.data.widgets.NflverseSchedule
import com.saulhdev.feeder.data.widgets.STOCK_PROVIDER_FINNHUB
import com.saulhdev.feeder.data.widgets.STOCK_PROVIDER_TWELVE_DATA
import com.saulhdev.feeder.data.widgets.STOCK_SYMBOL_PATTERN
import com.saulhdev.feeder.data.widgets.StockCreditBudget
import com.saulhdev.feeder.data.widgets.StockQuote
import com.saulhdev.feeder.data.widgets.TwelveDataStockHistory
import com.saulhdev.feeder.data.widgets.isStockProviderKey
import com.saulhdev.feeder.data.widgets.stockProviderId
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient

/** Manual gestures shorten successful cache lifetimes only. Failures retain full backoff. */
internal fun trackerDue(now: Long, retryAt: Long, succeeded: Boolean, manual: Boolean, ttl: Long) =
    now >= retryAt || (manual && succeeded && now >= retryAt - ttl + 60_000L)

@Suppress("DEPRECATION")
internal class MicroTileRepository(
    context: Context, client: OkHttpClient,
    private val readKey: ((String) -> String?)? = null,
) {
    private val secretPrefs by lazy {
        val master = MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
        EncryptedSharedPreferences.create(
            context, "micro_tile_keys", master,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }
    private val saved = TrackerCache(context)
    private val version = MutableStateFlow(0)
    val snapshotVersion = version.asStateFlow()
    private val nfl = NflverseSchedule(client)
    private val finnhub = FinnhubStockQuotes(client)
    private val twelveData = TwelveDataStockHistory(client)
    private val stockCredits = mapOf(
        STOCK_PROVIDER_FINNHUB to StockCreditBudget(minuteLimit = 60, rollingDayLimit = Int.MAX_VALUE),
        STOCK_PROVIDER_TWELVE_DATA to StockCreditBudget(),
    )
    private val stocksMutex = Mutex()
    private val sportsMutex = Mutex()
    private val keys = MutableStateFlow(0)
    val keyVersion = keys.asStateFlow()
    private data class Cache(val key: String, val at: Long, val values: List<MicroTile>, val succeeded: Boolean) {
        val ttl get() = if (succeeded) SPORTS_CACHE_MILLIS else STOCK_CACHE_MILLIS
    }
    @Volatile private var cachedSports: Cache? = null
    private data class CachedStock(val reading: SavedData<StockQuote>?, val fetchedAt: Long, val retryAt: Long, val succeeded: Boolean)
    private data class StockCache(val hasKey: Boolean, val entries: Map<String, CachedStock> = emptyMap())
    // Always select the source first. Preview uses an immutable, provider-isolated snapshot.
    @Volatile private var stockCache = emptyMap<String, StockCache>()
    private val stockCooldownUntil = mutableMapOf<String, Long>()
    private val clock = DateTimeFormatter.ofPattern("MMM d, HH:mm").withZone(ZoneId.systemDefault())
    private val teamPattern = Regex("[A-Z]{2,3}")

    suspend fun setQuoteKey(raw: String, provider: String = STOCK_PROVIDER_FINNHUB): Boolean =
        withContext(Dispatchers.IO) {
            val source = stockProviderId(provider)
            val key = raw.trim()
            if (key.isNotEmpty() && !isStockProviderKey(source, key)) return@withContext false
            stocksMutex.withLock {
                try {
                    val stored = secretPrefs.getString(source, null)
                    if (stored == key.ifEmpty { null }) return@withLock true
                    val editor = secretPrefs.edit()
                    if (key.isBlank()) editor.remove(source) else editor.putString(source, key)
                    if (!editor.commit()) return@withLock false
                    stockCache = stockCache + (source to StockCache(hasKey = key.isNotEmpty()))
                    saved.saveStocks(source, emptyMap())
                    stockCooldownUntil.remove(source)
                    keys.update { it + 1 }
                    version.update { it + 1 }
                    true
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) { false }
            }
        }

    internal fun nextCheck(stocks: Boolean, symbols: String, provider: String): Long {
        val deadline = if (stocks) {
            val entries = stockCache[stockProviderId(provider)]?.entries
            symbolList(symbols).mapNotNull { entries?.get(it)?.retryAt }.minOrNull()
        } else cachedSports?.let { it.at + it.ttl }
        val remaining = deadline?.minus(SystemClock.elapsedRealtime()) ?: return STOCK_CACHE_MILLIS
        return if (remaining > 0) remaining else STOCK_CACHE_MILLIS
    }

    fun preview(
        markets: Boolean, sports: Boolean, rawSymbols: String, rawTeams: String, city: String,
        provider: String = STOCK_PROVIDER_FINNHUB,
    ): List<MicroTile> =
        (if (markets) stockRows(symbolList(rawSymbols), SystemClock.elapsedRealtime(), stockProviderId(provider)) else emptyList()) +
            (if (sports) {
                val teams = teamList(rawTeams, city)
                cachedSports?.takeIf { it.key == teams.joinToString(",") }?.values
                    ?: teams.map { scheduleTile(it, false) }
            } else emptyList())

    suspend fun load(
        markets: Boolean, sports: Boolean, rawSymbols: String, rawTeams: String, city: String,
        provider: String = STOCK_PROVIDER_FINNHUB,
        manual: Boolean = false,
        stillEnabled: () -> EnabledWidgets = { EnabledWidgets(false, markets, sports) },
    ): List<MicroTile> =
        withContext(Dispatchers.IO) {
            coroutineScope {
                val m = async {
                    if (!markets) return@async emptyList()
                    stocksMutex.withLock {
                        if (!stillEnabled().stocks) return@withLock emptyList()
                        val before = stockCache
                        val rows = loadStocks(symbolList(rawSymbols), stockProviderId(provider), manual)
                        if (before != stockCache) version.update { it + 1 }
                        rows
                    }
                }
                val s = async {
                    if (!sports) return@async emptyList()
                    sportsMutex.withLock {
                        if (!stillEnabled().sports) return@withLock emptyList()
                        val now = SystemClock.elapsedRealtime()
                        val teams = teamList(rawTeams, city)
                        val sportsKey = teams.joinToString(",")
                        val previous = cachedSports?.takeIf { it.key == sportsKey }
                        if (previous != null && !trackerDue(now, previous.at + previous.ttl,
                                previous.succeeded, manual, previous.ttl)) return@withLock previous.values
                        val results = attempt { nfl.games(teams.toSet()) }
                        if (!stillEnabled().sports) return@withLock emptyList()
                        if (results == null && previous != null) {
                            val stale = previous.values.map { it.copy(failed = true) }
                            cachedSports = previous.copy(at = SystemClock.elapsedRealtime(), succeeded = false, values = stale)
                            version.update { it + 1 }
                            return@withLock stale
                        }
                        val last = saved.games(sportsKey)
                        val data = if (results == null) last else last.refresh(results, System.currentTimeMillis())
                            .also { saved.saveGames(sportsKey, it) }
                        val rows = data?.data?.let { r ->
                            (r.upcoming.take(3) + r.recent.take(3)).map { g ->
                                val subtitle = if (g.scored) "${g.awayScore}–${g.homeScore} · posted"
                                else g.kickoff?.let(clock::format) ?: "${g.date} ET"
                                MicroTile("${g.away} @ ${g.home}", "$subtitle · nflverse", NFL_URL,
                                    details = MicroTileDetails.Sports(g, noResults = false))
                            }
                        }.orEmpty().ifEmpty {
                            teams.map { scheduleTile(it, true) }
                        }.map { it.copy(updated = data?.updated ?: 0, fetched = data?.fetched ?: 0, failed = results == null) }
                        cachedSports = Cache(sportsKey, SystemClock.elapsedRealtime(), rows, results != null)
                        version.update { it + 1 }
                        rows
                    }
                }
                m.await() + s.await()
            }
        }

    private suspend fun loadStocks(symbols: List<String>, source: String, manual: Boolean): List<MicroTile> {
        // These identifiers intentionally match each provider's independent encrypted legacy slot.
        val token = runCatching { if (readKey != null) readKey.invoke(source) else secretPrefs.getString(source, null) }
            .getOrNull()?.takeIf { isStockProviderKey(source, it) }
        val now = SystemClock.elapsedRealtime()
        if (token == null) {
            stockCache = stockCache + (source to StockCache(hasKey = false))
            return stockRows(symbols, now, source)
        }
        val existing = stockCache[source]?.entries.orEmpty().ifEmpty {
            val wall = System.currentTimeMillis()
            saved.stocks(source).filterValues {
                it.data.provider == source && wall - it.fetched in 0 until STOCK_STALE_MILLIS
            }.mapValues { (_, entry) ->
                val at = now - (wall - entry.fetched)
                CachedStock(entry, at, at + STOCK_CACHE_MILLIS, true)
            }
        }
        val requested = symbols.filter { symbol ->
            existing[symbol]?.let { trackerDue(now, it.retryAt, it.succeeded, manual, STOCK_CACHE_MILLIS) } ?: true
        }
        stockCache = stockCache + (source to StockCache(hasKey = true, entries = existing))
        if (requested.isNotEmpty() && now >= (stockCooldownUntil[source] ?: 0L) &&
            stockCredits.getValue(source).reserve(requested.size, now)) {
            val batch = attempt {
                if (source == STOCK_PROVIDER_TWELVE_DATA) twelveData.load(requested, token)
                else finnhub.load(requested, token)
            }
            val completed = SystemClock.elapsedRealtime()
            if (batch?.rateLimited == true) stockCooldownUntil[source] = completed + STOCK_CACHE_MILLIS
            val updated = existing.toMutableMap().apply {
                for (symbol in requested) {
                    val incoming = batch?.quotes?.get(symbol)?.takeIf { it.provider == source }
                    val previous = get(symbol)
                    put(symbol, CachedStock(
                        reading = if (incoming != null) previous?.reading.refresh(incoming, System.currentTimeMillis())
                            else previous?.reading,
                        fetchedAt = if (incoming != null) completed else previous?.fetchedAt ?: 0L,
                        retryAt = completed + STOCK_CACHE_MILLIS,
                        succeeded = incoming != null,
                    ))
                }
            }.entries.sortedByDescending { it.value.retryAt }.take(MAX_STOCK_CACHE_SYMBOLS)
                .associate { it.key to it.value }
            saved.saveStocks(source, updated.mapNotNull { (symbol, item) ->
                item.reading?.let { symbol to it }
            }.toMap())
            stockCache = stockCache + (source to StockCache(hasKey = true, entries = updated))
        }
        return stockRows(symbols, SystemClock.elapsedRealtime(), source)
    }

    private fun stockRows(symbols: List<String>, now: Long, source: String): List<MicroTile> {
        val snapshot = stockCache[source]
        return symbols.map { symbol ->
            val entry = if (snapshot?.hasKey == true) snapshot.entries[symbol]
                ?.takeIf { now - it.fetchedAt < STOCK_STALE_MILLIS } else null
            val data = entry?.reading
            marketTile(symbol, data?.data, snapshot?.hasKey, source)
                .copy(updated = data?.updated ?: 0, fetched = data?.fetched ?: 0, failed = entry?.succeeded == false)
        }
    }

    private suspend inline fun <T> attempt(block: () -> T): T? = try { block() }
    catch (e: CancellationException) { throw e } catch (_: Exception) { null }

    private fun symbolList(raw: String) = split(raw, STOCK_SYMBOL_PATTERN).ifEmpty { MicroTileDefaults.stockSymbols }.take(6)
    private fun teamList(raw: String, city: String) = split(raw, teamPattern).ifEmpty { MicroTileDefaults.nflTeams(city) }.take(6)
    private fun split(raw: String, pattern: Regex) = raw.split(',', '\n', ' ')
        .map { it.trim().uppercase(Locale.ROOT) }.filter { pattern.matches(it) }.distinct()

    private fun marketTile(symbol: String, quote: StockQuote?, hasKey: Boolean?, provider: String): MicroTile {
        return MicroTile(
            symbol, "", "https://finance.yahoo.com/quote/$symbol/",
            stock = stockTilePresentation(quote, clock),
            details = MicroTileDetails.Stock(quote, hasKey, provider),
        )
    }

    private fun scheduleTile(team: String, noResults: Boolean) = MicroTile(
        team, if (noResults) "NFL schedule · no current result" else "NFL schedule", NFL_URL,
        details = MicroTileDetails.Sports(game = null, noResults = noResults),
    )

    companion object {
        internal const val SPORTS_CACHE_MILLIS = 60L * 60_000L
        internal const val STOCK_CACHE_MILLIS = 15L * 60_000L
        private const val STOCK_STALE_MILLIS = 48L * 60L * 60_000L
        private const val MAX_STOCK_CACHE_SYMBOLS = 64
        private const val NFL_URL = "https://www.nfl.com/schedules/"
    }
}
