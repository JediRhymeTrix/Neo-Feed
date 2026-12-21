package com.saulhdev.feeder.data.weather

import android.content.Context
import androidx.work.*
import com.saulhdev.feeder.data.content.FeedPreferences
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.koin.core.context.GlobalContext

internal const val WEATHER_WORK = "neo_weather_hourly"

internal fun weatherWork(wifiOnly: Boolean) =
    PeriodicWorkRequestBuilder<WeatherWorker>(1, TimeUnit.HOURS)
        .setConstraints(Constraints.Builder().setRequiredNetworkType(
            if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
        ).build()).build()

// Application startup covers an overlay-only process. UPDATE preserves the existing cadence.
internal fun scheduleWeather(manager: WorkManager, prefs: FeedPreferences) =
    CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
        combine(prefs.weatherProvider.get(), prefs.syncOnlyOnWifi.get()) { enabled, wifi ->
            if (enabled) wifi else null
        }.distinctUntilChanged().collect { wifi ->
            if (wifi == null) manager.cancelUniqueWork(WEATHER_WORK)
            else manager.enqueueUniquePeriodicWork(WEATHER_WORK, ExistingPeriodicWorkPolicy.UPDATE, weatherWork(wifi))
        }
    }

class WeatherWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        GlobalContext.get().get<WeatherRepository>().syncBackground()
        // Transient failures retain the last reading. No unbounded WorkManager retries.
        return Result.success()
    }
}
