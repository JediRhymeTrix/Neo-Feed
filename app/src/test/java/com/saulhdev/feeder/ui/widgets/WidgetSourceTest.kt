package com.saulhdev.feeder.ui.widgets

import android.app.Application
import com.saulhdev.feeder.data.widgets.*
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ResolveInfo
import android.net.Uri
import org.robolectric.Shadows.shadowOf
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import com.saulhdev.feeder.R
import com.saulhdev.feeder.data.content.FeedPreferences
import com.saulhdev.feeder.data.weather.*
import org.junit.runner.RunWith
import com.saulhdev.feeder.ui.weather.*
import com.saulhdev.feeder.utils.LocationHelper
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.*
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode


@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w600dp-h1100dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetSourceTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val weather = WeatherData("Denver", 11.0, 11.0, 1, 45, 10.0, 0.0, true, 12.0, 5.0,
        lastUpdatedMillis = 1700000000000, fetchedMillis = 1700000030000, providerMillis = 1699999900000,
        providerId = OPEN_METEO_ID, latitude = 39.74, longitude = -104.99, cached = true)
    private val game = NflGame("g", java.time.LocalDate.of(2026,1,10), null, "BUF", "DEN", null, null, "401123456")

    @Test fun deviceLocationWorkerUsesOnlyRecentSavedFix() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        org.robolectric.Shadows.shadowOf(context).grantPermissions(android.Manifest.permission.ACCESS_COARSE_LOCATION)
        org.robolectric.Shadows.shadowOf(context.getSystemService(android.location.LocationManager::class.java))
            .setLocationEnabled(true)
        val calls = AtomicInteger()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            assertEquals("api.open-meteo.com", request.url.host)
            val n = calls.incrementAndGet()
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .code(if (n == 3) 503 else 200).message("test")
                .body("""{"current":{"temperature_2m":17,"weather_code":1,"time":"2026-01-01T04:00"},"timezone":"UTC"}""".toResponseBody()).build()
        }.build()
        val koin = startKoin {
            modules(FeedPreferences.prefsModule, module {
                single<Context> { context }
                single { client }
            })
        }.koin
        try {
            val prefs = koin.get<FeedPreferences>()
            val fix = weather.lastUpdatedMillis
            var now = fix + 3700000L
            context.getSharedPreferences("weather_cache_v2", Context.MODE_PRIVATE).edit()
                .putString("cached_city", "").putString("unit", prefs.weatherUnit.getValue())
                .putString("provider", prefs.weatherProvider.getValue2()).putLong("last_fetch_time", fix)
                .putString("cached_weather", kotlinx.serialization.json.Json.encodeToString(weather.copy(locationTime = fix)))
                .apply()
            fun repo() = WeatherRepository(prefs, LocationHelper(context), OpenMeteoProvider(),
                OWMWeatherProvider(), NwsWeatherProvider()) { now }
            fun run() = repo().let {
                runBlocking { it.syncBackground() }
                (it.weatherState.value as WeatherState.Success).weather
            }
            val lm = org.robolectric.Shadows.shadowOf(context.getSystemService(android.location.LocationManager::class.java))
            lm.setProviderEnabled("network", false)
            lm.setProviderEnabled("fused", false)
            lm.setProviderEnabled("gps", true)
            assertTrue(LocationHelper(context).isLocationEnabled())
            fun manualReload(repository: WeatherRepository) {
                val job = repository.refreshWeather(manual = true)
                compose.waitUntil(10000) {
                    org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
                    job.isCompleted
                }
            }
            val manual = repo()
            manualReload(manual)
            val changed = (manual.weatherState.value as WeatherState.Success).weather
            assertEquals("Manual refresh should reach the provider even without a new fix", 1, calls.get())
            assertEquals(17.0, changed.temperature, 0.0)
            assertEquals(now, changed.lastUpdatedMillis)
            assertTrue(changed.previousLocation)
            assertEquals(fix, changed.locationTime)
            assertEquals(1767240000000L, changed.providerMillis)
            assertTrue(run().cached)
            assertEquals(1, calls.get())
            now += 3700000L
            val same = run()
            assertEquals(changed.lastUpdatedMillis, same.lastUpdatedMillis)
            assertEquals(now, same.fetchedMillis)
            now += 3700000L
            val failed = run()
            assertNotNull(failed.failure)
            assertEquals(same.fetchedMillis, failed.fetchedMillis)
            now += 86400000L
            assertTrue(run().failure!!.contains("location"))
            val expired = repo()
            manualReload(expired)
            assertTrue((expired.weatherState.value as WeatherState.Success).weather.failure!!.contains("Location"))
            assertEquals(3, calls.get())
        } finally { stopKoin() }
    }

    @Test fun linksAndPersistentTimes() {
        assertTrue(weather.copy(providerId = NWS_ID).forecastSource()!!.url.contains("MapClick.php?lat=39.74&lon=-104.99"))
        assertEquals("https://openweathermap.org/city/123", weather.copy(providerId = OPEN_WEATHER_ID, weatherCityId = 123).forecastSource()!!.url)
        assertNull(weather.copy(latitude = null).forecastSource())
        assertNull(quoteSource("A?token=x", "finnhub"))
        assertTrue(quoteSource("AAPL", STOCK_PROVIDER_TWELVE_DATA)!!.url.endsWith("/aapl"))
        assertTrue(sportsSource(null, "DEN")!!.url.endsWith("/den"))
        assertTrue(localStamp(1700000000000, java.time.ZoneId.of("Asia/Kolkata")).contains("03:43:20"))
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val data = NflGames(listOf(game), emptyList())
        TrackerCache(context).saveGames("DEN", SavedData(data, 12, 15))
        val disk = TrackerCache(context)
        assertNull(disk.games("KC"))
        assertEquals(SavedData(data, 12, 20), disk.games("DEN").refresh(data, 20))
    }

    @Test fun weatherFooterFollowsForecastsAndOpensCityFromBothWindows() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setTheme(R.style.AppTheme)
        val forecast = weather.copy(
            source = "OpenWeather", providerId = OPEN_WEATHER_ID, weatherCityId = 123,
            previousLocation = true, failure = "HTTP 429",
            hourly = listOf(HourlyWeather("13:00", 17.0, 1)),
            daily = listOf(DailyOutlook("2026-06-02", 22.0, 10.0, null)),
        )
        val url = "https://openweathermap.org/city/123"
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        shadowOf(activity.packageManager).addResolveInfoForIntent(intent, ResolveInfo().apply {
            activityInfo = ActivityInfo().apply {
                packageName = activity.packageName
                name = "Browser"
                applicationInfo = activity.applicationInfo
                exported = true
            }
            isDefault = true
        })
        for (anchor in listOf(null, activity.window.decorView)) {
            WeatherDialogHelper.showDetails(activity, { WeatherState.Success(forecast) },
                { lightColorScheme() }, { anchor != null }, anchor)
            fun top(text: String) = compose.onNodeWithText(text, substring = true).getUnclippedBoundsInRoot().top
            val daily = activity.getString(R.string.weather_max_min, "22°C", "10°C")
            val order = listOf("HTTP 429", "13:00", daily, "Last updated", "Last successful check",
                "Provider time", "Cached forecast · Last known area", "OpenWeather").map { top(it) }
            assertTrue(order.zipWithNext().all { (first, second) -> first < second })
            compose.onNodeWithText("OpenWeather forecast").assertDoesNotExist()
            compose.onNodeWithText("OpenWeather").assertHasClickAction().performScrollTo().performClick()
            val opened = shadowOf(activity.application).nextStartedActivity
            assertEquals(Intent.ACTION_VIEW, opened.action)
            assertEquals(url, opened.dataString)
            org.robolectric.shadows.ShadowDialog.getLatestDialog().dismiss()
            compose.waitForIdle()
        }
        activity.finish()
    }

    @Test fun weatherFooterKeepsProviderAttributionAndHonestFallbacks() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setTheme(R.style.AppTheme)
        val nws = weather.copy(providerId = NWS_ID, source = "NWS · hourly forecast")
        WeatherDialogHelper.showDetails(activity, { WeatherState.Success(nws.copy(latitude = null)) },
            { lightColorScheme() }, { false })
        compose.onNodeWithText("Forecast starts", substring = true).assertExists()
        compose.onNodeWithText("NWS · hourly forecast · Source link unavailable").assertHasNoClickAction()
        assertEquals(nws.source, nws.forecastSource()!!.label)
        val fallback = weather.copy(providerId = OPEN_WEATHER_ID, source = "OpenWeather").forecastSource()!!
        assertEquals("Forecast via Open-Meteo", fallback.label)
        assertTrue(fallback.url.startsWith("https://open-meteo.com/"))
        org.robolectric.shadows.ShadowDialog.getLatestDialog().dismiss()
        activity.finish()
    }

    @Test fun detailWindowsShowSourceAndLocalTime() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setTheme(R.style.AppTheme)
        val palette = lightColorScheme()
        fun checkWindow(label: String, time: String) {
            compose.onNodeWithText(time, substring = true).assertExists()
            compose.onNodeWithText(label).assertHasClickAction()
            org.robolectric.shadows.ShadowDialog.getLatestDialog().dismiss()
            compose.waitForIdle()
        }
        for (anchor in listOf(null, activity.window.decorView)) {
            val frosted = anchor != null
            WeatherDialogHelper.showDetails(activity, { WeatherState.Success(weather) }, { palette }, { frosted }, anchor)
            compose.onNodeWithText("Last successful check", substring = true).assertExists()
            compose.onNodeWithText("Provider time", substring = true).assertExists()
            checkWindow("Open-Meteo", localStamp(weather.lastUpdatedMillis))
            val sport = MicroTile("DEN", "", "", details = MicroTileDetails.Sports(game, false),
                updated = weather.lastUpdatedMillis, fetched = weather.fetchedMillis, failed = true)
            showMicroTileDetails(activity, sport, palette, frosted, anchor)
            compose.onNodeWithText("Refresh failed", substring = true).assertExists()
            checkWindow("ESPN game", localStamp(weather.lastUpdatedMillis))
            showMicroTileDetails(activity, MicroTile("MSFT", "", "", details = MicroTileDetails.Stock(null, false)),
                palette, frosted, anchor)
            checkWindow("Yahoo Finance · MSFT", "Never updated")
            (localDoodleView(activity, frosted = { frosted }) as ViewGroup).getChildAt(0).performClick()
            checkWindow("How Neo Feed draws this artwork", "Artwork generated")
        }
        activity.finish()
    }
}
