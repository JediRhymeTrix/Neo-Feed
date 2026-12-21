package com.saulhdev.feeder.manager.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.util.SparseIntArray
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.view.ContextThemeWrapper
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.drawable.toDrawable
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.recyclerview.widget.StaggeredGridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.google.android.libraries.gsa.d.a.OverlayController
import com.google.android.libraries.gsa.d.a.PanelState
import com.google.android.material.appbar.AppBarLayout
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.saulhdev.feeder.MainActivity
import com.saulhdev.feeder.NeoApp
import com.saulhdev.feeder.R
import com.saulhdev.feeder.data.content.FeedPreferences
import com.saulhdev.feeder.data.db.models.FeedItem
import com.saulhdev.feeder.data.entity.MenuItem
import com.saulhdev.feeder.data.entity.NeoTheme
import com.saulhdev.feeder.data.weather.WeatherRepository
import com.saulhdev.feeder.data.weather.WeatherState
import com.saulhdev.feeder.manager.localrss.SyncRestClient
import com.saulhdev.feeder.ui.widgets.FeedRefresh
import androidx.core.view.doOnNextLayout
import com.saulhdev.feeder.ui.feed.FeedAdapter
import com.saulhdev.feeder.ui.navigation.Routes
import com.saulhdev.feeder.ui.theme.CardTheme
import com.saulhdev.feeder.ui.theme.OverlayThemeHolder
import com.saulhdev.feeder.ui.theme.resolveFeedColorScheme
import com.saulhdev.feeder.ui.theme.feedCardSurface
import com.saulhdev.feeder.ui.theme.feedStartStyle
import com.saulhdev.feeder.ui.theme.resolveOverlayDarkMode
import com.saulhdev.feeder.ui.theme.displayFeedTitle
import com.saulhdev.feeder.ui.views.AbstractFloatingView
import com.saulhdev.feeder.ui.views.DialogMenu
import com.saulhdev.feeder.ui.views.FilterBottomSheet
import com.saulhdev.feeder.ui.weather.OverlayWeatherCard
import com.saulhdev.feeder.ui.weather.WeatherDetail
import com.saulhdev.feeder.ui.weather.WeatherDialogHelper
import com.saulhdev.feeder.ui.weather.weatherBaseline
import com.saulhdev.feeder.ui.widgets.resolveWidgetDensity
import com.saulhdev.feeder.ui.widgets.MicroTile
import com.saulhdev.feeder.ui.widgets.MicroTileRepository
import com.saulhdev.feeder.ui.widgets.MicroTileDetails
import com.saulhdev.feeder.ui.widgets.NativeDeckExtras
import com.saulhdev.feeder.ui.widgets.decideWideDeckExpansion
import com.saulhdev.feeder.ui.widgets.weatherBudgetPx
import com.saulhdev.feeder.ui.widgets.microTileRows
import com.saulhdev.feeder.ui.widgets.showMicroTileDetails
import com.saulhdev.feeder.ui.widgets.localDoodleView
import com.saulhdev.feeder.ui.widgets.WidgetDensity
import com.saulhdev.feeder.ui.widgets.WIDGET_DECK_GAP_DP
import com.saulhdev.feeder.ui.widgets.WIDGET_WEATHER_FRACTION
import com.saulhdev.feeder.ui.widgets.useWideWidgetDeck
import com.saulhdev.feeder.ui.widgets.widgetDeckPartWidth
import com.saulhdev.feeder.ui.widgets.renderOverlayTiles
import com.saulhdev.feeder.utils.extensions.safeStartActivity
import com.saulhdev.feeder.utils.extensions.setCustomTheme
import com.saulhdev.feeder.viewmodels.ArticleListViewModel
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import org.koin.java.KoinJavaComponent.inject
import kotlin.math.roundToInt

class OverlayView internal constructor(
    val context: Context,
    private var launcherUiMode: Int,
    private val takeFeedSession: (String) -> OverlayFeedSession?,
    private val saveFeedSession: (String, OverlayFeedSession) -> Unit,
) :
    OverlayController(context, R.style.AppTheme, R.style.WindowTheme),
    KoinComponent,
    OverlayBridge.OverlayBridgeCallback {
    private lateinit var themeHolder: OverlayThemeHolder
    private lateinit var palette: ColorScheme
    private val microModel: MicroTileRepository by inject()
    private var microTiles = emptyList<MicroTile>()
    private var microTileSort = "recent"
    private var splitMicroTileRows = false
    private var stockDensityMode = "auto"
    private var sportsDensityMode = "auto"
    private var lastTrackerLayout: TrackerLayout? = null
    private var lastSystemDark: Boolean? = null
    private val syncScope = CoroutineScope(Dispatchers.IO) + CoroutineName("NeoFeedSync")
    private val mainScope = CoroutineScope(Dispatchers.Main)
    private val viewModel: ArticleListViewModel by inject(ArticleListViewModel::class.java)
    private val articles: SyncRestClient by inject(SyncRestClient::class.java)
    private val weatherRepo: WeatherRepository by inject(WeatherRepository::class.java)
    val prefs: FeedPreferences by inject()

    var bookmarkVisible = false
    private var feedCollectJob: Job? = null
    private var pendingCloseOnResume = false
    private var drawerPanelBackgroundEnabled = false

    private lateinit var rootView: View
    private lateinit var adapter: FeedAdapter
    private lateinit var grid: StaggeredGridLayoutManager
    private var visibleArticlePositions = IntArray(1)
    private var pendingScroll: OverlayFeedPosition? = null
    private var pendingCollapsedHeader = false
    private var returningToStart = false
    private val refresh: FeedRefresh by inject()
    private var pendingMicroScrollDp: List<Float> = emptyList()
    private var safeEdges = OverlayEdges()
    private var featureBounds = emptyList<OverlayObstruction>()
    private var windowInsets: OverlayEdges? = null
    private var viewport: OverlayViewport? = null
    private var lastWeatherBounds: Triple<Int, Int, Float>? = null
    private var liveFontScale: Float? = null
    private val updateViewportCallback = Runnable { updateViewport() }

    private val recyclerView get() = rootView.findViewById<RecyclerView>(R.id.recycler)
    private val microTilesHost get() = rootView.findViewById<LinearLayout>(R.id.overlay_micro_tiles)
    private val density get() = rootView.resources.displayMetrics.density
    private fun dp(px: Int) = px / density
    private fun px(dp: Float) = (dp * density).roundToInt()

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
        packageName?.let(takeFeedSession)?.let { restored ->
            bookmarkVisible = restored.bookmarks
            pendingScroll = restored.position
            pendingCollapsedHeader = restored.collapsedHeader
            pendingMicroScrollDp = restored.microScrollDp
        }
        initRecyclerView()
        initHeader()
        observeFeed()
        initViewport()
        initDeckExtras()
        initWeather()
        updateTheme()
        initMicroTiles()
        mainScope.launch {
            combine(prefs.showLocalDoodle.get(), prefs.widgetDoodleDensity.get(), refresh.today) { show, mode, _ ->
                show to mode
            }.collect { settings ->
                currentArtwork = null
                artworkSettings = settings
                drawDailyArtwork()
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

    private var artworkSettings = false to "auto"
    private var currentArtwork: WidgetDensity? = null

    private fun drawDailyArtwork() {
        val configuration = rootView.resources.configuration
        val (width, height, font) = lastWeatherBounds ?: Triple(
            configuration.screenWidthDp, configuration.screenHeightDp, configuration.fontScale)
        val density = if (artworkSettings.first) resolveWidgetDensity(artworkSettings.second, width, height, font)
            else null
        val host = rootView.findViewById<LinearLayout>(R.id.overlay_daily_doodle)
        host.visibility = if (density != null) View.VISIBLE else View.GONE
        if (currentArtwork == density) return
        currentArtwork = density
        host.removeAllViews()
        if (density != null) host.addView(localDoodleView(this, density = density, now = refresh.now,
            colors = { palette }, frosted = { prefs.frostedSurfaces.getValue() }))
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
        if (::rootView.isInitialized) scheduleViewportUpdate()
        if (::adapter.isInitialized && systemDark() != lastSystemDark) {
            updateTheme()
        }
        if (pendingCloseOnResume) {
            pendingCloseOnResume = false
            closePanelIfNeeded(1)
        }
        resumed = true
        updateWidgetVisibility()
    }

    private var resumed = false
    private var visibleWidgets: Job? = null

    override fun onPause() {
        resumed = false
        updateWidgetVisibility()
        super.onPause()
    }

    override fun setState(newState: PanelState) {
        super.setState(newState)
        updateWidgetVisibility()
    }

    private fun updateWidgetVisibility() {
        if (!resumed || !isOpen) {
            visibleWidgets?.cancel()
            visibleWidgets = null
        } else if (visibleWidgets?.isActive != true) {
            visibleWidgets = mainScope.launch { refresh.whileVisible() }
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
        updateStubUi(frosted)
        adapter.setTheme(themeHolder.currentTheme)
        drawMicroTiles()
    }

    private fun microScrollRows(): List<HorizontalScrollView> =
        (0 until microTilesHost.childCount)
            .mapNotNull { microTilesHost.getChildAt(it) as? HorizontalScrollView }

    private var wideWidgetDeck = false
    private var weatherDeckDetail = WeatherDetail.NOW
    private lateinit var nativeDeckExtras: NativeDeckExtras
    private val deckExtrasCallback = Runnable { updateDeckExtras() }

    private fun initDeckExtras() {
        val weather = rootView.findViewById<View>(R.id.weather_card)
        nativeDeckExtras = NativeDeckExtras(
            rootView.findViewById(R.id.overlay_weather_supplement),
            rootView.findViewById(R.id.overlay_tracker_supplement),
            onWeather = { weather.performClick() },
            onTracker = { tile, anchor ->
                showMicroTileDetails(this, tile, palette, prefs.frostedSurfaces.getValue(), anchor)
            },
        )
        // Only the baseline views trigger measurements. Supplements are siblings,
        // so their size can never become the next baseline on either side.
        val onBaseLayout = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> scheduleDeckExtras() }
        weather.addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
            if (right - left != oldRight - oldLeft) drawWeather(resync = false)
            scheduleDeckExtras()
        }
        microTilesHost.addOnLayoutChangeListener(onBaseLayout)
    }

    private fun scheduleDeckExtras() {
        if (!::nativeDeckExtras.isInitialized) return
        rootView.removeCallbacks(deckExtrasCallback)
        rootView.post(deckExtrasCallback)
    }

    private fun updateDeckExtras() {
        if (!::palette.isInitialized || !rootView.isAttachedToWindow) return
        val weather = rootView.findViewById<View>(R.id.weather_card)
        fun naturalPixels(view: View): Int {
            if (view.visibility != View.VISIBLE || view.height <= 0) return 0
            val margins = view.layoutParams as? ViewGroup.MarginLayoutParams
            return view.height + (margins?.topMargin ?: 0) + (margins?.bottomMargin ?: 0)
        }
        val weatherPx = naturalPixels(weather)
        val trackerPx = naturalPixels(microTilesHost)
        val expansion = decideWideDeckExpansion(wideWidgetDeck,
            dp(weatherPx).roundToInt(), dp(trackerPx).roundToInt())
        val weatherBudget = weatherBudgetPx(wideWidgetDeck, weatherPx, trackerPx, density)
        val weatherData = weatherOptions?.takeIf { options ->
            weatherBudget > 0 && options.densityMode == "auto" &&
                options.height == "auto" && options.complexity == "auto"
        }?.let { (it.state as? WeatherState.Success)?.weather }
        val eligible = if (expansion.trackersExtraDp > 0) {
            microTileRows(microTiles, microTileSort, splitMicroTileRows).flatten().filter {
                when (val details = it.details) {
                    is MicroTileDetails.Stock -> stockDensityMode == "auto" && details.quote?.provider == prefs.stockDataProvider.getValue()
                    is MicroTileDetails.Sports -> sportsDensityMode == "auto" && details.game != null
                }
            }
        } else emptyList()
        nativeDeckExtras.update(
            expansion, trackerPx - weatherPx, weatherData, weatherDeckDetail, eligible,
            weather.width, weatherBudget,
            rootView.findViewById<View>(R.id.overlay_tracker_column).width,
            palette, liveFontScale ?: rootView.resources.configuration.fontScale,
        )
    }

    private fun syncWidgetDeck(): Boolean {
        val config = rootView.resources.configuration
        val (width, _, font) = lastWeatherBounds ?: Triple(config.screenWidthDp, config.screenHeightDp, config.fontScale)
        val options = weatherOptions
        val showWeather = options?.enabled == true && options.state != WeatherState.Idle &&
            !(options.state == WeatherState.LocationPermissionRequired && options.permissionDismissed)
        val next = useWideWidgetDeck(width, font, showWeather, microTiles.isNotEmpty())
        if (next == wideWidgetDeck) return false
        wideWidgetDeck = next
        val parent = rootView.findViewById<LinearLayout>(R.id.overlay_widget_deck)
        val weather = parent.findViewById<View>(R.id.overlay_weather_column)
        val trackers = parent.findViewById<View>(R.id.overlay_tracker_column)
        parent.orientation = if (next) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        weather.updateLayoutParams<LinearLayout.LayoutParams> {
            this.width = if (next) 0 else ViewGroup.LayoutParams.MATCH_PARENT
            weight = if (next) WIDGET_WEATHER_FRACTION else 0f
        }
        trackers.updateLayoutParams<LinearLayout.LayoutParams> {
            this.width = if (next) 0 else ViewGroup.LayoutParams.MATCH_PARENT
            weight = if (next) 1f - WIDGET_WEATHER_FRACTION else 0f
            marginStart = if (next) px(WIDGET_DECK_GAP_DP.toFloat()) else 0
        }
        return true
    }

    private data class TrackerLayout(val stock: WidgetDensity, val sports: WidgetDensity, val widthDp: Int)

    private fun trackerLayout(): TrackerLayout {
        val config = rootView.resources.configuration
        val width = if (rootView.width > 0) dp(rootView.width - safeEdges.left - safeEdges.right).roundToInt()
            else config.screenWidthDp
        val height = if (rootView.height > 0) dp(rootView.height - safeEdges.top - safeEdges.bottom).roundToInt()
            else config.screenHeightDp
        val font = liveFontScale ?: config.fontScale
        val partWidth = widgetDeckPartWidth(width, weather = false, wide = wideWidgetDeck)
        return TrackerLayout(
            resolveWidgetDensity(stockDensityMode, partWidth, height, font),
            resolveWidgetDensity(sportsDensityMode, partWidth, height, font),
            if (wideWidgetDeck) partWidth.coerceAtLeast(1) else width.coerceIn(1, 208),
        )
    }

    private fun drawMicroTiles(resync: Boolean = true) {
        val layoutChanged = resync && syncWidgetDeck()
        val layout = trackerLayout()
        lastTrackerLayout = layout
        val host = microTilesHost
        val oldRows = microScrollRows()
        val restoreOffsets = pendingMicroScrollDp.ifEmpty { oldRows.map { dp(it.scrollX) } }
        renderOverlayTiles(host.context, host, microTiles, palette.surfaceContainerHigh.toArgb(), palette,
            palette.onSurface.toArgb(), palette.onSurfaceVariant.toArgb(), dialogContext = this,
            sort = microTileSort, separate = splitMicroTileRows, frosted = prefs.frostedSurfaces.getValue(),
            stockDensity = layout.stock, sportsDensity = layout.sports, availableWidthDp = layout.widthDp,
            grid = wideWidgetDeck)
        val newRows = microScrollRows()
        if (wideWidgetDeck && newRows.isEmpty() && restoreOffsets.isNotEmpty()) {
            pendingMicroScrollDp = restoreOffsets
        }
        if (restoreOffsets.isNotEmpty() && newRows.isNotEmpty()) {
            pendingMicroScrollDp = restoreOffsets
            newRows.forEachIndexed { index, row ->
                val target = restoreOffsets.getOrNull(index)?.let(::px) ?: 0
                row.addOnLayoutChangeListener(object : View.OnLayoutChangeListener {
                    override fun onLayoutChange(v: View, l: Int, t: Int, r: Int, b: Int, ol: Int, ot: Int, or: Int, ob: Int) {
                        row.removeOnLayoutChangeListener(this)
                        row.scrollTo(target, 0)
                        if (index == newRows.lastIndex && row.parent === host) pendingMicroScrollDp = emptyList()
                    }
                })
            }
        }
        if (layoutChanged) drawWeather(resync = false)
        scheduleDeckExtras()
    }

    private fun initMicroTiles() {
        mainScope.launch {
            combine(prefs.widgetStockDensity.get(), prefs.widgetSportsDensity.get(), ::Pair).collect { (stocks, sports) ->
                stockDensityMode = stocks
                sportsDensityMode = sports
                if (trackerLayout() != lastTrackerLayout) drawMicroTiles() else scheduleDeckExtras()
            }
        }
        mainScope.launch {
            combine(prefs.miniTileSort.get(), prefs.miniTileRows.get(), ::Pair).collect { (sort, layout) ->
                microTileSort = sort
                splitMicroTileRows = layout == "separate"
                drawMicroTiles()
            }
        }
        mainScope.launch {
            overlayTiles(prefs, weatherRepo, microModel).collect { rows ->
                microTiles = rows
                drawMicroTiles()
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

    private fun updateStubUi(frosted: Boolean) {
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
        rootView.findViewById<ImageButton>(R.id.button_return_to_top).styleFeedStart(palette, frosted)
        rootView.findViewById<SwipeRefreshLayout>(R.id.swipe_to_refresh).apply {
            setProgressBackgroundColorSchemeColor(palette.surfaceContainer.toArgb())
            setColorSchemeColors(palette.primary.toArgb())
        }

        drawWeather()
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

    private fun initViewport() {
        ViewCompat.setOnApplyWindowInsetsListener(rootView) { _, insets ->
            val actual = insets.getInsets(WindowInsetsCompat.Type.systemBars() or
                WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.mandatorySystemGestures())
            windowInsets = OverlayEdges(actual.left, actual.top, actual.right, actual.bottom)
            // The overlay protocol does not carry Launcher Activity folding geometry.
            // Only use real window-local occlusion data Android exposes to this panel.
            featureBounds = insets.displayCutout?.boundingRects.orEmpty().map {
                OverlayObstruction(it.left, it.top, it.right, it.bottom)
            }
            scheduleViewportUpdate()
            insets
        }
        rootView.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                ViewCompat.requestApplyInsets(v)
                scheduleViewportUpdate()
            }
            override fun onViewDetachedFromWindow(v: View) {
                v.removeCallbacks(updateViewportCallback)
            }
        })
        rootView.addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
            if (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop) {
                scheduleViewportUpdate()
            }
        }
        rootView.findViewById<OverlayViewportLayout>(R.id.overlay_root).configurationChanged = { config ->
            liveFontScale = config.fontScale.takeIf { it > 0 }
            val night = config.uiMode and Configuration.UI_MODE_NIGHT_MASK
            if (night != Configuration.UI_MODE_NIGHT_UNDEFINED && night !=
                (launcherUiMode and Configuration.UI_MODE_NIGHT_MASK)) {
                launcherUiMode = config.uiMode
                if (::palette.isInitialized) updateTheme()
            }
            ViewCompat.requestApplyInsets(rootView)
            scheduleViewportUpdate()
        }
    }

    private fun scheduleViewportUpdate() {
        rootView.removeCallbacks(updateViewportCallback)
        rootView.post(updateViewportCallback)
    }

    private fun updateViewport() {
        val width = rootView.width
        val height = rootView.height
        if (width <= 0 || height <= 0 || !rootView.isAttachedToWindow) return
        val bars = windowInsets ?: OverlayEdges(top = getStatusBarHeight(), bottom = getNavigationBarHeight())
        val back = rootView.findViewById<View>(R.id.overlay_root)
        val safe = overlaySafeEdges(width, height, bars, featureBounds, back.layoutDirection == View.LAYOUT_DIRECTION_RTL)
        if (safe != safeEdges) {
            safeEdges = safe
            back.updatePadding(left = safe.left, right = safe.right)
            rootView.findViewById<View>(R.id.app_bar).updatePadding(top = safe.top)
            recyclerView.updatePadding(bottom = safe.bottom)
            rootView.findViewById<ImageButton>(R.id.button_return_to_top)
                .updateLayoutParams<ViewGroup.MarginLayoutParams> { bottomMargin = px(20f) + safe.bottom }
        }
        val widthDp = dp(width - safe.left - safe.right).roundToInt()
        val heightDp = dp(height - safe.top - safe.bottom).roundToInt()
        val fontScale = liveFontScale ?: rootView.resources.configuration.fontScale
        val spec = overlayViewport(widthDp, heightDp, fontScale)
        if (viewport != spec) {
            val previous = capturePosition()
            configureHeader(spec.stackHeader)
            if (grid.spanCount != spec.columns) grid.spanCount = spec.columns
            adapter.setViewport(spec.imageHeightDp)
            viewport = spec
            if (returningToStart) grid.scrollToPositionWithOffset(0, 0)
            else if (pendingScroll == null) previous?.let(::restorePosition)
        }
        if (trackerLayout() != lastTrackerLayout) drawMicroTiles()
        val weatherBounds = Triple(widthDp, heightDp, fontScale)
        if (weatherBounds != lastWeatherBounds) {
            lastWeatherBounds = weatherBounds
            drawDailyArtwork()
            drawWeather()
        }
    }

    private fun configureHeader(stacked: Boolean) {
        val header = rootView.findViewById<LinearLayout>(R.id.overlay_header)
        header.orientation = if (stacked) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
        rootView.findViewById<TextView>(R.id.header_title).updateLayoutParams<LinearLayout.LayoutParams> {
            width = if (stacked) ViewGroup.LayoutParams.MATCH_PARENT else 0
            weight = if (stacked) 0f else 1f
            gravity = Gravity.CENTER_VERTICAL
        }
        rootView.findViewById<LinearLayout>(R.id.overlay_header_actions)
            .updateLayoutParams<LinearLayout.LayoutParams> {
                gravity = if (stacked) Gravity.END else Gravity.CENTER_VERTICAL
            }
    }

    private fun firstVisibleArticle(): Int {
        if (visibleArticlePositions.size != grid.spanCount) visibleArticlePositions = IntArray(grid.spanCount)
        grid.findFirstVisibleItemPositions(visibleArticlePositions)
        var first = RecyclerView.NO_POSITION
        for (position in visibleArticlePositions) {
            if (position >= 0 && (first == RecyclerView.NO_POSITION || position < first)) first = position
        }
        return first
    }

    private fun capturePosition(): OverlayFeedPosition? {
        val first = firstVisibleArticle()
        val view = grid.findViewByPosition(first) ?: return null
        val offset = grid.getDecoratedTop(view) - recyclerView.paddingTop
        return OverlayFeedPosition(adapter.articleIdAt(first), first, dp(offset))
    }

    private fun restorePosition(position: OverlayFeedPosition) {
        if (adapter.itemCount == 0) return
        val found = adapter.articlePosition(position.articleId)
        val row = if (found >= 0) found else position.index.coerceIn(0, adapter.itemCount - 1)
        grid.scrollToPositionWithOffset(row, px(position.offsetDp))
    }

    private fun renderArticles(items: List<FeedItem>) {
        val anchor = if (!returningToStart && pendingScroll == null && recyclerView.canScrollVertically(-1))
            capturePosition() else null
        adapter.replace(items)
        // A refresh can prepend articles. Keep the same story and pixel offset, without
        // re-anchoring ordinary sync-status emissions or overriding a user jump.
        if (anchor != null && anchor.articleId != null && adapter.articleIdAt(anchor.index) != anchor.articleId &&
            adapter.articlePosition(anchor.articleId) >= 0) restorePosition(anchor)
        val target = pendingScroll
        if (target != null && items.isNotEmpty()) {
            pendingScroll = null
            restorePosition(target)
        }
        if (pendingCollapsedHeader && (target == null || items.isNotEmpty())) {
            rootView.findViewById<AppBarLayout>(R.id.app_bar).setExpanded(false, false)
            pendingCollapsedHeader = false
        }
    }

    private fun observeFeed() {
        feedCollectJob?.cancel()
        feedCollectJob = mainScope.launch {
            if (bookmarkVisible) {
                viewModel.bookmarksState.collect { renderArticles(it.bookmarkedArticles) }
            } else {
                viewModel.articleListState.collect {
                    renderArticles(it.articles)
                    rootView.findViewById<SwipeRefreshLayout>(R.id.swipe_to_refresh).isRefreshing = it.isSyncing
                }
            }
        }
    }

    override fun onWindowClosing() {
        if (!::grid.isInitialized) return
        val launcher = packageName ?: return
        val scroll = if (returningToStart) null else pendingScroll ?: capturePosition()
        val appBar = rootView.findViewById<AppBarLayout>(R.id.app_bar)
        val microScroll = pendingMicroScrollDp.ifEmpty { microScrollRows().map { dp(it.scrollX) } }
        saveFeedSession(launcher, OverlayFeedSession(
            bookmarkVisible, scroll, !returningToStart && (pendingCollapsedHeader || appBar.top < 0), microScroll,
        ))
    }

    private fun initRecyclerView() {
        val recyclerView = rootView.findViewById<RecyclerView>(R.id.recycler)
        adapter = FeedAdapter()
        // Independent spans let short, text-only stories keep their actual height.
        grid = StaggeredGridLayoutManager(1, StaggeredGridLayoutManager.VERTICAL)
        recyclerView.apply {
            layoutManager = grid
            adapter = this@OverlayView.adapter
            // The launcher can reconstruct this window before rows exist. Our article-ID
            // anchor restores after data arrives and is robust to changes in column count.
            isSaveEnabled = false
        }

        bindOverlayControls(rootView, grid, refresh, mainScope,
            syncing = { !bookmarkVisible && viewModel.articleListState.value.isSyncing },
            returning = { active ->
                pendingScroll = null
                pendingCollapsedHeader = false
                returningToStart = active
            })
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

        fun updateBookmarkButton() {
            toggleButton.isChecked = bookmarkVisible
            toggleButton.contentDescription = context.getString(
                if (bookmarkVisible) R.string.action_hide_bookmarks else R.string.action_show_bookmarks,
            )
            if (::palette.isInitialized) updateToggleColor(toggleButton, bookmarkVisible)
        }
        updateBookmarkButton()
        toggleButton.setOnClickListener {
            bookmarkVisible = !bookmarkVisible
            pendingScroll = null
            updateBookmarkButton()
            grid.scrollToPositionWithOffset(0, 0)
            observeFeed()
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
        popup.show(overlayMenuItems()) {
            popup.dismiss()
            handleOverlayAction(it, refresh) { action ->
                when (action) {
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

                    "restart" -> {
                        val application: NeoApp by inject(NeoApp::class.java)
                        application.restart(false)
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        if (::rootView.isInitialized) {
            rootView.removeCallbacks(updateViewportCallback)
            rootView.removeCallbacks(deckExtrasCallback)
            rootView.findViewById<OverlayViewportLayout>(R.id.overlay_root).configurationChanged = null
        }
        feedCollectJob?.cancel()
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
        adapter.setTheme(themeHolder.currentTheme)
        refreshNotifications()
    }

    private fun refreshNotifications() {
        syncScope.launch {
            articles.syncAllFeeds()
        }
    }

    private var weatherOptions: WeatherOverlayOptions? = null
    private var overlayWeatherCard: OverlayWeatherCard? = null

    private fun initWeather() {
        val weatherView = rootView.findViewById<MaterialCardView>(R.id.weather_card) ?: return
        overlayWeatherCard = OverlayWeatherCard(
            weatherView,
            details = { weather -> WeatherDialogHelper.showDetails(this, {
                (weatherRepo.weatherState.collectAsState().value as? WeatherState.Success)?.weather ?: weather
            }, { palette },
                { prefs.frostedSurfaces.getValue() }, weatherView) },
            retry = { weatherRepo.refreshWeather(force = true) },
            enableLocation = {
                val intent = Intent(context, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.safeStartActivity(intent)
            },
        )
        mainScope.launch {
            overlayWeather(prefs, weatherRepo).collect { options ->
                weatherOptions = options
                drawWeather()
            }
        }
    }

    private fun drawWeather(resync: Boolean = true) {
        if (!::palette.isInitialized) return
        val layoutChanged = resync && syncWidgetDeck()
        val options = weatherOptions ?: return
        val configuration = rootView.resources.configuration
        val (widthDp, _, fontScale) = lastWeatherBounds ?: Triple(
            configuration.screenWidthDp, configuration.screenHeightDp, configuration.fontScale,
        )
        val weatherColumnWidth = widgetDeckPartWidth(widthDp, weather = true, wide = wideWidgetDeck)
        val weatherView = rootView.findViewById<View>(R.id.weather_card)
        val margins = weatherView.layoutParams as? ViewGroup.MarginLayoutParams
        val horizontalMargins = dp((margins?.marginStart ?: 0) + (margins?.marginEnd ?: 0)).roundToInt()
        val cardWidth = if (weatherView.width > 0) dp(weatherView.width).roundToInt()
            else (weatherColumnWidth - horizontalMargins).coerceAtLeast(1)
        val weatherLayout = weatherBaseline(options.densityMode, cardWidth, fontScale,
            options.complexity, options.height, paired = wideWidgetDeck)
        weatherDeckDetail = weatherLayout.detail
        overlayWeatherCard?.bind(options.enabled, options.permissionDismissed, options.state, palette, weatherLayout,
            cardWidth, fontScale)
        if (layoutChanged) drawMicroTiles(resync = false)
        scheduleDeckExtras()
    }

}

private data class MicroOptions(
    val stocks: Boolean, val sports: Boolean, val symbols: String, val teams: String, val city: String,
)

internal fun overlayTiles(
    prefs: FeedPreferences, weatherRepo: WeatherRepository, microModel: MicroTileRepository,
): Flow<List<MicroTile>> {
    val city = combine(prefs.weatherCity.get(), weatherRepo.weatherState) { configured, weather ->
        configured.ifBlank { (weather as? WeatherState.Success)?.weather?.cityName.orEmpty() }
    }
    val options = combine(prefs.showStockTiles.get(), prefs.showSportsTiles.get(),
        prefs.widgetSymbols.get(), prefs.widgetTeams.get(), city) { stocks, sports, symbols, teams, chosenCity ->
        MicroOptions(stocks, sports, symbols, teams, chosenCity)
    }
    return combine(options, prefs.stockDataProvider.get(), microModel.snapshotVersion) { config, provider, _ ->
        microModel.preview(config.stocks, config.sports, config.symbols, config.teams, config.city, provider)
    }
}

internal data class WeatherOverlayOptions(
    val enabled: Boolean,
    val permissionDismissed: Boolean,
    val state: WeatherState,
    val height: String,
    val complexity: String,
    val densityMode: String = "auto",
)

internal fun overlayWeather(prefs: FeedPreferences, weatherRepo: WeatherRepository): Flow<WeatherOverlayOptions> {
    val overlayOptions = combine(
        prefs.weatherProvider.get(), prefs.weatherPermissionDismissed.get(),
        weatherRepo.weatherState, prefs.overlayWeatherHeight.get(),
        prefs.overlayWeatherComplexity.get(),
    ) { enabled, permissionDismissed, state, height, complexity ->
        WeatherOverlayOptions(enabled, permissionDismissed, state, height, complexity)
    }
    return combine(overlayOptions, prefs.widgetWeatherDensity.get()) { options, mode ->
        options.copy(densityMode = mode)
    }
}

internal fun overlayMenuItems() = listOf(
    MenuItem(R.drawable.ic_arrow_clockwise, R.string.action_reload, 0, "reload"),
    MenuItem(R.drawable.ic_gear, R.string.title_settings, 2, "config"),
    MenuItem(R.drawable.ic_power, R.string.action_restart, 2, "restart"),
)

internal fun handleOverlayAction(item: MenuItem, refresh: FeedRefresh, other: (String) -> Unit) {
    if (item.id == "reload") refresh.request() else other(item.id)
}

internal fun returnOverlayToStart(
    list: RecyclerView, grid: StaggeredGridLayoutManager, header: AppBarLayout,
) {
    list.stopScroll()
    list.stopNestedScroll()
    grid.invalidateSpanAssignments()
    grid.scrollToPositionWithOffset(0, 0)
    header.setExpanded(true, false)
}

internal fun ImageButton.styleFeedStart(palette: ColorScheme, frosted: Boolean) {
    val style = feedStartStyle(palette, frosted)
    val shape = GradientDrawable().apply {
        cornerRadius = resources.getDimension(R.dimen.feed_start_radius)
        setColor(style.fill.toArgb())
        style.outline?.let { setStroke(resources.displayMetrics.density.roundToInt(), it.toArgb()) }
    }
    val ripple = ColorStateList.valueOf(style.icon.copy(alpha = .12f).toArgb())
    background = RippleDrawable(ripple, shape, null)
    imageTintList = ColorStateList.valueOf(style.icon.toArgb())
    val padding = (resources.getDimensionPixelSize(R.dimen.feed_start_size) -
        resources.getDimensionPixelSize(R.dimen.feed_start_icon)) / 2
    setPadding(padding, padding, padding, padding)
}

internal fun bindOverlayControls(
    root: View, grid: StaggeredGridLayoutManager, refresh: FeedRefresh, scope: CoroutineScope,
    syncing: () -> Boolean, returning: (Boolean) -> Unit,
) {
    val list = root.findViewById<RecyclerView>(R.id.recycler)
    val header = root.findViewById<AppBarLayout>(R.id.app_bar)
    val button = root.findViewById<ImageButton>(R.id.button_return_to_top)
    val swipe = root.findViewById<SwipeRefreshLayout>(R.id.swipe_to_refresh)
    var pending = false
    fun updateButton() {
        val visible = !pending && (header.top < 0 || list.canScrollVertically(-1))
        button.visibility = if (visible) View.VISIBLE else View.GONE
    }
    button.setOnClickListener {
        pending = true
        returning(true)
        updateButton()
        list.doOnNextLayout {
            pending = false
            returning(false)
            updateButton()
        }
        returnOverlayToStart(list, grid, header)
    }
    header.addOnOffsetChangedListener(AppBarLayout.OnOffsetChangedListener { _, _ -> updateButton() })
    list.addOnScrollListener(object : RecyclerView.OnScrollListener() {
        override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) = updateButton()
    })
    swipe.setOnRefreshListener {
        refresh.request()
        // A coalesced gesture may never receive a sync transition.
        scope.launch {
            kotlinx.coroutines.delay(2_000L)
            if (!syncing()) swipe.isRefreshing = false
        }
    }
}
