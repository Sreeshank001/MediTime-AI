package dev.meditime.rhythm

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import dev.meditime.ui.State
import dev.meditime.ui.components.*
import dev.meditime.ui.theme.*
import kotlinx.coroutines.*
import java.time.*
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

@Composable fun RhythmTile(demo:Boolean,open:()->Unit) {
    Surface(onClick=open,shape=RoundedCornerShape(22.dp),color=DeepTeal,contentColor=Color.White) {
        Row(Modifier.fillMaxWidth().padding(18.dp),verticalAlignment=Alignment.CenterVertically) {
            Icon(Icons.Rounded.Insights,null,Modifier.size(32.dp),tint=SeaGlass)
            Column(Modifier.weight(1f).padding(horizontal=14.dp)) {
                Text("MediTime AI",fontWeight=FontWeight.Bold,fontSize=19.sp)
                Text(if(demo) "Try the offline AI demo" else "Explore reminder patterns",color=SeaGlass)
            }
            Icon(Icons.Rounded.ChevronRight,null)
        }
    }
}

@Composable fun RhythmScreen(s:State?,close:()->Unit,settings:(()->Unit)?=null) {
    var mode by rememberSaveable {mutableIntStateOf(if(s==null) 2 else -1)}
    var details by rememberSaveable {mutableStateOf(false)}
    val zone=ZoneId.systemDefault()
    val now=s?.now ?: System.currentTimeMillis()
    val today=Instant.ofEpochMilli(now).atZone(zone).toLocalDate().toEpochDay()
    val demo=mode>=0
    val rows=s?.data?.doses.orEmpty()
    val points=remember(rows,mode,today,zone) { if(demo) Rhythm.sample(today,mode) else Rhythm.history(rows,now,zone) }
    val slots=remember(rows,mode,now/60000,zone) {
        if(demo) (1..7).flatMap { day-> (0..2).map {today+day to it} } else Rhythm.upcoming(rows,now,zone)
    }
    // Keying the entire result prevents stale insights when switching data sources.
    key(points,slots,mode) {
        var model by remember { mutableStateOf<Pattern?>(null) }
        var ready by remember {mutableStateOf(false)}
        LaunchedEffect(Unit) {
            model=withContext(Dispatchers.Default){Rhythm.analyze(points,slots)}
            ready=true
        }
        val result=model
        val lead=result?.lead
        Page {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Icon(Icons.Rounded.Insights,null,tint=MaterialTheme.colorScheme.primary)
                Text("  MediTime AI  /  Insights".uppercase(),Modifier.weight(1f),fontSize=13.sp,fontWeight=FontWeight.Bold,letterSpacing=1.sp)
                TextButton(close){ Text(if(s==null) "Exit demo" else "Back") }
            }
            Title("Which reminders need a closer look?")
            if(s!=null) Choices(listOf("My history","Sample data"),if(demo)"Sample data" else "My history"){
                mode=if(it=="My history") -1 else 2
            }
            if(demo) {
                Hint("Fictional records  ·  No alarms or changes")
                Choices(listOf("Sample A","Sample B"),if(mode==2)"Sample A" else "Sample B"){mode=if(it=="Sample A") 2 else 0}
            } else Hint(s!!.owner.name+"  ·  Last 56 complete days")
            if(!ready) LinearProgressIndicator(Modifier.fillMaxWidth())
            else if(result==null) {
                Panel {
                    Heading("Waiting for more history")
                    Text("Rhythm needs 14 resolved reminders across 7 days. This profile has "+points.size+" across "+points.distinctBy {it.day}.size+" days.")
                    Hint("Only Taken and Missed records count. Try Sample data above to see how it works.")
                }
            } else {
                Surface(shape=RoundedCornerShape(26.dp),color=DeepTeal,contentColor=Color.White) {
                    Column(Modifier.fillMaxWidth().padding(22.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                        Text("ON-DEVICE FORECAST",fontSize=12.sp,letterSpacing=1.6.sp,fontWeight=FontWeight.Bold,color=SeaGlass)
                        if(lead!=null) {
                            Text(Rhythm.names[lead.band]+" reminders",fontWeight=FontWeight.Bold,fontSize=27.sp,lineHeight=32.sp)
                            Text("Most likely to go unconfirmed in the next seven days.")
                            HorizontalDivider(color=SeaGlass.copy(alpha=.35f))
                            Text(LocalDate.ofEpochDay(lead.day).format(DateTimeFormatter.ofPattern("EEE, d MMM"))+"   /   "+Rhythm.times[lead.band]+" h",color=SeaGlass,fontWeight=FontWeight.Bold)
                            Text("Model estimate   "+(100*lead.score).roundToInt()+"%   ·   Overall history   "+(100*result.typical).roundToInt()+"%",fontSize=14.sp)
                        } else Text(when {
                            slots.isEmpty()->"No upcoming reminders to compare."
                            result.forecasts.isEmpty()->"No supported comparison yet."
                            else->"No clear pattern stands out."
                        },fontSize=21.sp,lineHeight=27.sp)
                    }
                }
                if(lead!=null) Panel {
                    Heading("Why this window?")
                    val band=points.filter { it.band==lead.band }
                    val weekend=LocalDate.ofEpochDay(lead.day).dayOfWeek.value>=6
                    val similar=band.filter { (LocalDate.ofEpochDay(it.day).dayOfWeek.value>=6)==weekend }
                    val type=if(weekend) "weekend" else "weekday"
                    Text("Unconfirmed in this time window: "+band.count{it.gap}+" of "+band.size+" reminders. Across all times: "+points.count{it.gap}+" of "+points.size+".")
                    Hint(if(similar.isEmpty()) "No matching $type examples. The model also uses other days."
                        else "On matching $type days, "+similar.count{it.gap}+" of "+similar.size+" went unconfirmed.")
                    Hint("The model weighs time and day together. A missing log cannot confirm a missed dose.")
                }
                Panel {
                    Heading("Unconfirmed reminders")
                    Hint("Observed counts  ·  "+result.n+" records")
                    for(i in Rhythm.names.indices) {
                        val list=points.filter {it.band==i}
                        if(list.isEmpty()) continue
                        val missed=list.count {it.gap}
                        Row(verticalAlignment=Alignment.CenterVertically) {
                            Text(Rhythm.names[i],Modifier.weight(1f),fontWeight=if(i==lead?.band) FontWeight.Bold else FontWeight.Normal)
                            Text("$missed of "+list.size)
                        }
                        LinearProgressIndicator({missed.toFloat()/list.size},Modifier.fillMaxWidth().height(8.dp),
                            color=if(i==lead?.band) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                            trackColor=MaterialTheme.colorScheme.surfaceVariant)
                    }
                }
                Hint("An unconfirmed reminder tells us nothing certain about whether someone took a medicine.")
                if(lead!=null) {
                    Heading("One thing to check")
                    Text("Can you hear your "+Rhythm.names[lead.band].lowercase()+" alerts? Review notification access and try a test alarm. Keep your prescribed schedule unchanged.")
                    if(!demo && settings!=null) Action("Open alarm diagnostics"){settings()}
                }
            }
            Link(if(details)"Hide model details" else "How Rhythm learns",Icons.Rounded.Info){details=!details}
            if(details) Panel {
                Heading("A model for one profile")
                Text("Logistic regression learns from time of day, weekends and their combination. It estimates the chance a reminder will be marked Missed instead of Taken.")
                Text("Skipped, pending and snoozed entries are excluded. Times use this device’s current zone. Simultaneous reminders count individually.")
                Text("A highlighted period needs five examples, two gaps and an estimate at least ten percentage points above the overall rate.")
                Text("These estimates are experimental. They can reflect habits, device issues or missing records. No clinical validation or automatic schedule changes.")
                Hint("Fits in memory on this device. No names, photos, network or cloud model.")
            }
            if(demo) Action(if(s==null)"Return to setup" else "Use my history") {if(s==null) close() else mode=-1}
        }
    }
}
