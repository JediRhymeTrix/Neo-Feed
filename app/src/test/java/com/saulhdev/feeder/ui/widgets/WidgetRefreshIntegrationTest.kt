package com.saulhdev.feeder.ui.widgets

import android.app.Application
import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.collectAsState
import androidx.recyclerview.widget.StaggeredGridLayoutManager
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.saulhdev.feeder.ui.components.PullToRefreshLazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.core.view.allViews
import androidx.core.view.drawToBitmap
import com.saulhdev.feeder.R
import com.saulhdev.feeder.data.content.FeedPreferences
import com.saulhdev.feeder.data.weather.*
import com.saulhdev.feeder.manager.service.*
import com.saulhdev.feeder.ui.pages.FeedReloadItem
import com.saulhdev.feeder.ui.weather.*
import com.saulhdev.feeder.utils.LocationHelper
import java.time.Duration
import java.time.ZonedDateTime
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w600dp-h1100dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetRefreshIntegrationTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    @After fun cleanup() {
        scope.cancel()
        stopKoin()
    }

    @Test fun failedRefreshIsReportedOnlyInLiveDetailsAndReloadRecovers() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setTheme(R.style.AppTheme)
        val context = activity.applicationContext
        val forecasts = AtomicInteger()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val response = Response.Builder().request(request).protocol(Protocol.HTTP_1_1).message("test")
            if (request.url.host == "geocoding-api.open-meteo.com") {
                response.code(200).body("""{"results":[{"name":"Denver","latitude":39.74,"longitude":-104.98}]}""".toResponseBody())
            } else {
                assertEquals("api.open-meteo.com", request.url.host)
                val n = forecasts.incrementAndGet()
                response.code(when (n) { 1 -> 503; 3 -> 429; else -> 200 })
                    .body("""{"current":{"temperature_2m":${10 + n},"weather_code":1}}""".toResponseBody())
            }
            response.build()
        }.build()
        val koin = startKoin {
            modules(FeedPreferences.prefsModule, module {
                single<Context> { context }
                single { client }
            })
        }.koin
        val prefs = koin.get<FeedPreferences>()
        prefs.weatherCity.setValue("Denver")
        prefs.showSportsTiles.setValue(false)
        prefs.showStockTiles.setValue(false)
        var now = 1700000000000L
        val weather = WeatherRepository(prefs, LocationHelper(context), OpenMeteoProvider(),
            OWMWeatherProvider(), NwsWeatherProvider()) { now }
        val refresh = widgetRefresh(prefs, weather, MicroTileRepository(context, client) { "" }) {}
        val palette = lightColorScheme()
        val launcher = activity.layoutInflater.inflate(R.layout.widget_weather_header, null) as FrameLayout
        val renderer = OverlayWeatherCard(launcher, {
            WeatherDialogHelper.showDetails(activity, { weather.weatherState.collectAsState().value },
                { palette }, { false }, launcher, reload = { weather.refreshWeather(manual = true) })
        }, {})
        overlayWeather(prefs, weather).onEach {
            renderer.bind(true, false, it.state, palette, weatherBaseline("auto", 360, 1f), 360, 1f)
        }.launchIn(scope)
        activity.setContent { MaterialTheme { WeatherWidget(prefs = prefs, weatherRepo = weather) } }
        fun app() = activity.window.decorView.allViews.filterIsInstance<WeatherHost>().first()
        fun View.labels() = allViews.filterIsInstance<TextView>().joinToString { it.text }
        fun awaitCards(label: String) = compose.waitUntil(10000) {
            compose.waitForIdle()
            label in launcher.labels() && activity.window.decorView.allViews.filterIsInstance<WeatherHost>()
                .any { label in it.labels() }
        }
        fun reload() = compose.onNodeWithText(activity.getString(R.string.action_reload)).performClick()
        fun close() = compose.onNodeWithText(activity.getString(android.R.string.ok)).performClick()
        refresh.request()
        awaitCards(activity.getString(R.string.weather_unavailable))
        compose.runOnIdle { app().performClick() }
        compose.onNodeWithText("HTTP 503", substring = true).assertExists()
        compose.onNodeWithText("Never updated").assertExists()
        compose.onNodeWithText("Open-Meteo").assertHasClickAction()
        reload()
        awaitCards("12°C")
        compose.onNodeWithText("HTTP 503", substring = true).assertDoesNotExist()
        close()
        now += 10000
        ShadowSystemClock.advanceBy(Duration.ofSeconds(10))
        handleOverlayAction(overlayMenuItems().first(), refresh) { fail(it) }
        compose.waitUntil(10000) { (weather.weatherState.value as? WeatherState.Success)?.weather?.failure != null }
        awaitCards("12°C")
        for (view in listOf(app(), launcher)) {
            assertFalse(view.labels().contains("Cached"))
            assertFalse(view.labels().contains("429"))
        }
        compose.runOnIdle { launcher.performClick() }
        compose.onNodeWithText("Open-Meteo").assertHasClickAction()
        compose.onNodeWithText("Open-Meteo forecast").assertDoesNotExist()
        compose.onNodeWithText("Cached forecast", substring = true).assertExists()
        compose.onNodeWithText("HTTP 429", substring = true).assertExists()
        compose.onNodeWithText(localStamp(1700000000000L), substring = true).assertExists()
        reload()
        awaitCards("14°C")
        compose.onNodeWithText("Cached forecast", substring = true).assertDoesNotExist()
        compose.onNodeWithText(localStamp(now), substring = true).assertExists()
        assertEquals(4, forecasts.get())
        close()
        activity.finish()
    }

    @Test fun enabledCardsReceiveNewSnapshotsFromEitherHost() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setTheme(R.style.AppTheme)
        val context = activity.applicationContext
        var now = ZonedDateTime.parse("2026-02-28T23:59:00Z")
        val delayed = java.util.concurrent.CountDownLatch(1)
        val forecasts = AtomicInteger()
        val quotes = AtomicInteger()
        val schedules = AtomicInteger()
        val articles = AtomicInteger()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            var code = 200
            val body = when (request.url.host) {
                "geocoding-api.open-meteo.com" ->
                    """{"results":[{"name":"${request.url.queryParameter("name")}","latitude":39.74,"longitude":-104.99}]}"""
                "api.open-meteo.com" -> {
                    val n = forecasts.incrementAndGet()
                    if (n == 4) code = 503
                    if (n == 7) delayed.await(10, java.util.concurrent.TimeUnit.SECONDS)
                    """{"current":{"temperature_2m":${10 + n},"weather_code":1}}"""
                }
                "api.weather.gov" -> if (request.url.encodedPath.startsWith("/points/"))
                    """{"properties":{"forecastHourly":"https://api.weather.gov/hourly"}}"""
                else """{"properties":{"periods":[{"temperature":25,"temperatureUnit":"C"}]}}"""
                "finnhub.io" -> {
                    val n = quotes.incrementAndGet()
                    if (n == 3) code = 429
                    """{"c":${700 + n},"t":1700000000}"""
                }
                "github.com" -> {
                    val n = schedules.incrementAndGet()
                    if (n == 4) code = 503
                    val away = listOf("BUF", "DAL", "KC", "MIA", "LAR", "SEA", "DET", "DEN")[n - 1]
                    "game_id,gameday,gametime,away_team,home_team,away_score,home_score\n" +
                        "g1,2099-01-10,16:25,$away,DEN,,\n"
                }
                else -> error("Unexpected provider")
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .code(code).message("fixture").body(body.toResponseBody()).build()
        }.build()
        val koin = startKoin {
            modules(FeedPreferences.prefsModule, module {
                single<Context> { context }
                single { client }
            })
        }.koin
        val prefs = koin.get<FeedPreferences>()
        prefs.weatherCity.setValue("Denver")
        prefs.showSportsTiles.setValue(true)
        prefs.showStockTiles.setValue(true)
        prefs.widgetTeams.setValue("DEN")
        prefs.widgetSymbols.setValue("MSFT")
        prefs.showLocalDoodle.setValue(true)
        assertTrue(prefs.weatherProvider.getValue())
        val weather = WeatherRepository(prefs, LocationHelper(context), OpenMeteoProvider(),
            OWMWeatherProvider(), NwsWeatherProvider()) { now.toInstant().toEpochMilli() }
        val model = MicroTileRepository(context, client) { "fixture" }
        val refresh = widgetRefresh(prefs, weather, model, { now }) { articles.incrementAndGet() }
        koin.loadModules(listOf(module { single { refresh } }))
        val overlay = activity.layoutInflater.inflate(R.layout.overlay_layout, null) as ViewGroup
        val card = overlay.findViewById<FrameLayout>(R.id.weather_card)
        val renderer = OverlayWeatherCard(card, {}, {})
        val palette = lightColorScheme()
        val trackers = overlay.findViewById<LinearLayout>(R.id.overlay_micro_tiles)
        overlayWeather(prefs, weather).onEach {
            renderer.bind(it.enabled, it.permissionDismissed, it.state, palette,
                weatherBaseline(it.densityMode, 540, 1f), 540, 1f)
        }.launchIn(scope)
        overlayTiles(prefs, weather, model).onEach {
            renderOverlayTiles(activity, trackers, it, -1, palette, 0xff000000.toInt(), 0xff444444.toInt())
        }.launchIn(scope)
        val art = overlay.findViewById<LinearLayout>(R.id.overlay_daily_doodle)
        refresh.today.onEach {
            art.removeAllViews()
            art.addView(localDoodleView(activity, now = refresh.now))
        }.launchIn(scope)
        val grid = StaggeredGridLayoutManager(1, StaggeredGridLayoutManager.VERTICAL)
        bindOverlayControls(overlay, grid, refresh, scope, { false }, {})
        val root = activity.window.decorView as ViewGroup
        activity.setContent {
            MaterialTheme {
                Column {
                    FeedReloadItem(refresh) {}
                    PullToRefreshLazyColumn(onRefresh = { refresh.request() }, content = {
                        item { DailyDoodle(prefs = prefs) }
                        item { WeatherWidget(prefs = prefs, weatherRepo = weather) }
                        item { MicroTileRow(prefs, model, weather) }
                    })
                }
            }
        }
        fun ViewGroup.has(label: String) = allViews.filterIsInstance<TextView>().any { label in it.text }
        fun awaitUi(predicate: () -> Boolean) {
            compose.waitUntil(10_000) {
                compose.waitForIdle()
                predicate()
            }
        }
        fun rendered(temp: Int, price: Int, away: String) {
            try {
                awaitUi {
                    root.has("$temp°C") && card.has("$temp°C") && trackers.has("$price") && trackers.has(away)
                }
            } catch (error: ComposeTimeoutException) {
                fun ViewGroup.labels() = allViews.filterIsInstance<TextView>().map { it.text }.toList()
                fail("Expected $temp/$price/$away, got ${root.labels()} ${card.labels()} ${trackers.labels()}, calls $forecasts/$quotes/$schedules")
            }
            compose.onNode(hasText("$price", substring = true) and hasClickAction()).assertIsDisplayed()
            compose.onNode(hasText(away, substring = true) and hasClickAction()).assertIsDisplayed()
        }
        fun artwork(host: ViewGroup) = compose.runOnIdle {
            val v = host.allViews.first { it.contentDescription == activity.getString(R.string.daily_artwork_description) }
            v.layout(0, 0, 300, 80)
            v.drawToBitmap().getPixel(150, 5)
        }
        fun advance(minutes: Long) {
            now = now.plusMinutes(minutes)
            ShadowSystemClock.advanceBy(Duration.ofMinutes(minutes))
        }
        fun overlayReload() = handleOverlayAction(overlayMenuItems().first(), refresh) { fail(it) }
        fun appReload() = compose.onNodeWithText(activity.getString(R.string.action_reload)).performClick()
        val app = scope.launch { refresh.whileVisible() }
        val panel = scope.launch { refresh.whileVisible() }
        rendered(11, 701, "BUF")
        val oldApp = artwork(root)
        val oldOverlay = artwork(art)
        advance(2)
        appReload()
        overlayReload()
        rendered(12, 702, "DAL")
        assertNotEquals(oldApp, artwork(root))
        assertNotEquals(oldOverlay, artwork(art))
        assertEquals(1, articles.get())
        // A second user request within five minutes must reach the same provider.
        advance(1)
        overlayReload()
        rendered(13, 702, "KC")
        compose.waitUntil(5000) { quotes.get() == 3 }
        advance(16)
        appReload()
        rendered(13, 704, "KC")
        compose.waitUntil(5000) { forecasts.get() == 4 && schedules.get() == 4 }
        runBlocking { weather.refreshWeather().join() }
        val cache = context.getSharedPreferences("weather_cache_v2", Context.MODE_PRIVATE)
        assertEquals(13.0, (weather.weatherState.value as WeatherState.Success).weather.temperature, 0.0)
        assertTrue(cache.getString("cached_weather", "")!!.contains("\"temperature\":13"))
        assertEquals(4, forecasts.get())
        app.cancel()
        panel.cancel()
        advance(1)
        overlayReload()
        compose.waitUntil(5000) { articles.get() == 4 }
        rendered(15, 705, "KC")
        assertEquals(5, forecasts.get())
        assertEquals(4, schedules.get())
        advance(61)
        scope.launch { refresh.whileVisible() }
        rendered(16, 706, "LAR")
        assertEquals(4, articles.get())
        // A changed location must supersede an in-flight response and its cache metadata.
        advance(6)
        val old = weather.refreshWeather(manual = true)
        compose.waitUntil(5000) { forecasts.get() == 7 }
        prefs.weatherCity.setValue("Seattle")
        delayed.countDown()
        runBlocking { old.join() }
        awaitUi { card.has("Seattle") && root.has("18°C") }
        val disk = context.getSharedPreferences("weather_cache_v2", Context.MODE_PRIVATE)
        assertEquals("Seattle", disk.getString("cached_city", null))
        assertTrue(disk.getString("cached_weather", "")!!.contains("Seattle"))
        advance(6)
        compose.onNode(hasScrollToIndexAction()).performTouchInput { swipeDown() }
        rendered(19, 707, "SEA")
        advance(6)
        val swipe = overlay.findViewById<SwipeRefreshLayout>(R.id.swipe_to_refresh)
        swipe.measure(View.MeasureSpec.makeMeasureSpec(540, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY))
        swipe.layout(0, 0, 540, 720)
        pullOverlay(swipe)
        rendered(20, 708, "DET")
        compose.waitUntil(5000) { articles.get() == 6 }

        advance(1)
        prefs.weatherProvider.setValue(false)
        awaitUi { weather.weatherState.value == WeatherState.Idle }
        prefs.weatherProvider.setValue(true)
        awaitUi { card.has("21°C") && root.has("21°C") }
        assertEquals(11, forecasts.get())
        runBlocking { prefs.weatherProvider.setValue2(NWS_ID) }
        awaitUi { card.has("25°C") && root.has("25°C") }
        runBlocking { prefs.weatherProvider.setValue2(OPEN_METEO_ID) }
        awaitUi { card.has("22°C") && root.has("22°C") }
        assertEquals(12, forecasts.get())
        advance(61)
        runBlocking { weather.syncBackground() }
        awaitUi { card.has("23°C") && root.has("23°C") }
        runBlocking { weather.syncBackground() }
        assertEquals(13, forecasts.get())

        // A warm process restart must render the matching snapshot without another request.
        val restored = WeatherRepository(prefs, LocationHelper(context), OpenMeteoProvider(),
            OWMWeatherProvider(), NwsWeatherProvider()) { now.toInstant().toEpochMilli() }
        runBlocking { restored.refreshWeather().join() }
        assertEquals(23.0, (restored.weatherState.value as WeatherState.Success).weather.temperature, 0.0)
        assertEquals(13, forecasts.get())
        // Deliberate reload shortly after a good response. No config changes.
        now = now.plusSeconds(2)
        ShadowSystemClock.advanceBy(Duration.ofSeconds(2))
        appReload()
        awaitUi { root.has("24°C") && card.has("24°C") }
        assertEquals(14, forecasts.get())
        activity.finish()
    }
}
