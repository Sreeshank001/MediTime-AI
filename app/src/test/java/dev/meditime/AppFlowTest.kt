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
@Config(sdk=[35],application=MediTime::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AppFlowTest {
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
    @Test @Config(qualifiers="w720dp-h900dp-night")
    fun darkTabletSelection() {
        val selected=mutableIntStateOf(96)
        ui.runOnUiThread {
            ui.activity.setContent {
                Style(Options(mapOf("Theme" to "Dark","Elderly" to "true"))) {
                    Surface(color=MaterialTheme.colorScheme.background) {
                        Page {
                            DayPicker(selected.intValue) {selected.intValue=it}
                            WeeklyPreview(dev.meditime.domain.usecases.weeklyPreview(
                                selected.intValue,listOf(480),0,null,1704067200000L),true)
                        }
                    }
                }
            }
        }
        find("Every Sat, Sun").assertExists()
        find("Mon–Fri").performClick()
        find("Every Mon, Tue, Wed, Thu, Fri").assertExists()
        capture("tablet-night")
        ui.runOnIdle { Assert.assertEquals(31,selected.intValue) }
    }
    @Test fun introductionToSavedMedicine() {
        find("Never miss your medicine.").assertExists()
        find("Next").performScrollTo().performClick()
        find("Manage your daily medication schedule.").assertExists()
        ui.waitForIdle()
        find("Next").performScrollTo().performClick()
        find("Set up reminders").performScrollTo().performClick()
        find("Continue").performScrollTo().performClick()
        ui.waitUntil(10000) { ui.onAllNodesWithContentDescription("Add medicine").fetchSemanticsNodes().isNotEmpty() }
        capture("home")
        ui.onNodeWithContentDescription("Add medicine").performClick()
        find("Medicine name").performScrollTo().performTextInput("Fictional sample")
        find("Quantity").performScrollTo().performTextInput("1")
        find("Unit").performScrollTo().performClick()
        find("tablet").performClick()
        find("Take 1 tablet").performScrollTo()
        capture("dose")
        find("Next").performScrollTo().performClick()
        find("Specific days").performScrollTo().performClick()
        find("Next").assertIsNotEnabled()
        find("Sat–Sun").performScrollTo().performClick()
        find("Every Sat, Sun").assertExists()
        find("Clear").performScrollTo().performClick()
        listOf("Monday","Wednesday","Friday").forEach {
            find(it).performScrollTo().performClick()
            find(it).assertIsOn()
        }
        find("Every Mon, Wed, Fri").performScrollTo()
        capture("days")
        find("Next reminders").performScrollTo()
        capture("preview")
        repeat(2) { find("Next").performScrollTo().performClick() }
        find("Enable stock tracking").performScrollTo().performClick()
        find("Current stock").performScrollTo().performTextReplacement("30")
        find("Consumed per dose").performScrollTo().performTextInput("1.5")
        find("Next").performScrollTo().performClick()
        find("Save medicine").performScrollTo().performClick()
        find("Medicines").performClick()
        ui.waitUntil(15000) { ui.onAllNodesWithText("Fictional sample",substring=true).fetchSemanticsNodes().isNotEmpty() }
        find("  1 tablet · Active").assertExists()
        find("Every Mon, Wed, Fri").performScrollTo()
        capture("library")
        ui.onAllNodesWithText("Fictional sample",substring=true).onFirst().performScrollTo().performClick()
        find("Edit medicine").performScrollTo().performClick()
        find("Next").performScrollTo().performClick()
        find("Every Mon, Wed, Fri").assertExists()
        find("Friday").performScrollTo().performClick()
        find("Every Mon, Wed").assertExists()
    }
}
