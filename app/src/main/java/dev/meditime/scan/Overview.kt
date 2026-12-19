package dev.meditime.scan

import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.meditime.data.entities.*
import dev.meditime.domain.usecases.*
import dev.meditime.family.*
import dev.meditime.ui.State
import dev.meditime.ui.components.*
import dev.meditime.ui.screens.low
import kotlinx.coroutines.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private fun Long.shortDay()=LocalDate.ofEpochDay(this).format(DateTimeFormatter.ofPattern("d MMM yyyy"))
private data class RowPlan(val med:Medicine,val batch:Entry?,val issue:String?,val estimate:Supply?)

@Composable private fun plans(s:State):List<RowPlan>? {
    val data=s.data
    var result by remember(data,s.today,s.owner.id){mutableStateOf<List<RowPlan>?>(null)}
    LaunchedEffect(data,s.now/60000,s.owner.id,s.prefs.basis){
        result=withContext(Dispatchers.Default){
            val meds=data.meds.filter { it.active && !it.deleted && !it.archived && (it.end==null || it.end>=s.today) }
            val batches=data.entries.filter { it.kind=="Batch" && it.profileId==s.owner.id &&
                it.status !in listOf("Disposed","Cancelled") && it.stock().signum()>0 }
            meds.map { m ->
                val matches=batches.filter { it.title.trim().equals(m.name.trim(),true) }
                val b=matches.singleOrNull()
                val issue=when {
                    matches.isEmpty() -> null
                    b==null || meds.count{ it.name.trim().equals(m.name.trim(),true) }>1 -> "Multiple matches · review cabinet"
                    b["Sharing"]=="Household" -> "Shared stock · review cabinet"
                    else -> checkBatch(m,b["Strength"],b["Unit"],units(b["Quantity"]))
                }
                val blocked=issue!=null || (b!=null && b.day<s.today)
                RowPlan(m,b,issue ?: if(blocked) "Recorded batch expired" else null,
                    if(blocked) null else supply(m,data.schedules,data.doses,s.now,b?.day,basis=s.prefs.basis))
            }.sortedBy { it.estimate?.shortage ?: Long.MAX_VALUE }
        }
    }
    return result
}

@Composable fun OverviewLink(s:State,go:(String)->Unit){
    val rows=plans(s)
    val soon=rows?.count { (it.estimate?.shortage ?: Long.MAX_VALUE)<=s.today+7 }
    Link(if(soon!=null && soon>0) "Medication overview · $soon refill alert"+if(soon==1)"" else "s"
        else "Medication overview"){ go("overview") }
}

@Composable fun Overview(s:State,go:(String)->Unit){
    val rows=plans(s)
    val gaps=s.data.doses.count { it.status==Status.Missed && it.localDay in s.today-6..s.today }
    val expiring=s.records.filter { it.kind=="Batch" && it.status !in listOf("Cancelled","Disposed") &&
        it.stock().signum()>0 && it.expiry(s.today)!="Within recorded period" }.sortedBy{it.day}
    Page {
        Title("Medication overview")
        Hint(s.owner.name+"  /  "+s.today.shortDay())
        if(rows==null) LinearProgressIndicator() else {
            Panel(MaterialTheme.colorScheme.primaryContainer){
                Heading(rows.count{it.med.low}.toString()+" low stock   ·   "+expiring.size+" expiry alerts")
                Text(rows.count{it.issue!=null}.toString()+" cabinet checks   ·   $gaps unanswered in 7 days")
                Link("Explore reminder patterns"){go("rhythm")}
            }
            Heading("Refill outlook")
            Hint("First dose your recorded stock cannot cover. Alerts appear seven days ahead. Expiry is checked separately.")
            if(rows.isEmpty()) Hint("Add an active medicine to see its schedule.")
            rows.forEach { row ->
                val m=row.med
                val plan=row.estimate
                val day=plan?.shortage
                Panel {
                    Heading(m.name+" · "+m.strength)
                    if(m.tracking) Text(m.stock.amount()+" in stock"+if(m.low)" · Low stock" else "")
                    when {
                        row.issue!=null -> Hint("Forecast paused until stock is verified.")
                        plan==null -> Hint("Enable tracking and a schedule for an estimate.")
                        day==null -> Hint("No projected shortage through "+plan.through.shortDay())
                        day<=s.today+7 -> Heading("Refill alert · "+day.shortDay())
                        else -> Text("First shortfall · "+day.shortDay())
                    }
                    row.issue?.let { Text(it) }
                    val left=plan?.surplus
                    if(left!=null && row.batch!=null){
                        Heading("Possible waste · "+left.amount()+" tablets")
                        Hint("After scheduled doses through "+row.batch.day.shortDay()+". Check the batch before buying more.")
                    }
                    Link("Review stock"){go("detail/"+m.id)}
                    if(row.issue!=null) Link("Check cabinet"){go("list/Batch")}
                }
            }
        }
        Heading("Expiry watch")
        if(expiring.isEmpty()) Hint("No recorded batches within their alert period.")
        expiring.forEach { b -> Link(b.title+" · "+b.expiry(s.today)+" · "+b.day.shortDay()){go("view/"+b.id)} }
        Link("Medicine cabinet"){go("list/Batch")}
        Link("Compare a prescription"){go("rxscan")}
        Hint("Projections assume all pending doses are used. Waste estimates need one personal tablet batch matching name, strength and stock. Keep the two stock records in sync. Never change a dose to use surplus.")
    }
}