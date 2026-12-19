package dev.meditime

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import dev.meditime.ui.components.*
import dev.meditime.ui.theme.Style
import dev.meditime.settings.Options
import org.junit.*
import androidx.compose.runtime.mutableStateOf
import dev.meditime.ui.screens.DoseFields

class UiTest {
    @get:Rule val compose=createComposeRule()
    @Test fun doseSelection() {
        val amount=mutableStateOf("")
        val unit=mutableStateOf("")
        compose.setContent { Style(Options()) { DoseFields(amount.value,unit.value,{amount.value=it},{unit.value=it}) } }
        compose.onNodeWithText("Quantity").performTextInput("0.5")
        compose.onNodeWithText("Unit").performClick()
        compose.onNodeWithText("tablet").performClick()
        compose.onNodeWithText("Take 0.5 tablet").assertIsDisplayed()
        compose.onNodeWithText("tablet").performClick()
        compose.onNodeWithText("mL").performClick()
        compose.onNodeWithText("Take 0.5 mL").assertIsDisplayed()
    }
    @Test fun localizedDose() {
        val language=mutableStateOf("Hindi")
        compose.setContent {
            Style(Options(mapOf("Interface" to language.value))) { DoseFields("2","tablet",{},{}) }
        }
        compose.onNodeWithText("2 गोलियाँ लें").assertIsDisplayed()
        compose.runOnIdle {language.value="Telugu"}
        compose.onNodeWithText("2 మాత్రలు తీసుకోండి").assertIsDisplayed()
    }
    @Test fun offlineRhythmDemo() {
        var closed=false
        compose.setContent { Style(Options()) { dev.meditime.rhythm.RhythmScreen(null,{closed=true}) } }
        fun checkText(value:String) {
            compose.waitUntil(10000) { compose.onAllNodesWithText(value).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText(value).performScrollTo().assertIsDisplayed()
        }
        checkText("Evening reminders")
        compose.onNodeWithText("Sample B").performClick()
        checkText("Morning reminders")
        compose.onNodeWithText("Exit demo").performScrollTo().performClick()
        compose.runOnIdle {Assert.assertTrue(closed)}
    }
    @Test fun largeControls() {
        var called=false
        compose.setContent { Style(Options(mapOf("Elderly" to "true"))) { Action("Taken"){called=true} } }
        compose.onNodeWithText("Taken").assertHasClickAction().performClick()
        compose.runOnIdle { Assert.assertTrue(called) }
    }
    @Test fun cancelDestructive() {
        var accepted=false
        compose.setContent { Style(Options()) { Confirm("Delete?","Remove",{}){accepted=true} } }
        compose.onNodeWithText("Cancel").performClick()
        compose.runOnIdle { Assert.assertFalse(accepted) }
    }
}
