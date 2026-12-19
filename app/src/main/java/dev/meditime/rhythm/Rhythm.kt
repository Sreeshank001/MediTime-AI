package dev.meditime.rhythm

import dev.meditime.data.entities.DoseOccurrence
import dev.meditime.data.entities.Status
import java.time.*
import kotlin.math.exp

// Only schedule context and the final log status are used. Never pass a medication name.
data class LogPoint(val day:Long,val band:Int,val gap:Boolean)
data class Forecast(val day:Long,val band:Int,val score:Double,val count:Int,val gaps:Int)
data class Pattern(val n:Int,val gaps:Int,val forecasts:List<Forecast>,val typical:Double) {
    val lead get()=forecasts.firstOrNull()?.takeIf { it.score >= typical+0.10 && it.gaps>=2 }
}

object Rhythm {
    val names=listOf("Morning","Afternoon","Evening","Overnight")
    val times=listOf("05–12","12–17","17–22","22–05")
    fun band(hour:Int)=when(hour){in 5..11->0;in 12..16->1;in 17..21->2;else->3}
    private fun stamp(at:Long,zone:ZoneId)=Instant.ofEpochMilli(at).atZone(zone)

    fun history(rows:List<DoseOccurrence>,now:Long,zone:ZoneId):List<LogPoint> {
        val today=stamp(now,zone).toLocalDate().toEpochDay()
        return rows.asSequence().filter { it.status==Status.Taken || it.status==Status.Missed }
            .filter { it.scheduled<now && (it.actual ?: it.scheduled)<=now }
            .map {
                val time=stamp(it.scheduled,zone)
                LogPoint(time.toLocalDate().toEpochDay(),band(time.hour),it.status==Status.Missed)
            }.filter {it.day in today-56 until today}.sortedBy {it.day}.toList()
    }
    fun upcoming(rows:List<DoseOccurrence>,now:Long,zone:ZoneId)=rows.asSequence()
        .filter {it.status==Status.Upcoming && it.scheduled in (now+1)..(now+7*86400000L)}
        .map {stamp(it.scheduled,zone)}.map {it.toLocalDate().toEpochDay() to band(it.hour)}
        .distinct().sortedBy {it.first}.toList()

    // Fictional eight-week histories. No Room writes or alarms.
    fun sample(today:Long,focus:Int)=(-56 until 0).flatMap { i->
        (0..2).map { b->LogPoint(today+i,b,
            if(b==focus) (i+56)%5 in 0..2 else (i+56+b)%13==0) }
    }

    // Intercept, four dayparts, weekend flag, four daypart × weekend interactions.
    private fun features(day:Long,band:Int):IntArray {
        val weekend=LocalDate.ofEpochDay(day).dayOfWeek.value>=6
        return if(weekend) intArrayOf(0,1+band,5,6+band) else intArrayOf(0,1+band)
    }
    private fun predict(w:DoubleArray,x:IntArray)=1.0/(1.0+exp(-x.sumOf { w[it] }))
    internal fun fit(rows:List<LogPoint>):DoubleArray {
        val w=DoubleArray(10)
        val xs=rows.map {features(it.day,it.band)}
        // Full-batch gradient descent on regularized binary cross entropy.
        repeat(180) {
            val g=DoubleArray(10)
            xs.forEachIndexed {i,x->
                val error=predict(w,x)-(if(rows[i].gap) 1.0 else 0.0)
                for(j in x) g[j]+=error
            }
            for(j in w.indices) w[j]-=0.8*(g[j]+if(j==0) 0.0 else 1.5*w[j])/rows.size
        }
        return w
    }
    internal fun probability(w:DoubleArray,row:LogPoint)=predict(w,features(row.day,row.band))
    fun analyze(rows:List<LogPoint>,slots:List<Pair<Long,Int>>):Pattern? {
        val gaps=rows.count {it.gap}
        if(rows.size<14 || rows.distinctBy {it.day}.size<7) return null
        val typical=gaps.toDouble()/rows.size
        if(gaps==0 || gaps==rows.size) return Pattern(rows.size,gaps,emptyList(),typical)
        val weights=fit(rows)
        val groups=rows.groupBy {it.band}
        val candidates=slots.mapNotNull { (day,b)->
            val evidence=groups[b] ?: return@mapNotNull null
            if(evidence.size<5) return@mapNotNull null
            Forecast(day,b,predict(weights,features(day,b)),evidence.size,evidence.count {it.gap})
        }.sortedByDescending {it.score}
        return Pattern(rows.size,gaps,candidates,typical)
    }
}
