package dev.meditime.scan

import dev.meditime.data.entities.*
import dev.meditime.domain.usecases.*
import java.time.ZoneId

data class Supply(val shortage:Long?, val surplus:Long?, val through:Long)

// Use the same local-time and elapsed-time rules as the alarm scheduler.
// Reserve outstanding doses once, excluding resolved occurrences even if logged early.
fun supply(m:Medicine, schedules:List<MedicineSchedule>, doses:List<DoseOccurrence>,
           now:Long, expiry:Long?, zone:ZoneId=ZoneId.systemDefault(), basis:ZoneId=zone):Supply? {
    val plans=schedules.filter { it.enabled && it.medicineId==m.id }
    if(!m.active || m.archived || m.deleted || !m.tracking || m.consumption<=0 || plans.isEmpty()) return null
    val today=now.date(zone).toEpochDay()
    val through=today+365
    val limit=wall(through+1,0,zone)-1
    val known=doses.filter { it.medicineId==m.id }
    val recorded=known.mapTo(hashSetOf()){it.scheduleId to it.scheduled}
    val localDays=known.mapTo(hashSetOf()){it.scheduleId to it.localDay}
    val future=plans.flatMap { plan ->
        generate(m,plan,now,now,if(plan.scheduleType=="Local") basis else zone,limit).filter {
            it.scheduled<=limit && (it.scheduleId to it.scheduled) !in recorded &&
                (plan.scheduleType!="Local" || (plan.id to it.scheduled.date(zone).toEpochDay()) !in localDays)
        }
    }
    val demand=(future+known.filter { it.open && it.due<=limit }).sortedBy { it.due }
    var stock=m.stock
    var shortage:Long?=null
    var surplus=if(expiry!=null && expiry in today..through) stock else null
    for(d in demand){
        val day=maxOf(today,d.due.date(zone).toEpochDay())
        if(stock<d.cost && shortage==null) shortage=day
        stock=stock-deduction(stock,d.cost)
        if(surplus!=null && day<=expiry!!) surplus=stock
    }
    return Supply(shortage,surplus,through)
}

fun checkBatch(m:Medicine, strength:String, unit:String, quantity:Long?):String? {
    fun clean(s:String)=s.lowercase().filterNot { it.isWhitespace() }
    return when {
        strength.isBlank() || m.strength.isBlank() -> "Check missing strength"
        clean(strength)!=clean(m.strength) -> "Strength differs · "+strength+" vs "+m.strength
        clean(m.type)!="tablet" || clean(unit) !in setOf("tablet","tablets") -> "Tablet units required for an estimate"
        quantity!=m.stock -> "Cabinet and tracked quantities differ"
        else -> null
    }
}