package com.saulhdev.feeder.ui.widgets

import android.app.Application
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import org.robolectric.Robolectric
import androidx.compose.ui.unit.dp
import com.saulhdev.feeder.R
import com.saulhdev.feeder.ui.components.PullToRefreshLazyColumn
import com.saulhdev.feeder.ui.pages.FeedReloadItem
import com.saulhdev.feeder.ui.pages.FeedStartButton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w400dp-h800dp-mdpi")
@OptIn(ExperimentalMaterial3Api::class)
class FeedControlsTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun plainLauncherAndOverlayIntentsOpenTheFeed() {
        val activity = Robolectric.buildActivity(com.saulhdev.feeder.MainActivity::class.java).get()
        val launcher = android.content.Intent(android.content.Intent.ACTION_MAIN)
            .addCategory(android.content.Intent.CATEGORY_LAUNCHER)
        for (intent in listOf(launcher, android.content.Intent())) {
            assertTrue(activity.initBackStack(intent).single() is com.saulhdev.feeder.ui.navigation.NavRoute.Main)
        }
    }

    @Test fun reloadReturnAndPull() {
        val context = RuntimeEnvironment.getApplication()
        val list = LazyListState(12, 24)
        val bar = TopAppBarState(-100f, -100f, -250f)
        var requests = 0
        var time = 0L
        val refresh = FeedRefresh({ EnabledWidgets(true, true, true) }, { requests++ }, {}, { _, _ -> },
            { time }, CoroutineScope(Dispatchers.Unconfined))
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setContent {
            MaterialTheme {
                Column {
                    FeedReloadItem(refresh) {}
                    FeedStartButton(list, bar)
                    PullToRefreshLazyColumn(listState = list, onRefresh = { refresh.request() }, content = {
                        item { Text("Weather header") }
                        items(50) { Text("Article $it", Modifier.height(70.dp)) }
                    })
                }
            }
        }
        compose.onNodeWithText(context.getString(R.string.action_reload)).performClick()
        compose.runOnIdle {
            assertEquals(12, list.firstVisibleItemIndex)
            assertEquals(24, list.firstVisibleItemScrollOffset)
            assertEquals(-100f, bar.heightOffset)
        }
        compose.onNodeWithContentDescription(context.getString(R.string.back_to_top)).performClick()
        compose.onNodeWithText("Weather header").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(1, requests)
            assertEquals(0, list.firstVisibleItemIndex)
            assertEquals(0, list.firstVisibleItemScrollOffset)
            assertEquals(0f, bar.heightOffset)
            time += 6_000
        }
        compose.onNode(hasScrollAction()).performTouchInput { swipeDown() }
        compose.runOnIdle { assertEquals(2, requests) }
        activity.finish()
    }
}
