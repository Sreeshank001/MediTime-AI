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

import kotlinx.coroutines.flow.first

fun Entry.stageEnd()=requireNotNull(this["End date"].dayOrNull())
fun Entry.stages(rows:List<Entry>)=rows.filter { it.kind=="Stage" && it.profileId==profileId && it["Course ID"]==id.toString() }.sortedBy {it.day}
fun overlap(a:Entry,b:Entry)=a.title.equals(b.title,true) && a.day<=b.stageEnd() && b.day<=a.stageEnd()
suspend fun Medicines.activate(course:Entry,expected:List<Entry>,zone:ZoneId)=atomic {
    check(dao.entry(course.id)==course && course.status!="Active")
    val rows=course.stages(dao.entries().first())
    check(rows==expected && rows.isNotEmpty())
    val meds=rows.map {stage->
        val m=Medicine(name=stage.title,strength=stage["Strength"],dosage=stage["Dosage"],type="Other",
            instructions=stage["Instructions"],notes=course.title,photo="",stock=0,threshold=0,consumption=0,tracking=false,
            start=stage.day,end=stage.stageEnd(),profileId=course.profileId)
        val plans=stage["Times"].split(",").map {
            val t=LocalTime.parse(it).toSecondOfDay()/60
            MedicineSchedule(medicineId=0,time=t,frequency="Custom",weekdays=0,interval=1,anchor=wall(stage.day,t))
        }
        check(plans.any {generate(m,it,m.created,m.created,zone).isNotEmpty()})
        save(m,plans,null)
    }
    put(course.with("Medicine IDs",meds.joinToString(",")).copy(status="Active"))
}
@Composable fun Course(vm:Model,s:State,e:Entry,go:Open) {
    val stages=e.stages(s.records)
    var name by rememberSaveable {mutableStateOf("")}
    var dose by rememberSaveable {mutableStateOf("")}
    var strength by rememberSaveable {mutableStateOf("")}
    var times by rememberSaveable {mutableStateOf("")}
    var instructions by rememberSaveable {mutableStateOf("")}
    var start by rememberSaveable {mutableStateOf(e.day.iso())}
    var end by rememberSaveable {mutableStateOf("")}
    var confirm by remember {mutableStateOf(false)}
    Heading("Treatment timeline")
    stages.forEach {stage->
        Panel {
            Heading(stage.title+" "+stage["Strength"]+" · "+stage["Dosage"])
            Text(stage.day.iso()+" – "+stage["End date"]+" · "+stage["Times"])
            Text(stage["Instructions"])
            val total=stage.stageEnd()-stage.day+1
            val elapsed=(s.today-stage.day).coerceIn(0,total)
            Hint("$elapsed days completed · "+(total-elapsed)+" remaining")
            if(e.status!="Active") Link("Remove draft stage"){vm.perform {dao.remove(stage)}}
        }
    }
    if(e.status!="Active") {
        Panel {
            Heading("Add prescribed stage")
            Field("Medicine",name){name=it};Field("Strength",strength){strength=it}
            Field("Prescribed dosage with unit",dose){dose=it}
            Field("Times (HH:mm, HH:mm)",times){times=it}
            Field("First date (YYYY-MM-DD)",start){start=it}
            Field("Last date (YYYY-MM-DD)",end){end=it}
            Field("Instructions",instructions){instructions=it}
            val slots=runCatching {times.split(",").map {LocalTime.parse(it.trim()).withSecond(0).withNano(0).toString()}.distinct()}.getOrNull()
            val stage=Entry(profileId=e.profileId,kind="Stage",title=name.trim(),day=start.dayOrNull() ?: 0,info=JSONObject()
                .put("Course ID",e.id.toString()).put("End date",end).put("Dosage",dose).put("Times",slots?.joinToString(","))
                .put("Instructions",instructions).put("Strength",strength).toString())
            val valid=slots!=null && slots.size in 1..24 && name.isNotBlank() && dose.isNotBlank() && stage.day>=e.day &&
                (end.dayOrNull() ?: -1) in maxOf(s.today,stage.day)..(e["End date"].dayOrNull() ?: Long.MAX_VALUE)
            val conflict=valid && stages.any {overlap(it,stage)}
            if(conflict) Text("Overlapping stages for this medicine.",color=MaterialTheme.colorScheme.error)
            Action("Confirm prescribed stage",valid && !conflict){vm.perform({name="";dose="";times="";end=""}){put(stage)}}
        }
        Action("Review and activate",stages.isNotEmpty()){confirm=true}
        if(confirm) Confirm("Start these reminders?","Check each stage against the prescription. These create independent medicines. Check for existing schedules first.",{confirm=false}) {
            vm.perform {activate(e,stages,s.prefs.basis)}
        }
    }
    s.records.filter {it.kind=="Appointment" && e.id in it.ids("Course ID")}.forEach {Link(it.title+" · "+it.day.iso()){go("view/"+it.id)}}
    Link("Schedule follow-up"){go("form/Appointment/0")}
}

@Composable fun CalendarPage(vm:Model,s:State,go:Open) {
    var mode by rememberSaveable {mutableStateOf("Day")}
    var day by rememberSaveable {mutableLongStateOf(s.today)}
    var kind by rememberSaveable {mutableStateOf("All")}
    var status by rememberSaveable {mutableStateOf("Any")}
    var med by rememberSaveable {mutableStateOf("All medicines")}
    val d=LocalDate.ofEpochDay(day)
    val from=when(mode) {"Week"->day-d.dayOfWeek.ordinal;"Month"->d.withDayOfMonth(1).toEpochDay();else->day}
    val end=from+when(mode){"Week"->6;"Month"->d.lengthOfMonth()-1;"Agenda"->29;else->0}
    val c=LocalContext.current
    val types=listOf("Appointment","Batch","Refill","Reading","Course")
    Page {
        Title("Calendar")
        Link(day.iso(),Icons.Rounded.CalendarMonth) {
            android.app.DatePickerDialog(c,{_,y,m,n->day=LocalDate.of(y,m+1,n).toEpochDay()},d.year,d.monthValue-1,d.dayOfMonth).show()
        }
        Choices(listOf("Day","Week","Month","Agenda"),mode){mode=it}
        var filters by rememberSaveable {mutableStateOf(false)}
        Link("Filters",Icons.Rounded.Tune){filters=!filters}
        if(filters) {
            Choices(listOf("All","Medicine")+types,kind){kind=it}
            Choices(listOf("Any")+Status.entries.map {it.name},status){status=it}
            Choices(listOf("All medicines")+s.data.meds.map {it.name}.distinct(),med){med=it}
        }
        Link("Dose history and corrections"){go("history")}
        Hint("Future medicine dates beyond the saved reminder window are projections.")
        val doses=s.data.doses.filter { it.localDay in from..end }.toMutableList()
        s.data.schedules.forEach {plan->
            val m=s.data.meds.find { it.id==plan.medicineId } ?: return@forEach
            val after=maxOf(wall(from,0),s.now,(s.data.doses.filter {it.scheduleId==plan.id}.maxOfOrNull {it.scheduled} ?: 0)+1)
            doses+=generate(m,plan,after,wall(end,1439),if(plan.scheduleType=="Local") s.prefs.basis else ZoneId.systemDefault()).map {it.copy(localDay=it.scheduled.date().toEpochDay())}.filter {it.localDay in from..end}
        }
        var shown=false
        for(date in from..end) {
            val daily=doses.filter { it.localDay==date && kind in listOf("All","Medicine") &&
                (med=="All medicines" || s.data.meds.any {m->m.id==it.medicineId && m.name==med}) &&
                (status=="Any" || it.status.name==status) }
            val events=s.records.filter {e->e.kind in types && kind in listOf("All",e.kind) && status=="Any" && med=="All medicines" &&
                (e.dates(date,date).any() || e["Follow-up"].dayOrNull()==date || e["End date"].dayOrNull()==date ||
                e.kind=="Batch" && e.day-(e["Alert days"].toIntOrNull() ?: 30)==date)}
            if(daily.isNotEmpty() || events.isNotEmpty()) {
                shown=true
                Panel {
                    Heading(date.iso())
                    daily.sortedBy {it.scheduled}.forEach {Link(clock(it.scheduled)+" · "+it.label+" · "+it.status){go("detail/"+it.medicineId)}}
                    events.forEach {Link(it.kind+" · "+it.title+" · "+it.minute.hm()+" "+it.status){go("view/"+it.id)}}
                }
            }
        }
        if(!shown) Text("No matching events.")
    }
}