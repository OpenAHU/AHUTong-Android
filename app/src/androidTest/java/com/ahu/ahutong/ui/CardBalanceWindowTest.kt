package com.ahu.ahutong.ui

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.test.core.app.ActivityScenario
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ahu.ahutong.ui.screen.main.home.CardBalanceEffect
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CardBalanceWindowTest {
    @Test(timeout = 30_000) fun refreshOnlyWhenHomeIsActiveAndResumed() {
        val active = mutableStateOf(false)
        val refreshes = LinkedBlockingQueue<Boolean>()
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent { CardBalanceEffect(active.value) { refreshes.add(active.value) } }
            }
            assertNull(refreshes.poll(400, TimeUnit.MILLISECONDS))
            scenario.onActivity { active.value = true }
            assertEquals(true, refreshes.poll(5, TimeUnit.SECONDS))
            scenario.moveToState(Lifecycle.State.STARTED)
            assertNull(refreshes.poll(400, TimeUnit.MILLISECONDS))
            scenario.moveToState(Lifecycle.State.RESUMED)
            assertEquals(true, refreshes.poll(5, TimeUnit.SECONDS))
            assertNull(refreshes.poll(400, TimeUnit.MILLISECONDS))
        }
    }
}
