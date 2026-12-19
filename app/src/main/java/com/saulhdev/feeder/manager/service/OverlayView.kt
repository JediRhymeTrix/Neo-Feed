package com.saulhdev.feeder.manager.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.util.SparseIntArray
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.view.ContextThemeWrapper
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.drawable.toDrawable
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.google.android.libraries.gsa.d.a.OverlayController
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.saulhdev.feeder.MainActivity
import com.saulhdev.feeder.NeoApp
import com.saulhdev.feeder.R
import com.saulhdev.feeder.data.content.FeedPreferences
import com.saulhdev.feeder.data.entity.MenuItem
import com.saulhdev.feeder.data.entity.NeoTheme
import com.saulhdev.feeder.data.weather.WeatherCode
import com.saulhdev.feeder.data.weather.WeatherRepository
import com.saulhdev.feeder.data.weather.WeatherState
import com.saulhdev.feeder.manager.localrss.SyncRestClient
import com.saulhdev.feeder.ui.feed.FeedAdapter
import com.saulhdev.feeder.ui.navigation.Routes
import com.saulhdev.feeder.ui.theme.CardTheme
import com.saulhdev.feeder.ui.theme.OverlayThemeHolder
import com.saulhdev.feeder.ui.theme.resolveFeedColorScheme
import com.saulhdev.feeder.ui.theme.feedCardSurface
import com.saulhdev.feeder.ui.theme.resolveOverlayDarkMode
import com.saulhdev.feeder.ui.theme.displayFeedTitle
import com.saulhdev.feeder.ui.views.AbstractFloatingView
import com.saulhdev.feeder.ui.views.DialogMenu
import com.saulhdev.feeder.ui.views.FilterBottomSheet
import com.saulhdev.feeder.ui.weather.WeatherDialogHelper
import com.saulhdev.feeder.ui.widgets.MicroTile
import com.saulhdev.feeder.ui.widgets.MicroTileRepository
import com.saulhdev.feeder.ui.widgets.localDoodleView
import com.saulhdev.feeder.ui.widgets.renderOverlayTiles
import com.saulhdev.feeder.utils.LinearLayoutManagerWrapper
import com.saulhdev.feeder.utils.extensions.safeStartActivity
import com.saulhdev.feeder.utils.extensions.setCustomTheme
import com.saulhdev.feeder.viewmodels.ArticleListViewModel
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import org.koin.java.KoinJavaComponent.inject
import com.saulhdev.feeder.data.weather.windLabel
import com.saulhdev.feeder.data.weather.humidityLabel
import kotlin.math.roundToInt

class OverlayView(
    val context: Context,
    private val launcherUiMode: Int,
) :
    OverlayController(context, R.style.AppTheme, R.style.WindowTheme),
    KoinComponent,
    OverlayBridge.OverlayBridgeCallback {
    private lateinit var themeHolder: OverlayThemeHolder
    private lateinit var palette: ColorScheme
    private val microModel: MicroTileRepository by inject()
    private var microTiles = emptyList<MicroTile>()
    private var lastSystemDark: Boolean? = null
    private val syncScope = CoroutineScope(Dispatchers.IO) + CoroutineName("NeoFeedSync")
    private val mainScope = CoroutineScope(Dispatchers.Main)
    private val viewModel: ArticleListViewModel by inject(ArticleListViewModel::class.java)
    private val articles: SyncRestClient by inject(SyncRestClient::class.java)
    private val weatherRepo: WeatherRepository by inject(WeatherRepository::class.java)
    val prefs: FeedPreferences by inject()

    var bookmarkVisible = false
    private var bookmarkCollectJob: Job? = null
    private var pendingCloseOnResume = false
    private var drawerPanelBackgroundEnabled = false

    private lateinit var rootView: View
    private lateinit var adapter: FeedAdapter

    private val closeSystemDialogsReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                if (intent?.action == Intent.ACTION_CLOSE_SYSTEM_DIALOGS) {
                    closePanelIfNeeded(1)
                }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        rootView =
            View.inflate(
                ContextThemeWrapper(this, R.style.AppTheme),
                R.layout.overlay_layout,
                this.container,
            )
        val mainContainer = rootView.findViewById<ViewGroup>(R.id.overlay_root)
        AbstractFloatingView.container = mainContainer
        AbstractFloatingView.closeAllOpenViews(context)

        themeHolder = OverlayThemeHolder(this)
        initInsets()
        initRecyclerView()
        initHeader()
        initWeather()
        updateTheme()
        initMicroTiles()
        mainScope.launch {
            combine(prefs.showLocalDoodle.get(), prefs.showGoogleShortcuts.get(), ::Pair)
                .collect { (doodle, links) ->
                    rootView.findViewById<LinearLayout>(R.id.overlay_daily_doodle).apply {
                        removeAllViews()
                        visibility = if (doodle || links) View.VISIBLE else View.GONE
                        if (doodle || links) addView(localDoodleView(context, doodle, links))
                    }
                }
        }

        syncScope.launch {
            viewModel.articleListState.collect { state ->
                if (!bookmarkVisible) {
                    mainScope.launch {
                        adapter.replace(state.articles)
                        rootView
                            .findViewById<SwipeRefreshLayout>(R.id.swipe_to_refresh)
                            .isRefreshing = state.isSyncing
                    }
                }
            }
        }
        mainScope.launch {
            combine(prefs.appTheme.get(), prefs.followLauncherNightMode.get(), prefs.frostedSurfaces.get(), ::Triple)
                .collect { (theme, followLauncher, frosted) -> updateTheme(theme, followLauncher, frosted) }
        }
        mainScope.launch {
            prefs.overlayTransparency.get().collect { applyBackgrounds(it) }
        }
        mainScope.launch {
            prefs.feedTitle.get().collect {
                rootView.findViewById<TextView>(R.id.header_title).text =
                    displayFeedTitle(it, context.getString(R.string.app_name))
            }
        }
        NeoApp.bridge.setCallback(this)

        val filter = IntentFilter(Intent.ACTION_CLOSE_SYSTEM_DIALOGS)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(closeSystemDialogsReceiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            context.registerReceiver(closeSystemDialogsReceiver, filter)
        }
    }

    override fun closePanelIfNeeded(flags: Int) {
        if (AbstractFloatingView.isAnyOpen()) {
            AbstractFloatingView.closeAllOpenViews(context)
        }
        super.closePanelIfNeeded(flags)
    }

    override fun onBackPressed() {
        if (AbstractFloatingView.isAnyOpen()) {
            AbstractFloatingView.closeAllOpenViews(context)
            return
        } else {
            super.onBackPressed()
        }
    }

    override fun onResume() {
        super.onResume()
        if (::adapter.isInitialized && systemDark() != lastSystemDark) {
            updateTheme()
        }
        if (pendingCloseOnResume) {
            pendingCloseOnResume = false
            closePanelIfNeeded(1)
        }
        if (prefs.weatherProvider.getValue()) {
            weatherRepo.refreshWeather(force = false)
        }
    }

    private fun systemDark(): Boolean =
        (context.applicationContext.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

    private fun updateTheme(
        theme: NeoTheme = prefs.appTheme.getValue(),
        followLauncher: Boolean = prefs.followLauncherNightMode.getValue(),
        frosted: Boolean = prefs.frostedSurfaces.getValue(),
    ) {
        val systemDark = systemDark()
        lastSystemDark = systemDark
        val dark = resolveOverlayDarkMode(theme, systemDark, followLauncher, launcherUiMode)
        palette = resolveFeedColorScheme(context, theme, dark)
        themeHolder.setTheme(
            SparseIntArray().apply {
                fun fill(read: Boolean): Int {
                    val base = feedCardSurface(palette, read)
                    return (if (frosted) androidx.compose.ui.graphics.lerp(
                        base, palette.primaryContainer, .18f,
                    ).copy(alpha = .92f) else base).toArgb()
                }
                put(CardTheme.Colors.CARD_BG.ordinal, fill(true))
                put(CardTheme.Colors.UNREAD_CARD_BG.ordinal, fill(false))
                put(CardTheme.Colors.TEXT_COLOR_PRIMARY.ordinal, palette.onSurface.toArgb())
                put(CardTheme.Colors.TEXT_COLOR_SECONDARY.ordinal, palette.onSurfaceVariant.toArgb())
                put(CardTheme.Colors.ACCENT_COLOR.ordinal, palette.primary.toArgb())
                put(CardTheme.Colors.OVERLAY_BG.ordinal, palette.background.toArgb())
                put(CardTheme.Colors.IS_LIGHT.ordinal, if (dark) 0 else 1)
            }
        )
        setCustomTheme()
        applyBackgrounds(prefs.overlayTransparency.getValue())
        updateStubUi()
        adapter.setTheme(themeHolder.currentTheme)
        drawMicroTiles()
    }

    private fun drawMicroTiles() {
        val host = rootView.findViewById<LinearLayout>(R.id.overlay_micro_tiles)
        renderOverlayTiles(host.context, host, microTiles, palette.surfaceContainerHigh.toArgb(),
            palette.onSurface.toArgb(), palette.onSurfaceVariant.toArgb())
    }

    private data class MicroOptions(
        val stocks: Boolean, val sports: Boolean, val symbols: String, val teams: String, val city: String,
    )

    private fun initMicroTiles() {
        mainScope.launch {
            val city = combine(prefs.weatherCity.get(), weatherRepo.weatherState) { configured, weather ->
                configured.ifBlank { (weather as? WeatherState.Success)?.weather?.cityName.orEmpty() }
            }
            val options = combine(prefs.showStockTiles.get(), prefs.showSportsTiles.get(),
                prefs.widgetSymbols.get(), prefs.widgetTeams.get(), city, ::MicroOptions)
            combine(options, microModel.keyVersion) { config, _ -> config }.collectLatest { c ->
                microTiles = microModel.preview(c.stocks, c.sports, c.symbols, c.teams, c.city)
                drawMicroTiles()
                if (c.stocks || c.sports) {
                    microTiles = microModel.load(c.stocks, c.sports, c.symbols, c.teams, c.city)
                    drawMicroTiles()
                }
            }
        }
    }

    private fun applyBackgrounds(opacity: Float) {
        val alpha = (opacity.coerceIn(0f, 1f) * 255).toInt() shl 24
        val color = alpha or (palette.background.toArgb() and 0x00ffffff)
        // Paint the tint once; a second matching translucent layer changes the effective opacity.
        getWindow().setBackgroundDrawable((if (drawerPanelBackgroundEnabled) Color.TRANSPARENT else color).toDrawable())
        rootView.findViewById<View>(R.id.overlay_root)
            .setBackgroundColor(if (drawerPanelBackgroundEnabled) color else Color.TRANSPARENT)
    }

    override fun setPanelBackgroundEnabled(enabled: Boolean) {
        drawerPanelBackgroundEnabled = enabled
        if (::palette.isInitialized) applyBackgrounds(prefs.overlayTransparency.getValue())
    }

    private fun updateStubUi() {
        val theme = themeHolder.currentTheme
        rootView.findViewById<MaterialButton>(R.id.header_settings).iconTint =
            ColorStateList.valueOf(theme.get(CardTheme.Colors.TEXT_COLOR_PRIMARY.ordinal))

        rootView.findViewById<MaterialButton>(R.id.header_filter).iconTint =
            ColorStateList.valueOf(theme.get(CardTheme.Colors.TEXT_COLOR_PRIMARY.ordinal))

        rootView.findViewById<MaterialButton>(R.id.header_bookmark).iconTint =
            ColorStateList.valueOf(theme.get(CardTheme.Colors.TEXT_COLOR_PRIMARY.ordinal))

        rootView
            .findViewById<TextView>(R.id.header_title)
            .setTextColor(theme.get(CardTheme.Colors.TEXT_COLOR_PRIMARY.ordinal))

        updateToggleColor(rootView.findViewById(R.id.header_bookmark), bookmarkVisible)
        rootView.findViewById<FloatingActionButton>(R.id.button_return_to_top)?.apply {
            backgroundTintList = ColorStateList.valueOf(palette.primaryContainer.toArgb())
            imageTintList = ColorStateList.valueOf(palette.onPrimaryContainer.toArgb())
        }
        rootView.findViewById<SwipeRefreshLayout>(R.id.swipe_to_refresh).apply {
            setProgressBackgroundColorSchemeColor(palette.surfaceContainer.toArgb())
            setColorSchemeColors(palette.primary.toArgb())
        }

        val cardBg = theme.get(CardTheme.Colors.CARD_BG.ordinal)
        val textPrimary = theme.get(CardTheme.Colors.TEXT_COLOR_PRIMARY.ordinal)
        val textSecondary = theme.get(CardTheme.Colors.TEXT_COLOR_SECONDARY.ordinal)
        val weatherCard = rootView.findViewById<MaterialCardView>(R.id.weather_card)
        weatherCard?.let { card ->
            card.setCardBackgroundColor(cardBg)
            card.findViewById<TextView>(R.id.weather_city_text)?.setTextColor(textPrimary)
            card.findViewById<TextView>(R.id.weather_temp_text)?.setTextColor(textPrimary)
            card.findViewById<TextView>(R.id.weather_desc_text)?.setTextColor(textSecondary)
            card.findViewById<TextView>(R.id.weather_range_text)?.setTextColor(textSecondary)
            card.findViewById<TextView>(R.id.weather_humidity_text)?.setTextColor(textSecondary)
            card.findViewById<TextView>(R.id.weather_wind_text)?.setTextColor(textSecondary)
            card.findViewById<TextView>(R.id.weather_extra_text)?.setTextColor(textSecondary)
            card.radius = 26 * context.resources.displayMetrics.density
            card.strokeColor = palette.outlineVariant.toArgb()
            card.setCardBackgroundColor(androidx.core.graphics.ColorUtils.blendARGB(
                cardBg, palette.primaryContainer.toArgb(), 0.20f,
            ))
        }
    }

    private fun getStatusBarHeight(): Int {
        val resourceId = context.resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (resourceId > 0) context.resources.getDimensionPixelSize(resourceId) else 0
    }

    private fun getNavigationBarHeight(): Int {
        val resourceId =
            context.resources.getIdentifier("navigation_bar_height", "dimen", "android")
        return if (resourceId > 0) context.resources.getDimensionPixelSize(resourceId) else 0
    }

    private fun applyInsets(statusBarTop: Int, navBarBottom: Int, left: Int = 0, right: Int = 0) {
        val top = maxOf(statusBarTop, getStatusBarHeight())
        val bottom = maxOf(navBarBottom, getNavigationBarHeight())
        val density = context.resources.displayMetrics.density

        rootView.findViewById<View>(R.id.app_bar)?.updatePadding(top = top)

        rootView
            .findViewById<RecyclerView>(R.id.recycler)
            ?.updatePadding(
                left = left,
                right = right,
                bottom = bottom,
            )

        rootView.findViewById<FloatingActionButton>(R.id.button_return_to_top)?.let { fab ->
            fab.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                bottomMargin = (64 * density).toInt() + bottom
                rightMargin = (24 * density).toInt() + right
            }
        }
    }

    private fun initInsets() {
        applyInsets(getStatusBarHeight(), getNavigationBarHeight())

        ViewCompat.setOnApplyWindowInsetsListener(rootView) { _, windowInsets ->
            val insets =
                windowInsets.getInsets(
                    WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
                )
            applyInsets(insets.top, insets.bottom, insets.left, insets.right)
            windowInsets
        }

        rootView.addOnAttachStateChangeListener(
            object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {
                    ViewCompat.requestApplyInsets(v)
                }

                override fun onViewDetachedFromWindow(v: View) {}
            }
        )
    }

    private fun initRecyclerView() {
        val recyclerView = rootView.findViewById<RecyclerView>(R.id.recycler)
        val buttonReturnToTop =
            rootView.findViewById<FloatingActionButton>(R.id.button_return_to_top).apply {
                visibility = View.GONE
                setOnClickListener {
                    visibility = View.GONE
                    recyclerView.smoothScrollToPosition(0)
                }
            }

        rootView.findViewById<SwipeRefreshLayout>(R.id.swipe_to_refresh).setOnRefreshListener {
            rootView.findViewById<RecyclerView>(R.id.recycler).recycledViewPool.clear()
            refreshNotifications()
        }

        adapter = FeedAdapter()
        recyclerView.apply {
            layoutManager = LinearLayoutManagerWrapper(context, LinearLayoutManager.VERTICAL, false)
            adapter = this@OverlayView.adapter
        }

        recyclerView.addOnScrollListener(
            object : RecyclerView.OnScrollListener() {
                override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                    super.onScrolled(recyclerView, dx, dy)
                    if (
                        (recyclerView.layoutManager as LinearLayoutManager)
                            .findFirstCompletelyVisibleItemPosition() < 5
                    ) {
                        buttonReturnToTop.visibility = View.GONE
                    } else if (
                        (recyclerView.layoutManager as LinearLayoutManager)
                            .findFirstCompletelyVisibleItemPosition() > 5
                    ) {
                        buttonReturnToTop.visibility = View.VISIBLE
                    }
                }
            }
        )
    }

    private fun updateToggleColor(button: MaterialButton, isChecked: Boolean) {
        button.backgroundTintList = ColorStateList.valueOf(
            if (isChecked) palette.primaryContainer.toArgb() else Color.TRANSPARENT
        )
        button.iconTint = ColorStateList.valueOf(
            if (isChecked) palette.onPrimaryContainer.toArgb() else palette.onSurface.toArgb()
        )
    }

    private fun initHeader() {
        val toggleButton = rootView.findViewById<MaterialButton>(R.id.header_bookmark)

        toggleButton.setOnClickListener {
            bookmarkCollectJob?.cancel()
            bookmarkVisible = !bookmarkVisible
            toggleButton.isChecked = bookmarkVisible
            updateToggleColor(toggleButton, bookmarkVisible)
            bookmarkCollectJob = mainScope.launch {
                if (bookmarkVisible) {
                    viewModel.bookmarksState.collect {
                        adapter.replace(it.bookmarkedArticles)
                    }
                } else {
                    viewModel.articleListState.collect {
                        adapter.replace(it.articles)
                    }
                }
            }
        }

        rootView.findViewById<MaterialButton>(R.id.header_filter).apply {
            setOnClickListener {
                if (AbstractFloatingView.isAnyOpen()) {
                    AbstractFloatingView.closeAllOpenViews(context)
                    return@setOnClickListener
                } else {
                    FilterBottomSheet.show(context, true)
                }
            }
        }

        rootView.findViewById<MaterialButton>(R.id.header_settings).apply {
            setOnClickListener {
                openMenu(it)
            }
        }
    }

    private fun openMenu(view: View) {
        val popup = DialogMenu(view)
        popup.show(createMenuList()) {
            popup.dismiss()
            when (it.id) {
                "config" -> {
                    mainScope.launch {
                        view.context.safeStartActivity(
                            MainActivity.navigateIntent(
                                view.context,
                                "${Routes.MAIN}/1",
                            )
                        )
                    }
                }

                "reload" -> {
                    rootView.findViewById<RecyclerView>(R.id.recycler).recycledViewPool.clear()
                    refreshNotifications()
                }

                "restart" -> {
                    val application: NeoApp by inject(NeoApp::class.java)
                    application.restart(false)
                }
            }
        }
    }

    override fun onDestroy() {
        bookmarkCollectJob?.cancel()
        syncScope.cancel()
        mainScope.cancel()
        try {
            context.unregisterReceiver(closeSystemDialogsReceiver)
        } catch (_: Exception) {}
        super.onDestroy()
        NeoApp.bridge.setCallback(null)
    }

    override fun onClientMessage(action: String) {
        if (prefs.debugging.getValue()) {
            Log.d("OverlayView", "New message by OverlayBridge: $action")
        }
        if (action == "openContentView") {
            pendingCloseOnResume = true
        }
    }

    override fun applyNewTheme() {
        if (::adapter.isInitialized) updateTheme()
    }

    override fun applyNewTransparency(value: Float) {
        themeHolder.prefs.overlayTransparency.setValue(value)
        if (::palette.isInitialized) applyBackgrounds(value)
    }

    override fun applyCompactCard(value: Boolean) {
        adapter = FeedAdapter()
        adapter.setTheme(themeHolder.currentTheme)
        rootView.findViewById<RecyclerView>(R.id.recycler).adapter = adapter
        refreshNotifications()
    }

    private fun refreshNotifications() {
        syncScope.launch {
            articles.syncAllFeeds()
        }
    }

    private fun initWeather() {
        val weatherView = rootView.findViewById<View>(R.id.weather_card) ?: return

        syncScope.launch {
            prefs.weatherProvider.get().collect { enabled ->
                mainScope.launch {
                    weatherView.visibility = if (enabled) View.VISIBLE else View.GONE
                }
            }
        }

        syncScope.launch {
            weatherRepo.weatherState.collect { state ->
                mainScope.launch {
                    if (!prefs.weatherProvider.getValue()) {
                        weatherView.visibility = View.GONE
                        return@launch
                    }

                    when (state) {
                        is WeatherState.Success -> {
                            weatherView.visibility = View.VISIBLE
                            val weather = state.weather
                            weatherView.findViewById<TextView>(R.id.weather_city_text)?.text =
                                weather.cityName
                            weatherView.findViewById<TextView>(R.id.weather_range_text)?.text =
                                context.getString(
                                    R.string.weather_max_min,
                                    "${weather.maxTemp.roundToInt()}${weather.unit}",
                                    "${weather.minTemp.roundToInt()}${weather.unit}",
                                )
                            weatherView
                                .findViewById<ImageView>(R.id.weather_condition_icon)
                                ?.setImageResource(
                                    WeatherCode.getIconRes(weather.weatherCode, weather.isDay)
                                )
                            weatherView.findViewById<TextView>(R.id.weather_temp_text)?.text =
                                "${weather.temperature.roundToInt()}${weather.unit}"
                            weatherView
                                .findViewById<TextView>(R.id.weather_desc_text)
                                ?.setText(WeatherCode.getDescriptionRes(weather.weatherCode))
                            weatherView.findViewById<TextView>(R.id.weather_humidity_text)?.text =
                                weather.humidityLabel()
                            weatherView.findViewById<TextView>(R.id.weather_wind_text)?.text =
                                weather.windLabel()
                            val extra = listOfNotNull(
                                weather.rainChance?.let { context.getString(R.string.weather_chance_pill, it) },
                                weather.hourly.take(3).takeIf { it.isNotEmpty() }?.joinToString("  ·  ") {
                                    "${it.time} ${it.temperature.roundToInt()}°"
                                },
                                weather.source.takeIf { it.isNotBlank() },
                            ).joinToString("  ·  ")
                            weatherView.findViewById<TextView>(R.id.weather_extra_text)?.apply {
                                text = extra
                                visibility = if (extra.isBlank()) View.GONE else View.VISIBLE
                            }
                            weatherView.findViewById<View>(R.id.weather_progress)?.visibility =
                                View.GONE

                            weatherView.setOnClickListener {
                                WeatherDialogHelper.showDetails(
                                    this@OverlayView,
                                    weather,
                                    weatherView,
                                )
                            }
                        }

                        is WeatherState.Loading -> {
                            if (weatherView.visibility == View.VISIBLE) {
                                weatherView.findViewById<View>(R.id.weather_progress)?.visibility =
                                    View.VISIBLE
                            }
                        }

                        is WeatherState.Error -> {
                            weatherView.findViewById<View>(R.id.weather_progress)?.visibility =
                                View.GONE
                            weatherView.setOnClickListener {
                                weatherRepo.refreshWeather(force = true)
                            }
                        }

                        is WeatherState.LocationPermissionRequired -> {
                            weatherView.findViewById<View>(R.id.weather_extra_text)?.visibility = View.GONE
                            weatherView.visibility = View.VISIBLE
                            weatherView
                                .findViewById<TextView>(R.id.weather_city_text)
                                ?.setText(R.string.weather_location_permission_required)
                            weatherView.findViewById<TextView>(R.id.weather_temp_text)?.text = "--"
                            weatherView
                                .findViewById<TextView>(R.id.weather_desc_text)
                                ?.setText(R.string.weather_enable_location)
                            weatherView.findViewById<TextView>(R.id.weather_range_text)?.text = ""
                            weatherView.findViewById<TextView>(R.id.weather_humidity_text)?.text =
                                "--"
                            weatherView.findViewById<TextView>(R.id.weather_wind_text)?.text = "--"
                            weatherView.findViewById<View>(R.id.weather_progress)?.visibility =
                                View.GONE
                            weatherView.setOnClickListener {
                                val intent =
                                    Intent(context, MainActivity::class.java).apply {
                                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                                    }
                                context.startActivity(intent)
                            }
                        }

                        is WeatherState.Idle -> {
                            weatherRepo.refreshWeather(false)
                        }
                    }
                }
            }
        }
    }

    private fun createMenuList(): List<MenuItem> {
        return listOf(
            MenuItem(R.drawable.ic_arrow_clockwise, R.string.action_reload, 0, "reload"),
            MenuItem(R.drawable.ic_gear, R.string.title_settings, 2, "config"),
            MenuItem(R.drawable.ic_power, R.string.action_restart, 2, "restart"),
        )
    }
}
