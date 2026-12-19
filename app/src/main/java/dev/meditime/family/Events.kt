package dev.meditime.family

import dev.meditime.data.entities.*
import dev.meditime.domain.usecases.*
import java.time.*
import kotlin.math.*

fun Entry.dates(from:Long,to:Long):Sequence<Long> {
    val interval=this["Repeat days"].toLongOrNull()?.takeIf {it in 1..3650}
    if(interval==null || kind !in listOf("Appointment","Reading")) return sequenceOf(day).filter { it in from..to }
    val first=day+((from-day).coerceAtLeast(0)+interval-1)/interval*interval
    return generateSequence(first){it+interval}.takeWhile {it<=to && it<=(this["Repeat until"].dayOrNull() ?: Long.MAX_VALUE)}
}
fun Entry.events(from:Long,to:Long):List<Long> {
    if(status in listOf("Cancelled","Completed","Disposed")) return emptyList()
    val start=from.date().toEpochDay()
    val end=to.date().toEpochDay()
    val at=mutableListOf<Long>()
    when(kind) {
        "Appointment","Reading" -> {
            val leads=this["Reminders"].split(",").mapNotNull {it.trim().toLongOrNull()?.takeIf {v->v in 0..525600}}
            if(leads.isNotEmpty()) dates(start,end+leads.max()/1440+1).forEach { date ->
                leads.forEach {at+=wall(date,minute)-it*MINUTE}
            }
        }
        "Batch" -> if(stock().signum()>0) {
            at+=wall(day-(this["Alert days"].toLongOrNull() ?: 30),540)
            at+=wall(day,540)
        }
        "Refill" -> at+=wall(day,minute)
        "Course" -> if(status=="Active") this["End date"].dayOrNull()?.let {at+=wall(it,1200)}
    }
    this["Follow-up"].dayOrNull()?.let {at+=wall(it,540)}
    return at.filter {it in from..to}.distinct()
}
fun Entry.eventKind()=when(kind) {"Batch"->"Inventory date";"Reading"->"Measurement reminder";"Course"->"Course end date";else->"Calendar reminder"}
