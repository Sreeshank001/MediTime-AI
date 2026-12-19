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

import androidx.compose.foundation.shape.RoundedCornerShape
import java.math.BigDecimal
import java.math.RoundingMode

val measurements=linkedMapOf("Blood pressure" to "mmHg","Blood glucose" to "mg/dL|mmol/L",
    "Heart rate" to "bpm","Weight" to "kg|lb","Temperature" to "°C|°F","Oxygen saturation" to "%",
    "Height" to "cm|in","BMI (adult)" to "kg/m²","Water" to "mL|L","Sleep" to "hours|minutes","Custom" to "")
fun convert(value:Double,from:String,to:String):Double {
    if(from==to)return value
    val result=when(from to to){
        "kg" to "lb"->value/0.45359237; "lb" to "kg"->value*0.45359237
        "in" to "cm"->value*2.54;"cm" to "in"->value/2.54
        "°C" to "°F"->value*1.8+32;"°F" to "°C"->(value-32)/1.8
        "L" to "mL"->value*1000;"mL" to "L"->value/1000
        "minutes" to "hours"->value/60;"hours" to "minutes"->value*60
        "mg/dL" to "mmol/L"->value/18.0182;"mmol/L" to "mg/dL"->value*18.0182
        else->error("Different measurements")
    }
    return result
}
fun Double.display()=BigDecimal.valueOf(this).setScale(2,RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
fun Entry.reading()=this["Value"]+this["Diastolic"].takeIf {it.isNotBlank() && title=="Blood pressure" }?.let {"/$it"}.orEmpty()+" "+this["Unit"]
@Composable fun RangePicker(today:Long,change:(Long,Long)->Unit) {
    var range by rememberSaveable {mutableStateOf("30 days")}
    var start by rememberSaveable {mutableStateOf((today-29).iso())}
    var end by rememberSaveable {mutableStateOf(today.iso())}
    Choices(listOf("Today","7 days","30 days","90 days","Custom"),range){
        range=it
        if(it!="Custom") {start=(today-(it.substringBefore(" ").toLongOrNull() ?: 1)+1).iso();end=today.iso()}
    }
    if(range=="Custom") {
        Field("From (YYYY-MM-DD)",start){start=it}
        Field("Through (YYYY-MM-DD)",end){end=it}
    }
    val a=start.dayOrNull(); val b=end.dayOrNull()
    if(a==null || b==null || b<a || b-a>36524) Text("Enter an ordered range up to 100 years.")
    LaunchedEffect(start,end){ if(a!=null && b!=null && b-a in 0..36524) change(a,b) else change(1,0) }
}
@Composable fun Trends(s:State,list:List<Entry>,go:Open) {
    var type by rememberSaveable {mutableStateOf(list.firstOrNull()?.title.orEmpty())}
    val items=list.filter {it.title==type}
    Choices(list.map {it.title}.distinct(),type){type=it}
    var first by rememberSaveable {mutableLongStateOf(s.today-29)}
    var last by rememberSaveable {mutableLongStateOf(s.today)}
    RangePicker(s.today){a,b->first=a;last=b}
    val units=measurements[type]?.takeIf {it.isNotBlank()}?.split("|") ?: items.map {it["Unit"]}.distinct()
    var unit by rememberSaveable(type) {mutableStateOf(units.firstOrNull().orEmpty())}
    if(units.size>1) Choices(units,unit){unit=it}
    val matches=items.filter {it["Unit"]==unit || measurements[type]?.isNotEmpty()==true}
    fun values(a:Long,b:Long)=matches.filter {it.day in a..b}.mapNotNull {e->
        e["Value"].toDoubleOrNull()?.let { e to convert(it,e["Unit"],unit) }
    }.reversed()
    val data=values(first,last)
    if(data.isEmpty()) Hint("No readings for these dates.") else Panel {
        val v=data.map {it.second}
        val min=v.min();val max=v.max()
        Heading("Average "+v.average().display()+" "+unit)
        Hint("Min "+min.display()+" · Max "+max.display())
        val previous=values(first-(last-first+1),first-1)
        if(previous.isNotEmpty()) Hint("Previous period · "+previous.map {it.second}.average().display()+" $unit")
        var selected by remember(type,unit,first,last,data.size){mutableIntStateOf(data.lastIndex)}
        Row(Modifier.horizontalScroll(rememberScrollState()),verticalAlignment=Alignment.Bottom) {
            data.takeLast(60).forEachIndexed { i,item ->
                val index=i+(data.size-60).coerceAtLeast(0)
                Column(Modifier.width(52.dp).heightIn(min=48.dp).clickable {selected=index},horizontalAlignment=Alignment.CenterHorizontally) {
                    Hint(item.second.display())
                    Surface(Modifier.width(20.dp).height((8+80*(item.second-min)/(max-min).coerceAtLeast(0.01)).toInt().dp),
                        shape=RoundedCornerShape(6.dp),color=if(index==selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary){}
                    Hint(item.first.day.iso().takeLast(5))
                }
            }
        }
        val row=data[selected]
        Link(row.first.day.iso()+" · "+row.first.minute.hm()+" · "+row.first.reading()){go("view/"+row.first.id)}
        if(type=="Blood pressure") {
            val bottom=data.mapNotNull {it.first["Diastolic"].toDoubleOrNull()}
            if(bottom.isNotEmpty()) Hint("Diastolic average "+bottom.average().display()+" mmHg")
        }
        Hint("Tap a bar to inspect a reading. The chart shows up to 60 recent readings.")
    }
}
