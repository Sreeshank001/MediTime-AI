package dev.meditime

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.meditime.family.*
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

class NativePdfTest {
    @Test fun renderMultiplePagesAndLabels(){
        val context=ApplicationProvider.getApplicationContext<Context>()
        val pdf=reportPdf("Test",List(85){"Long line ".repeat(15)+" हिन्दी తెలుగు"})
        assertTrue(render(context,pdf,0).second>1)
        val raw=PREFIX+UUID.randomUUID()
        for((w,h) in listOf(25 to 25,40 to 25,50 to 30)) {
            val labels=labelSheet(raw,w,h)
            assertTrue(labels.pdf())
            assertEquals(1,render(context,labels,0).second)
        }
    }
}