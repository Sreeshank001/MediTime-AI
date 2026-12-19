package dev.meditime.family

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.unit.dp
import dev.meditime.data.entities.*
import dev.meditime.data.repository.*
import dev.meditime.domain.usecases.*
import dev.meditime.ui.Model
import dev.meditime.ui.State
import dev.meditime.ui.components.*
import dev.meditime.ui.theme.*
import java.time.*
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.*
import org.json.JSONObject

val titles=mapOf("Reading" to "Health","Document" to "Document vault","Batch" to "Medicine cabinet","Expense" to "Expenses",
    "Appointment" to "Appointments","Course" to "Treatment & discharge","Voice" to "Voice library","Trip" to "Trips","Refill" to "Refill reminders")
fun Entry.search(query:String)=title.contains(query,true) || JSONObject(info).let { o->
    o.keys().asSequence().any {it !in listOf("Files","Audio","Reference") && o.optString(it).contains(query,true)}
}
@Composable fun RecordList(vm:Model,s:State,kind:String,go:Open) {
    var query by rememberSaveable {mutableStateOf("")}
    var filter by rememberSaveable {mutableStateOf("All")}
    var count by rememberSaveable {mutableIntStateOf(30)}
    val list=s.records.filter {it.kind==kind}
    val options=when(kind){
        "Document" -> listOf("Favorite")+categories.getValue(kind).split("|")
        "Batch" -> listOf("Available","Out of stock","Low stock","Expiring soon","Expired")
        "Appointment" -> listOf("Upcoming","Completed","Cancelled","Rescheduled")
        else -> emptyList()
    }
    Page {
        Title(titles[kind] ?: kind)
        Action("Add "+kind.lowercase()){go("form/$kind/0")}
        if(kind=="Appointment") Link("Doctor directory"){go("doctors")}
        if(kind=="Batch") {
            Hint("Recorded purchase value · ₹"+list.sumOf {it["Price"].toBigDecimalOrNull() ?: java.math.BigDecimal.ZERO})
            Link("Scan medicine label"){go("scan")}
        }
        if(kind=="Expense") Expenses(vm,s,go)
        if(kind=="Reading" && list.isNotEmpty()) Trends(s,list,go)
        Field("Search by name, details or date",query){query=it}
        if(options.isNotEmpty()) Choices(listOf("All")+options,filter){filter=it}
        val matches=list.filter {
            (it.search(query) || it.day.iso().contains(query)) &&
            when(filter){
                "All"->true
                "Upcoming"->it.status !in listOf("Cancelled","Completed") && it.dates(s.today,s.today+3650).any()
                else->it.status==filter || it["Category"]==filter || kind=="Batch" && filter in listOf(it.balance(),it.expiry(s.today))
            }
        }.let {if(kind in listOf("Batch","Appointment")) it.sortedBy {e->e.day} else it}
        if(matches.isEmpty()) Hint("No matching records.")
        matches.take(count).forEach {e->Panel {
            Link(e.title+" "+e.status){go("view/"+e.id)}
            if(kind=="Batch") BatchStatus(e,s) else Hint(e.day.iso()+" · "+e.minute.hm()+" "+when(kind){
                "Reading"->e.reading()
                "Expense"->e["Currency"]+" "+e["Amount"]
                else->e["Category"]
            })
        }}
        if(matches.size>count) Link("Show more"){count+=30}
    }
}
@Composable fun RecordView(vm:Model,s:State,id:Long,go:Open,back:()->Unit) {
    val e=s.records.find {it.id==id} ?: return
    val mine=e.profileId==s.owner.id
    var confirm by remember {mutableStateOf("")}
    Page {
        Hint((s.data.profiles.find {it.id==e.profileId}?.name.orEmpty())+" · "+e.kind)
        Title(e.title)
        if(e.kind=="Batch") BatchStatus(e,s) else Heading(e.day.iso()+" · "+e.minute.hm()+" "+e.status)
        val info=JSONObject(e.info)
        info.keys().asSequence().filter {it !in links+listOf("Files","Audio","Reference","Packed","Profiles") && info.optString(it).isNotBlank()}.forEach {Text(it+" · "+e[it])}
        if(!mine) { Hint("Shared household item. Switch to its owner to edit.");return@Page }
        if(e.kind=="Voice") VoiceRecorder(e["Audio"],null)
        e["Files"].split(",").filter(String::isNotBlank).forEach {DocumentImage(it)}
        s.data.meds.filter {it.id in e.ids("Medicine IDs")}.forEach {Link(it.name){go("detail/"+it.id)}}
        s.records.filter {it.id in e.ids("Document IDs")}.forEach {Link(it.title){go("view/"+it.id)}}
        if(e.kind=="Reading") {
            val v=e["Value"].toDoubleOrNull()
            if(v!=null && (v<(e["Target minimum"].toDoubleOrNull() ?: -Double.MAX_VALUE) || v>(e["Target maximum"].toDoubleOrNull() ?: Double.MAX_VALUE))) Hint("Outside your entered range")
        }
        when(e.kind) {
            "Batch" -> { AdjustBatch(vm,s,e);Link("Record purchase expense"){go("form/Expense/0")} }
            "Course" -> Course(vm,s,e,go)
            "Trip" -> Packing(vm,s,e)
            "Document" -> {
                Link(if(e.status=="Favorite") "Remove favorite" else "Favorite"){vm.perform {put(e.copy(status=if(e.status=="Favorite") "" else "Favorite"))}}
                Link("Enter medicine from prescription"){go("prescription/"+e.id)}
            }
            "Appointment" -> {
                Choices(listOf("Completed","Cancelled","Rescheduled"),e.status){confirm=it}
                Link("Add prescription"){go("form/Document/0")}
                Link("Record consultation expense"){go("form/Expense/0")}
                Link("Schedule follow-up"){go("form/Appointment/0")}
                Link("Add medicine"){go("edit/0")}
            }
        }
        if(e.kind!="Course" || e.status!="Active") Link("Edit record",Icons.Rounded.Edit){go("form/"+e.kind+"/$id")}
        Link("Delete record",Icons.Rounded.Delete){confirm="Delete"}
        if(confirm!="") {
            val action=confirm
            Confirm("$action · "+e.title+"?",if(action=="Delete")"Linked medicine alarms are managed separately." else "Update appointment status?",{confirm=""}){
                if(action=="Delete") vm.perform(back) { atomic {
                    check(dao.entry(id)==e)
                    s.records.filter {it.kind=="Stage" && it["Course ID"]=="$id" || it.kind=="Movement" && it["Batch"]=="$id"}.forEach {dao.remove(it)}
                    dao.remove(e)
                }} else vm.perform({if(action=="Rescheduled")go("form/Appointment/$id")}) {put(e.copy(status=action))}
            }
        }
    }
}