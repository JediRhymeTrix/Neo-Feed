package com.saulhdev.feeder.ui.widgets

import android.app.Activity
import android.app.Application
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.StaggeredGridLayoutManager
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.google.android.material.appbar.AppBarLayout
import com.saulhdev.feeder.R
import com.saulhdev.feeder.manager.service.bindOverlayControls
import com.saulhdev.feeder.manager.service.overlayMenuItems
import com.saulhdev.feeder.manager.service.handleOverlayAction
import com.saulhdev.feeder.ui.views.MenuListView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "mdpi")
class OverlayControlsTest {
    @Test fun topExpandsHeaderResetsGridAndAllowsScrollingAgain() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        activity.setTheme(R.style.AppTheme)
        activity.setContentView(R.layout.overlay_layout)
        val root = activity.findViewById<View>(R.id.overlay_root)
        val list = activity.findViewById<RecyclerView>(R.id.recycler)
        val header = activity.findViewById<AppBarLayout>(R.id.app_bar)
        val art = activity.findViewById<android.widget.LinearLayout>(R.id.overlay_daily_doodle)
        art.visibility = View.VISIBLE
        art.addView(localDoodleView(activity))
        val grid = StaggeredGridLayoutManager(1, StaggeredGridLayoutManager.VERTICAL)
        list.layoutManager = grid
        list.adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            override fun getItemCount() = 90
            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
                object : RecyclerView.ViewHolder(TextView(activity).apply { height = 100 }) {}
            override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {}
        }
        val scope = CoroutineScope(Dispatchers.Main.immediate)
        var pulls = 0
        var elapsed = 0L
        val refresh = FeedRefresh({ EnabledWidgets(false, false, false) }, { pulls++ }, {}, { _, _ -> }, { elapsed }, scope)
        var pending = false
        bindOverlayControls(root, grid, refresh, scope, { false }, { pending = it })
        for (columns in listOf(1, 3, 1)) {
            fun layout() {
                root.measure(View.MeasureSpec.makeMeasureSpec(columns * 360, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY))
                root.layout(0, 0, columns * 360, 720)
            }
            grid.spanCount = columns
            layout()
            header.setExpanded(false, false)
            grid.scrollToPositionWithOffset(32, -20)
            layout()
            assertTrue(list.canScrollVertically(-1))
            assertTrue(header.top < 0)
            val button = activity.findViewById<View>(R.id.button_return_to_top)
            assertEquals(View.VISIBLE, button.visibility)
            button.performClick()
            layout()
            assertFalse(pending)
            assertEquals(0, header.top)
            val bounds = android.graphics.Rect()
            assertTrue(art.getGlobalVisibleRect(bounds))
            assertEquals(art.height, bounds.height())
            assertTrue(bounds.height() > 0)
            assertFalse(list.canScrollVertically(-1))
            assertEquals(list.paddingTop, grid.getDecoratedTop(requireNotNull(grid.findViewByPosition(0))))
            list.scrollBy(0, 300)
            assertTrue(list.canScrollVertically(-1))
        }
        val swipe = activity.findViewById<SwipeRefreshLayout>(R.id.swipe_to_refresh)
        swipe.setRefreshing(false)
        list.scrollBy(0, -10000)
        assertFalse(list.canScrollVertically(-1))
        pullOverlay(swipe)
        list.scrollBy(0, 300)
        assertEquals(1, pulls)
        elapsed += 6_000
        val popup = activity.layoutInflater.inflate(R.layout.menu_list, null)
        val menu = popup.findViewById<MenuListView>(R.id.dialog_actions_list_content)
        menu.setActions(overlayMenuItems())
        menu.setActionClickListener { handleOverlayAction(it, refresh) { fail(it) } }
        menu.measure(View.MeasureSpec.makeMeasureSpec(320, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY))
        menu.layout(0, 0, 320, 400)
        val first = grid.findFirstVisibleItemPositions(null).first()
        val offset = grid.getDecoratedTop(requireNotNull(grid.findViewByPosition(first)))
        requireNotNull(menu.findViewHolderForAdapterPosition(0)).itemView.performClick()
        assertEquals(first, grid.findFirstVisibleItemPositions(null).first())
        assertEquals(offset, grid.getDecoratedTop(requireNotNull(grid.findViewByPosition(first))))
        assertEquals(2, pulls)
        scope.cancel()
        activity.finish()
    }

    @Test fun failedSportsRefreshKeepsLastGoodScheduleAndBacksOff() = runBlocking {
        var calls = 0
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            calls++
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(if (calls == 1) 200 else 503).message("fixture")
                .body(("game_id,gameday,gametime,away_team,home_team,away_score,home_score\n" +
                    "g1,2099-01-10,16:25,BUF,DEN,,").toResponseBody()).build()
        }.build()
        val repo = MicroTileRepository(RuntimeEnvironment.getApplication(), client)
        suspend fun fetch() = repo.load(false, true, "", "DEN", "", manual = true)
        repo.load(false, false, "", "", "", manual = true)
        repo.load(false, true, "", "DEN", "", manual = true,
            stillEnabled = { EnabledWidgets(false, false, false) })
        assertEquals(0, calls)
        val first = fetch()
        assertTrue(first.first().title.contains("BUF"))
        assertEquals(first, fetch())
        assertEquals(1, calls)
        ShadowSystemClock.advanceBy(Duration.ofMinutes(2))
        val stale = first.map { it.copy(failed = true) }
        assertEquals(stale, fetch())
        assertEquals(2, calls)
        ShadowSystemClock.advanceBy(Duration.ofMinutes(2))
        assertEquals(stale, fetch())
        assertEquals(2, calls)
    }
}

internal fun pullOverlay(swipe: SwipeRefreshLayout) {
    val looper = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
    looper.idleFor(Duration.ofMillis(300))
    val start = android.os.SystemClock.uptimeMillis()
    fun touch(action: Int, y: Float, delay: Long) {
        val event = MotionEvent.obtain(start, start + delay, action, 120f, y, 0)
        swipe.dispatchTouchEvent(event)
        event.recycle()
    }
    touch(MotionEvent.ACTION_DOWN, 20f, 0)
    touch(MotionEvent.ACTION_MOVE, 80f, 40)
    touch(MotionEvent.ACTION_MOVE, 340f, 120)
    touch(MotionEvent.ACTION_UP, 340f, 160)
    assertTrue(swipe.isRefreshing)
    // Robolectric can leave the settling animation pending. Deliver the indicator's
    // completion event so SwipeRefreshLayout itself decides whether to notify the feed.
    val indicator = (0 until swipe.childCount).map { swipe.getChildAt(it) }.first { it is android.widget.ImageView }
    indicator.javaClass.getDeclaredMethod("onAnimationEnd").apply { isAccessible = true }.invoke(indicator)
}
