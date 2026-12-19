package dev.meditime.ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.meditime.data.entities.*
import dev.meditime.domain.usecases.*
import dev.meditime.ui.Model
import dev.meditime.family.*
import dev.meditime.ui.State
import dev.meditime.ui.components.*
import dev.meditime.ui.theme.*
import java.time.*
import java.time.format.DateTimeFormatter


fun Medicine.category(today: Long) = when {
    archived -> "Archived"
    !active -> "Paused"
    end!=null && end<today -> "Completed"
    else -> "Active"
}
@Composable fun Library(s: State,go: (String)->Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf("All") }
    var sort by rememberSaveable { mutableStateOf("Name") }
    val today=s.now.date().toEpochDay()
    val meds=s.data.meds.filter { !it.deleted && it.name.contains(query,true) &&
        (filter=="All" || filter==it.category(today) || filter=="Low stock" && it.low) }
        .sortedWith(when(sort) { "Stock" -> compareBy { it.stock }; "Newest" -> compareByDescending { it.created }; else -> compareBy { it.name.lowercase() } })
    Page {
        Row(verticalAlignment=Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Title("Medicines") }
            AddMedicine(go)
        }
        Field("Search medicines",query){query=it}
        Choices(listOf("All","Active","Paused","Completed","Low stock","Archived"),filter){filter=it}
        Hint("Sort by")
        Choices(listOf("Name","Newest","Stock"),sort){sort=it}
        if(meds.isEmpty()) Panel {Heading("No matching medicines"); Hint("Change a filter or add a medicine.")}
        meds.forEach { m ->
            Panel {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Photo(m.photo)
                    Column(Modifier.weight(1f)) {
                        Link(m.name+" "+m.strength){go("detail/"+m.id)}
                        Hint("  "+m.dosage+" · "+m.category(today))
                    }
                }
                val weekly=s.data.schedules.filter {it.medicineId==m.id && it.frequency=="Weekdays"}
                if(weekly.isNotEmpty()) {
                    HorizontalDivider()
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.CalendarMonth,null,tint=MaterialTheme.colorScheme.primary)
                        Heading(daySummary(weekly.first().weekdays))
                    }
                    val labels=mutableListOf<String>()
                    weekly.forEach { labels+=formatTime(LocalTime.of(it.time/60,it.time%60)) }
                    Text(labels.joinToString("  ·  "))
                }
                if(m.tracking) Text(m.stock.amount()+" left"+if(m.low) " · Low stock" else "")
            }
        }
    }
}
@Composable fun Details(vm: Model,s: State,id: Long,go: (String)->Unit,back: ()->Unit) {
    val m=s.data.meds.find { it.id==id } ?: return
    val plans=s.data.schedules.filter { it.medicineId==id }
    val history=s.data.doses.filter { it.medicineId==id && it.scheduled<=s.now }
    var action by rememberSaveable { mutableStateOf("") }
    Page {
        Photo(m.photo,true)
        Title(m.name+" "+m.strength)
        Text(m.type+" · "+m.dosage+" · "+m.instructions)
        if(m.notes.isNotBlank()) Text(m.notes)
        Panel {
            Heading(m.category(s.now.date().toEpochDay())+" · Schedule")
            plans.forEach {
                Hint("Schedule #"+it.id)
                Text(formatTime(LocalTime.of(it.time/60,it.time%60))+" · "+when(it.frequency) {
                    "Weekdays" -> daySummary(it.weekdays)
                    "Hourly" -> "Every "+it.interval+" hours"
                    "Every N days" -> "Every "+it.interval+" days"
                    else -> it.frequency
                })
            }
            Hint(LocalDate.ofEpochDay(m.start).toString()+" — "+(m.end?.let {LocalDate.ofEpochDay(it)} ?: "Continuous"))
        }
        if(m.tracking) Inventory(vm,s,m,plans,go)
        Panel {
            Heading("Adherence · "+history.adherence(s.now)+"%")
            history.takeLast(4).reversed().forEach { Text(it.scheduled.date().toString()); StatusLine(it) }
            Link("Full history"){go("history/$id")}
        }
        if(!m.deleted) {
            Link("QR label",Icons.Rounded.QrCode){go("label/$id")}
            s.records.filter {it.kind=="Batch" && id in it.ids("Medicine IDs")}.forEach { Link("Batch expiry · "+it.day.iso()){go("view/"+it.id)} }
            Action("Edit medicine"){go("edit/$id")}
            Link(if(m.active) "Pause" else "Resume"){action=if(m.active) "Pause" else "Resume"}
            if(!m.archived) Link("Archive"){action="Archive"}
            Link("Delete",Icons.Rounded.Delete){action="Delete"}
        }
    }
    if(action!="") {
        val operation=action
        Confirm("$action "+m.name+"?",if(action=="Resume") "Resume future reminders?" else
            "Stops reminders and keeps history. Pending past reminders will be closed. Delete hides this medicine permanently.",{action=""}) {
            vm.perform({if(operation=="Delete") back()}) { manage(id,operation) }
        }
    }
}
