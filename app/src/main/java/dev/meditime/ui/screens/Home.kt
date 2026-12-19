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
import dev.meditime.alarms.access
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.semantics.*

val Medicine.low get() = tracking && stock <= threshold
fun Long.hour() = Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault()).hour
fun period(hour: Int) = when(hour) {
    in 5..11 -> "Morning"
    in 12..16 -> "Afternoon"
    in 17..20 -> "Evening"
    else -> "Night"
}

@Composable fun Week(date: LocalDate,marked:Set<Long> = emptySet(), select: (LocalDate)->Unit) {
    val scroll=rememberScrollState()
    val density=androidx.compose.ui.platform.LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxWidth()) {
    val minWidth=48.dp*density.fontScale.coerceAtLeast(1f)
    val visible=(maxWidth/minWidth).toInt().coerceIn(1,7)
    val dayWidth=maxWidth/visible
    LaunchedEffect(date,dayWidth) {
        val first=(date.dayOfWeek.ordinal-visible/2).coerceIn(0,7-visible)
        scroll.scrollTo(with(density){dayWidth.roundToPx()*first})
    }
    Row(Modifier.fillMaxWidth().horizontalScroll(scroll)) {
        val start = date.minusDays(date.dayOfWeek.value-1L)
        repeat(7) {
            val day = start.plusDays(it.toLong())
            val hasDose=day.toEpochDay() in marked
            Surface(onClick={select(day)},shape=RoundedCornerShape(18.dp),
                modifier=Modifier.width(dayWidth).semantics {
                    selected=date==day
                    contentDescription=day.format(DateTimeFormatter.ofPattern("EEEE, d MMMM"))+if(hasDose) ", scheduled doses" else ""
                },
                color=if(date==day) MaterialTheme.colorScheme.primary else Color.Transparent) {
                Column(Modifier.fillMaxWidth().padding(vertical=8.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                    Hint(day.format(DateTimeFormatter.ofPattern("EE")).take(2))
                    Heading(day.dayOfMonth.toString())
                    Spacer(Modifier.height(4.dp))
                    Surface(Modifier.size(6.dp),shape=RoundedCornerShape(3.dp),color=if(hasDose) LocalContentColor.current else Color.Transparent){}
                }
            }
        }
    }
    }
}
@Composable fun Home(vm: Model,s: State,go: (String)->Unit) {
    val today = s.now.date()
    var day by rememberSaveable(today) { mutableLongStateOf(today.toEpochDay()) }
    val date = LocalDate.ofEpochDay(day)
    val rows = s.data.doses.filter { it.localDay == day }
    val taken = rows.count { it.status==Status.Taken }
    val upcoming = s.data.doses.filter { it.open }.minByOrNull { it.due }
    val health = access(LocalContext.current)
    Page {
        Row(verticalAlignment=Alignment.CenterVertically) {
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                Title(if(date==today) when(s.now.hour()) { in 0..11 -> "Good morning"; in 12..16 -> "Good afternoon"; else -> "Good evening" } else "Your schedule")
                Hint(date.format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy")))
            }
            AddMedicine(go)
        }
        dev.meditime.scan.OverviewLink(s,go)
        if(dev.meditime.BuildConfig.JUDGE) {
            val reviewed=s.data.meds.any {it.name=="Veluna" && it.strength.filterNot { c -> c.isWhitespace() }.equals("20mg",true)}
            if(s.owner.id==1L) dev.meditime.scan.Guide("OFFLINE   /   FICTIONAL DEMO",
                if(reviewed)"Check the carton" else "Compare the new prescription",
                if(reviewed)"Open Scan, choose Packaging and select Package." else "Open Updated, then select the Veluna row."){go("rxscan")}
            Link("Fictional demo · Reset and privacy"){go("privacyAI")}
        } else dev.meditime.rhythm.RhythmTile(false){go("rhythm")}
        Week(date,remember(s.data.doses){s.data.doses.map {it.localDay}.toSet()}){day=it.toEpochDay()}
        if(rows.isNotEmpty() || upcoming!=null) Panel(DeepTeal) {
            CompositionLocalProvider(LocalContentColor provides Color.White) {
                if(rows.isNotEmpty()) Row(verticalAlignment=Alignment.CenterVertically) {
                    val progress by animateFloatAsState(taken.toFloat()/rows.size.coerceAtLeast(1),label="Doses")
                    Box(contentAlignment=Alignment.Center) {
                        CircularProgressIndicator({progress},Modifier.size(88.dp),color=SeaGlass,trackColor=Color.White.copy(.22f),strokeWidth=8.dp)
                        Heading("$taken / "+rows.size)
                    }
                    Spacer(Modifier.width(18.dp))
                    Column {
                        Heading("Doses taken")
                        Text(rows.count { it.open }.toString()+" "+tr("remaining"))
                        Text(rows.count { it.status==Status.Missed }.toString()+" "+tr("missed"))
                    }
                }
                upcoming?.let {
                    if(rows.isNotEmpty()) HorizontalDivider(color=Color.White.copy(.26f))
                    val minutes = (it.due-s.now+MINUTE-1)/MINUTE
                    val nextDate=it.due.date()
                    val whenDue=when {
                        minutes<=0 -> "Reminder due"
                        nextDate==today -> if(minutes<60) "Next in "+minutes+" min" else "Next in "+minutes/60+"h "+minutes%60+"m"
                        nextDate==today.plusDays(1) -> "Next tomorrow"
                        else -> "Next on "+nextDate.format(DateTimeFormatter.ofPattern("EEE, d MMM"))
                    }
                    Text(tr(whenDue),color=SeaGlass,style=MaterialTheme.typography.labelLarge)
                    Title(clock(it.due))
                    Text(it.label)
                    s.data.schedules.find { plan -> plan.id==it.scheduleId && plan.frequency=="Weekdays" }?.let { plan ->
                        Hint(daySummary(plan.weekdays))
                    }
                }
            }
        }
        if(s.prefs.flag("Schedule warning")) Link("Check alarm scheduling",Icons.Rounded.Warning){go("Diagnostics")}
        if(!health.notifications || !health.exact || !health.full) {
            Link(health.summary,Icons.Rounded.Notifications){go("Diagnostics")}
        }
        Link("Week ahead · Stock and alerts"){go("weekAhead")}
        dev.meditime.family.Dashboard(s,go)

        if(rows.isEmpty()) Panel(if(upcoming==null) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface) {
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.EventAvailable,null,Modifier.size(24.dp),tint=MaterialTheme.colorScheme.primary)
                Heading(if(date==today) "No doses today" else "No doses on this day")
            }
            Hint(if(s.data.meds.none { !it.deleted }) "Tap + to add a medicine and choose reminder days." else "Dots under dates show scheduled doses.")
        }
        rows.groupBy { period(it.scheduled.hour()) }.forEach { (name,group) ->
            Heading(name)
            group.forEach { d -> key(d.id) {
                s.data.meds.find { it.id==d.medicineId }?.let { m ->
                    Panel {
                        Row(Modifier.clickable {go("detail/"+m.id)},verticalAlignment=Alignment.CenterVertically) {
                            Photo(m.photo)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                                Heading(d.label)
                                if(m.instructions!="No preference") Hint(m.instructions)
                                StatusLine(d)
                            }
                        }
                        if(d.open && day<=today.toEpochDay()) DoseActions(vm,d,false)
                    }
                }
            } }
        }
    }
}
@Composable fun StatusLine(d: DoseOccurrence) {
    val tint = when(d.status) {
        Status.Taken -> Color(0xFF16A34A)
        Status.Skipped -> Color.Gray
        Status.Missed -> Color(0xFFDC2626)
        Status.Snoozed -> Color(0xFFD97706)
        else -> Color(0xFF2874DB)
    }
    Row(verticalAlignment=Alignment.CenterVertically) {
        Surface(Modifier.size(10.dp),shape=RoundedCornerShape(5.dp),color=tint){}
        Spacer(Modifier.width(8.dp))
        Text(clock(d.scheduled)+" · "+d.status+(d.next?.let { " → "+clock(it) } ?: ""))
    }
}
