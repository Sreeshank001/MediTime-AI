package dev.meditime

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import android.graphics.Bitmap
import android.graphics.Canvas
import java.io.File
import androidx.activity.compose.setContent
import dev.meditime.ui.screens.DayPicker
import dev.meditime.ui.screens.WeeklyPreview
import dev.meditime.ui.components.Page
import dev.meditime.ui.theme.Style
import dev.meditime.settings.Options
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.material3.Surface
import androidx.compose.material3.MaterialTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],application=MediTime::class,qualifiers="w412dp-h915dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RhythmFlowTest {
    @get:Rule val ui=createAndroidComposeRule<MainActivity>()
    private fun capture(name:String) = ui.runOnIdle {
        val view=ui.activity.window.decorView
        val bitmap=Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        File("build/reports/meditime/$name.png").apply {
            parentFile?.mkdirs()
            outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }
        }
        bitmap.recycle()
    }
    private fun find(label: String): SemanticsNodeInteraction {
        try {
            ui.waitUntil(10000) { ui.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty() }
        } catch(e: ComposeTimeoutException) {
            throw AssertionError(label+" missing. "+ui.onRoot().printToString(),e)
        }
        return ui.onAllNodesWithText(label).onFirst()
    }

    @Test fun compareAndLeaveDemo() {
        ui.runOnUiThread {
            ui.activity.setContent {
                Style(Options()) {
                    Surface(color=MaterialTheme.colorScheme.background) {
                        dev.meditime.ui.screens.Welcome(ui.activity.vm,dev.meditime.ui.State(dev.meditime.data.repository.Snapshot(emptyList(),emptyList(),emptyList(),emptyList(),listOf(dev.meditime.data.entities.Profile(1,"Demo"))),Options(),0))
                    }
                }
            }
        }
        find("Try the offline AI demo").performScrollTo()
        capture("intro")
        find("Try the offline AI demo").performClick()
        find("Evening reminders").assertExists()
        ui.waitForIdle()
        capture("evening")
        find("Sample B").performClick()
        find("Morning reminders").assertExists()
        ui.waitForIdle()
        capture("morning")
        find("How Rhythm learns").performScrollTo().performClick()
        find("Return to setup").performScrollTo()
        capture("model")
        find("Return to setup").performClick()
        find("Never miss your medicine.").assertExists()
    }
}
