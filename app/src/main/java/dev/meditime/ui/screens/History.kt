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
import dev.meditime.ui.State
import dev.meditime.ui.components.*
import dev.meditime.ui.theme.*
import java.time.*
import java.time.format.DateTimeFormatter
import android.app.DatePickerDialog
import androidx.compose.foundation.shape.RoundedCornerShape

@Composable fun History(vm: Model,s: State,id: Long) {
    val c=LocalContext.current
    var day by rememberSaveable { mutableLongStateOf(s.now.date().toEpochDay()) }
    var tab by rememberSaveable { mutableStateOf("Day") }
    val date=LocalDate.ofEpochDay(day)
    val start=when(tab) { "Week" -> day-date.dayOfWeek.ordinal; "Month" -> day-date.dayOfMonth+1; else -> day }
    val count=when(tab) { "Week" -> 7; "Month" -> date.lengthOfMonth(); else -> 1 }
    val all=s.data.doses.filter {id==0L || it.medicineId==id}
    val rows=all.filter { it.localDay in start until start+count }
    val eligible=rows.filter { it.scheduled<=s.now }
    val byDay=all.groupBy { it.localDay }
    var streak=0
    var cursor=s.now.date().toEpochDay()
    if(byDay[cursor].orEmpty().let {it.isEmpty() || it.any { d->d.status!=Status.Taken || d.scheduled>s.now }}) cursor--
    while(byDay[cursor]?.all {it.status==Status.Taken}==true) { streak++; cursor-- }
    Page {
        Title(if(id==0L) "History" else s.data.meds.find { it.id==id }?.name ?: "History")
        Link(date.format(DateTimeFormatter.ofPattern("EEEE, d MMM yyyy")),Icons.Rounded.CalendarMonth) {
            DatePickerDialog(c,{_,y,m,d -> day=LocalDate.of(y,m+1,d).toEpochDay()},date.year,date.monthValue-1,date.dayOfMonth).show()
        }
        Week(date){day=it.toEpochDay()}
        Choices(listOf("Day","Week","Month"),tab){tab=it}
        Panel {
            Title(rows.adherence(s.now).toString()+"% adherence")
            Text(eligible.size.toString()+" scheduled · "+eligible.count {it.status==Status.Taken}+" taken")
            Text(eligible.count {it.status==Status.Missed}.toString()+" missed · "+eligible.count {it.status==Status.Skipped}+" skipped")
            Hint("Only elapsed scheduled doses count. Skipped doses count as not taken.")
            Heading("$streak consecutive completed days")
            if(count>1) Row(Modifier.horizontalScroll(rememberScrollState()),verticalAlignment=Alignment.Bottom) {
                repeat(count) { i ->
                    val list=byDay[start+i].orEmpty()
                    val pct=list.adherence(s.now)
                    Column(Modifier.width(54.dp).clickable {day=start+i;tab="Day"},horizontalAlignment=Alignment.CenterHorizontally) {
                        Hint(if(list.none {it.scheduled<=s.now}) "—" else "$pct%")
                        Surface(Modifier.width(18.dp).height((4+pct).dp),shape=RoundedCornerShape(8.dp),color=MaterialTheme.colorScheme.primary){}
                        Text(LocalDate.ofEpochDay(start+i).dayOfMonth.toString())
                    }
                }
            }
        }
        if(rows.isEmpty()) Text("No scheduled doses for this period.")
        if(count==1) rows.forEach { d -> key(d.id) {
            var edit by remember { mutableStateOf(false) }
            var target by remember { mutableStateOf("") }
            Panel {
                Heading(d.label)
                StatusLine(d)
                d.actual?.let {Hint("Recorded · "+it.date()+" "+clock(it))}
                if(d.notes.isNotBlank()) Text(d.notes)
                if(d.scheduled<=s.now) {
                    Link("Correct record",Icons.Rounded.Edit){edit=!edit}
                    if(edit) Choices(listOf("Taken","Skipped","Missed")-d.status.name,target){target=it}
                }
            }
            if(target!="") {
                val newStatus=Status.valueOf(target)
                Confirm("Change to $target?","This adjusts inventory. A new intake is recorded at the current time.",{target=""}) {
                    vm.perform {act(d,newStatus,note="Corrected",correction=true)}
                    edit=false
                }
            }
        } }
    }
}
