package dev.meditime
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.*
import java.io.File

class JourneyTest {
    @get:Rule val ui=createAndroidComposeRule<MainActivity>()
    private fun find(label:String,partial:Boolean=false):SemanticsNodeInteraction {
        val nodes=ui.onAllNodesWithText(label,substring=partial)
        ui.waitUntil(30000){nodes.fetchSemanticsNodes().isNotEmpty()}
        return nodes.onFirst()
    }
    private fun capture(name:String){
        ui.waitForIdle()
        ui.runOnIdle {
            val view=ui.activity.window.decorView
            val b=Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888)
            view.draw(Canvas(b))
            File(ui.activity.filesDir,"demo-$name.png").outputStream().use{b.compress(Bitmap.CompressFormat.PNG,100,it)}
            b.recycle()
        }
    }
    @Test fun sampleReview(){
        Assume.assumeTrue(BuildConfig.JUDGE)
        ui.waitUntil(20000){ui.onAllNodesWithText("Start family demo").fetchSemanticsNodes().isNotEmpty() || ui.onAllNodesWithText("Fictional demo · Reset and privacy").fetchSemanticsNodes().isNotEmpty()}
        if(ui.onAllNodesWithText("Start family demo").fetchSemanticsNodes().isNotEmpty()){capture("welcome");find("Start family demo").performScrollTo().performClick()}
        else {
            find("Fictional demo · Reset and privacy").performScrollTo().performClick()
            find("Reset demo").performScrollTo().performClick()
            find("Confirm").performClick()
            find("Back").performClick()
        }
        find("Fictional demo · Reset and privacy")
        capture("today")
        find("Medication overview",true).performScrollTo().performClick()
        find("Refill alert ·",true)
        capture("overview")
        find("Possible waste",true).performScrollTo()
        capture("waste")
        find("Back").performClick()
        find("Scan").performClick()
        find("Updated").performScrollTo().performClick()
        find("Recognized lines").performScrollTo()
        capture("scan")
        find("Veluna",true).performScrollTo().performClick()
        find("Verify every field").performScrollTo()
        capture("fields")
        find("Review replacement").performScrollTo().assertIsEnabled()
        capture("compare")
        find("Review replacement").performClick()
        find("Confirm").performClick()
        find("Sort by")
        find("Veluna 20 mg",true).performScrollTo()
        capture("meds")
        find("Today").performClick()
        find("Medication overview",true).performScrollTo().performClick()
        find("Strength differs",true).performScrollTo()
        ui.onAllNodesWithText("Possible waste",substring=true).assertCountEquals(0)
        capture("check")
        find("Back").performClick()
        find("Scan").performClick()
        find("Packaging").performScrollTo().performClick()
        find("Package").performScrollTo().performClick()
        find("Veluna",true).performScrollTo().performClick()
        find("Veluna · 20 mg").performScrollTo().performClick()
        find("Possible strength mismatch").performScrollTo()
        capture("mismatch")
        find("Insights").performClick()
        find("Evening reminders")
        find("Why this window?")
        capture("insights")
    }
}
