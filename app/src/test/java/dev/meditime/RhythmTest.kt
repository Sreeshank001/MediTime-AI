package dev.meditime
import dev.meditime.rhythm.*
import dev.meditime.scan.*
import org.junit.Assert.*
import org.junit.Test
class RhythmTest {
    @Test fun comparison(){
        val raw="Veluna 10 mg 1 tablet once daily 08:00 14 days after food"
        val v=extract(raw)
        assertTrue(valid(v))
        assertFalse(valid(extract(raw.replace("1 tablet",""))))
        assertFalse(valid(extract(raw+" twice daily")))
        for(bad in listOf("1/2","1–2",".5","1,5"))assertEquals("",extract(raw.replace("1 tablet","$bad tablet"))[2])
        assertEquals("Insufficient information",packageResult("Veluna 10 mg + 20 mg","Veluna","10 mg"))
        assertEquals(1,distance("veluna","velana"))
        assertEquals(1,differences(v,extract(raw.replace("10 mg","20 mg"))).size)
        assertEquals("Possible strength mismatch",packageResult(raw,"Veluna","20 mg"))
    }
    @Test fun individualChangeClassification(){
        val original=listOf("Veluna","10 mg","1 tablet","1","08:00","14","after food")
        val changed=listOf("Taviron","15 mg","2 tablets","2","12:00","21","before food")
        for(index in fields.indices) {
            val updated=original.toMutableList().apply {set(index,changed[index])}
            assertTrue(differences(original,updated).single().startsWith(fields[index]+" · "))
        }
        assertTrue(differences(original,original).isEmpty())
    }
    @Test fun evaluation(){
        for(b in listOf(0,2)){
            val rows=Rhythm.sample(21000,b)
            val train=rows.take(126)
            val test=rows.drop(126)
            assertTrue(train.last().day<test.first().day)
            val w=Rhythm.fit(train)
            val mean=train.count{it.gap}/126.0
            fun loss(f:(LogPoint)->Double)=test.map{val e=f(it)-(if(it.gap)1.0 else 0.0);e*e}.average()
            val model=loss{Rhythm.probability(w,it)}
            val base=loss{mean}
            val cm=IntArray(4)
            test.forEach{cm[(if(it.gap)2 else 0)+(if(Rhythm.probability(w,it)>=0.5)1 else 0)]++}
            val pos=test.filter{it.gap}
            val neg=test.filterNot{it.gap}
            val auc=pos.flatMap {a->neg.map {z->
                val diff=Rhythm.probability(w,a)-Rhythm.probability(w,z)
                if(diff>0)1.0 else if(diff<0)0.0 else 0.5
            }}.average()
            println("AUC=$auc")
            val start=System.nanoTime()
            repeat(1000){Rhythm.probability(w,test[it%42])}
            println("band=$b Brier=$model baseline=$base TN FP FN TP="+cm.joinToString()+" ns="+(System.nanoTime()-start)/1000)
            assertTrue(model<base)
            assertEquals(b,Rhythm.analyze(rows,(0..2).map{21000L to it})!!.lead!!.band)
            assertNull(Rhythm.analyze(rows.take(7),emptyList()))
        }
    }
}
