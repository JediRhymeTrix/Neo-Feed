package com.saulhdev.feeder.manager.service

import android.app.Service
import android.content.res.Configuration
import android.os.SystemClock
import com.google.android.libraries.gsa.d.a.OverlayController
import com.google.android.libraries.gsa.d.a.OverlaysController

class ConfigurationOverlayController(private val service: Service) : OverlaysController(service) {

    private data class SavedFeed(val session: OverlayFeedSession, val recordedAt: Long)
    private val sessions = LinkedHashMap<String, SavedFeed>()

    private fun takeSession(launcher: String) = sessions.remove(launcher)
        ?.takeIf { SystemClock.elapsedRealtime() - it.recordedAt <= 300_000L }?.session

    private fun storeSession(launcher: String, session: OverlayFeedSession) {
        sessions.remove(launcher)
        sessions[launcher] = SavedFeed(session, SystemClock.elapsedRealtime())
        while (sessions.size > 4) sessions.remove(sessions.keys.first())
    }

    override fun createController(
        configuration: Configuration?,
        serverVersion: Int,
        clientVersion: Int
    ): OverlayController {
        val context = if (configuration != null) service.createConfigurationContext(configuration) else service
        return OverlayView(
            context, configuration?.uiMode ?: Configuration.UI_MODE_NIGHT_UNDEFINED,
            ::takeSession, ::storeSession,
        )
    }
}
