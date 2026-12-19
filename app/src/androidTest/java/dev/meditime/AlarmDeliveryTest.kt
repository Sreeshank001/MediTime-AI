package dev.meditime

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class AlarmDeliveryTest {
    @get:Rule val ui=createAndroidComposeRule<MainActivity>()

    @Test fun testAlarmStartsPlayback() {
        val vm=ui.runOnUiThread { ui.activity.vm }
        runBlocking {
            val original=vm.store.flow.first().get("Test")
            try {
                assertTrue(vm.alarms.sync { vm.alarms.test() })
                val due=vm.store.flow.first().get("Test").toLong()
                val played=withTimeout(65000L) {
                    vm.store.flow.first { (it.get("Last playback").toLongOrNull() ?: 0L)>=due }
                }.get("Last playback").toLong()
                android.util.Log.i("MediTimeTest","Playback delay in ms = "+(played-due))
                assertTrue(played-due in 0L..30000L)
            } finally {
                vm.alarms.sync { vm.store.set("Test",original) }
            }
        }
    }
}
