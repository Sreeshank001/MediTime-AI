package dev.meditime
import androidx.test.platform.app.InstrumentationRegistry
import dev.meditime.family.bitmap
import dev.meditime.scan.*
import org.junit.Test
import org.junit.Assert.*
import android.util.Log
class ScanTest {
    @Test fun actualSamples(){
        val assets=InstrumentationRegistry.getInstrumentation().targetContext.assets
        for(name in listOf("Previous","Updated","Package")){
            val image=bitmap(assets.open("$name.png").use{it.readBytes()})
            val lines=recognize(image).lines.map{it.text}
            Log.i("ScanBench","$name = $lines")
            val row=lines.first {it.contains("Veluna",true)}
            if(name=="Package")assertEquals("Possible strength mismatch",packageResult(row,"Veluna","20 mg"))
            else assertTrue(valid(extract(row)))
        }
    }
    @Test fun evaluation(){
        val files=InstrumentationRegistry.getInstrumentation().context.assets
        val truth=files.open("truth.txt").bufferedReader().use {it.readLines()}
        var expected=0;var found=0;var correct=0;var uncertain=0;var elapsed=0L
        truth.forEachIndexed {i,line->
            val image=bitmap(files.open("case$i.png").use{it.readBytes()})
            val start=System.nanoTime()
            val prediction=recognize(image).lines.map{extract(it.text)}.firstOrNull{it[1].isNotBlank()}?:List(7){""}
            elapsed+=System.nanoTime()-start
            if(!valid(prediction))uncertain++
            image.recycle()
            line.split("|").forEachIndexed {k,value->
                if(value.isNotBlank())expected++
                if(prediction[k].isNotBlank()){
                    found++
                    if(value.equals(prediction[k],true))correct++
                }
            }
        }
        Log.i("ScanBench","cases="+truth.size+" expected=$expected found=$found correct=$correct inconclusive=$uncertain meanMs="+elapsed/30000000.0)
        assertEquals(30,truth.size)
        assertTrue(correct>0)
    }
}
