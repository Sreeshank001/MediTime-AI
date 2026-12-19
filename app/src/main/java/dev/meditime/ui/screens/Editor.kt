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
import dev.meditime.family.savePrescription
import dev.meditime.ui.Model
import dev.meditime.ui.State
import dev.meditime.ui.components.*
import dev.meditime.ui.theme.*
import java.time.*
import java.time.format.DateTimeFormatter
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.graphics.BitmapFactory
import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import java.io.File
import kotlinx.coroutines.*

private val frequencies = listOf("Once daily","Twice daily","Three daily","Custom","Weekdays","Every N days","Hourly","One time")
private val meals = listOf("Before food","After food","With food","Empty stomach","No preference","Custom instructions")

@Composable fun Editor(vm: Model, s: State, id: Long, source: Entry? = null, back: () -> Unit) {
    val prescription = remember { source }
    val m = remember { s.data.meds.find { it.id==id } }
    val schedules = remember { s.data.schedules.filter { it.medicineId==id } }
    val first = schedules.firstOrNull()
    var page by rememberSaveable { mutableIntStateOf(0) }
    var name by rememberSaveable { mutableStateOf(m?.name.orEmpty()) }
    var strength by rememberSaveable { mutableStateOf(m?.strength.orEmpty()) }
    var type by rememberSaveable { mutableStateOf(m?.type ?: "Tablet") }
    var dose by rememberSaveable { mutableStateOf(m?.dosage?.substringBefore(" ").orEmpty()) }
    var unit by rememberSaveable { mutableStateOf(m?.dosage?.substringAfter(" ").orEmpty()) }
    var notes by rememberSaveable { mutableStateOf(m?.notes.orEmpty()) }
    var photo by rememberSaveable { mutableStateOf(m?.photo.orEmpty()) }
    var freq by rememberSaveable { mutableStateOf(first?.frequency ?: frequencies.first()) }
    var times by rememberSaveable { mutableStateOf(schedules.map {it.time}.ifEmpty { listOf(480) }) }
    var days by rememberSaveable { mutableIntStateOf(first?.weekdays ?: 0) }
    var interval by rememberSaveable { mutableStateOf((first?.interval ?: 1).toString()) }
    val today = s.now.date(s.prefs.basis).toEpochDay()
    var start by rememberSaveable { mutableLongStateOf(m?.start ?: today) }
    var mode by rememberSaveable { mutableStateOf(if(m?.end==null) "Continuous" else "End date") }
    var end by rememberSaveable { mutableLongStateOf(m?.end ?: start) }
    var length by rememberSaveable { mutableStateOf("") }
    var meal by rememberSaveable { mutableStateOf(if(m==null) meals[4] else if(m.instructions in meals) m.instructions else meals.last()) }
    var custom by rememberSaveable { mutableStateOf(if(meal==meals.last()) m?.instructions.orEmpty() else "") }
    var track by rememberSaveable { mutableStateOf(m?.tracking ?: false) }
    var stock by rememberSaveable { mutableStateOf(m?.stock?.amount() ?: "0") }
    var cost by rememberSaveable { mutableStateOf(m?.consumption?.amount() ?: "") }
    var threshold by rememberSaveable { mutableStateOf(m?.threshold?.amount() ?: "0") }
    var busy by remember { mutableStateOf(false) }
    val originalStock by rememberSaveable { mutableStateOf(m?.stock) }
    val revision by rememberSaveable { mutableStateOf(m?.updated) }
    LaunchedEffect(vm) { vm.messages.collect { busy=false } }
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if(uri!=null) scope.launch {
            busy=true
            runCatching {
                withContext(Dispatchers.IO) {
                    val opts = BitmapFactory.Options().apply { inJustDecodeBounds=true }
                    c.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it,null,opts) }
                    opts.inJustDecodeBounds=false
                    while(maxOf(opts.outWidth,opts.outHeight)/opts.inSampleSize.coerceAtLeast(1)>1024)
                        opts.inSampleSize=opts.inSampleSize.coerceAtLeast(1)*2
                    val bitmap = c.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it,null,opts) }!!
                    File.createTempFile("photo",".jpg",c.filesDir).also { file ->
                        file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG,88,it)) }
                    }.absolutePath
                }
            }.onSuccess { photo=it }.onFailure { Toast.makeText(c,"Could not import photo",Toast.LENGTH_LONG).show() }
            busy=false
        }
    }
    fun date(day: Long, set: (Long)->Unit) {
        val d=LocalDate.ofEpochDay(day)
        DatePickerDialog(c,{_,y,month,n -> set(LocalDate.of(y,month+1,n).toEpochDay()) },d.year,d.monthValue-1,d.dayOfMonth).show()
    }
    val until = when {
        freq=="One time" -> start
        mode=="End date" -> end
        mode=="Treatment days" -> start+(length.toIntOrNull() ?: 0)-1
        else -> null
    }
    val instructions = if(meal==meals.last()) custom.trim() else meal
    val weekly=freq=="Weekdays"
    val preview=if(weekly) weeklyPreview(days,times,start,until,s.now,s.prefs.basis) else emptyList()
    val error = when {
        page==0 && dose.contains(',') -> "Use a decimal point and no thousands separators."
        page==0 && (name.isBlank() || unit.isBlank() || (units(dose) ?: 0)<=0) -> "Enter a name, positive quantity and unit."
        page==1 && weekly && days==0 -> "Select at least one day of the week."
        page==1 && freq in listOf("Hourly","Every N days") && interval.toIntOrNull() !in 1..365 -> "Choose an interval from 1 to 365."
        page==1 && times.distinct().size!=times.size -> "Each time must be unique."
        page==1 && until!=null && (until<start || until<today || until-start>36500) -> "Check treatment dates and duration."
        page==1 && weekly && preview.isEmpty() -> "No reminders fit these dates. Change the days, times or end date."
        page==1 && freq=="One time" && wall(start,times.first(),s.prefs.basis)<=System.currentTimeMillis() -> "Choose a future reminder."
        page==2 && instructions.isBlank() -> "Enter instructions."
        page==3 && track && (units(stock)==null || units(threshold)==null || (units(cost) ?: 0)<=0) -> "Use nonnegative quantities, up to three decimals and positive consumption."
        else -> null
    }
    key(page) { Page {
        Hint(tr(if(id==0L) "Add medicine" else "Edit medicine")+"   ·   "+(page+1)+" / 5")
        LinearProgressIndicator({(page+1)/5f},Modifier.fillMaxWidth())
        Title(listOf("Medicine information","Schedule","Instructions","Inventory","Review medicine")[page])
        when(page) {
            0 -> {
                Photo(photo)
                Link("Choose photograph",Icons.Rounded.Photo){pick.launch("image/*")}
                if(photo.isNotEmpty()) TextButton({photo=""}) {Text(tr("Remove photograph"))}
                Field("Medicine name",name){name=it}
                Field("Strength",strength){strength=it}
                Choices(listOf("Tablet","Capsule","Syrup","Injection","Drops","Inhaler","Cream","Powder","Other"),type){type=it}
                DoseFields(dose,unit,{dose=it},{unit=it})
                Field("Additional notes",notes){notes=it}
            }
            1 -> {
                Heading("How often?")
                if(s.prefs.get("Fixed zone").isNotBlank()) Hint("Fixed local times · "+s.prefs.basis.id+". Preview shown in device time.")
                val specific=androidx.compose.ui.res.stringResource(dev.meditime.R.string.specific_days)
                val labels=frequencies.map { if(it=="Weekdays") specific else it }
                Choices(labels,if(weekly) specific else freq){ label ->
                    val choice=if(label==specific) "Weekdays" else label
                    if(freq!=choice) {
                        freq=choice
                        times=when(choice) {
                            "Twice daily" -> listOf(480,1200)
                            "Three daily" -> listOf(480,840,1200)
                            "Weekdays","Custom","Every N days" -> times
                            else -> listOf(times.first())
                        }
                    }
                }
                if(weekly) DayPicker(days){days=it}
                if(freq=="Hourly" || freq=="Every N days") Field(if(freq=="Hourly") "Every N hours" else "Every N days",interval){interval=it}
                Heading(if(weekly) "Times on selected days" else "Reminder time")
                Panel {
                    times.forEachIndexed { i,t ->
                        if(i>0) HorizontalDivider()
                        Link(formatTime(LocalTime.of(t/60,t%60)),Icons.Rounded.AccessTime) {
                            TimePickerDialog(c,{_,h,n -> times=times.toMutableList().apply {set(i,h*60+n)} },t/60,t%60,s.prefs.flag("24h")).show()
                        }
                    }
                    if(freq in listOf("Custom","Weekdays","Every N days")) {
                        if(times.size<24) Link("Add time",Icons.Rounded.Add){ times=times+((times.last()+60)%1440) }
                        if(times.size>1) Link("Remove last time"){times=times.dropLast(1)}
                    }
                }
                Heading("Treatment dates")
                Link("Start · "+LocalDate.ofEpochDay(start)){date(start){start=it}}
                if(freq!="One time") {
                    Choices(listOf("Continuous","End date","Treatment days"),mode){mode=it}
                    if(mode=="End date") Link("End · "+LocalDate.ofEpochDay(end)){date(end){end=it}}
                    if(mode=="Treatment days") Field("Days including start",length){length=it}
                }
                if(weekly && error==null) WeeklyPreview(preview,m?.active!=false)
            }
            2 -> {
                Choices(meals,meal){meal=it}
                if(meal==meals.last()) Field("Instructions",custom){custom=it}
            }
            3 -> {
                Link(if(track) "Tracking enabled · Disable" else "Enable stock tracking"){track=!track}
                if(track) {
                    Field("Current stock",stock){stock=it}
                    Field("Consumed per dose",cost){cost=it}
                    Field("Low-stock threshold",threshold){threshold=it}
                }
            }
            4 -> Panel {
                Photo(photo)
                Heading("$name  $strength")
                Text(tr(type)+" · "+doseLine(dose,unit))
                Text(tr(instructions)+"\n"+notes)
                Text(if(weekly) daySummary(days) else tr(freq)+when(freq) {
                    "Hourly","Every N days" -> " · interval $interval"
                    else -> ""
                })
                times.sorted().forEach { Text(formatTime(LocalTime.of(it/60,it%60))) }
                Text(LocalDate.ofEpochDay(start).toString()+" — "+(until?.let { LocalDate.ofEpochDay(it) } ?: tr("Continuous")))
                Text(if(track) "Stock $stock · $cost per dose · alert at $threshold" else tr("Stock tracking off"))
                if(m!=null) Hint("Saving replaces future reminders. Existing ringing and snoozed reminders stay open.")
                if(m?.active==false) Hint("This medicine stays inactive until resumed.")
                if(weekly) WeeklyPreview(preview,m?.active!=false)
            }
        }
        error?.let { Text(tr(it),color=MaterialTheme.colorScheme.error) }
        Action(if(page==4) "Save medicine" else "Next",!busy && error==null) {
            if(page<4) page++ else {
                val med = Medicine(id,name.trim(),strength.trim(),dose+" "+unit.trim(),type,instructions,notes,photo,
                    units(stock) ?: 0,units(threshold) ?: 0,units(cost) ?: 0,track,start,until,
                    profileId=s.owner.id,token=m?.token.orEmpty(),active=m?.active ?: true, archived=m?.archived ?: false,
                    created=m?.created ?: System.currentTimeMillis(), updated=revision ?: System.currentTimeMillis())
                val plans = times.map {
                    MedicineSchedule(medicineId=id,time=it,frequency=freq,weekdays=days,interval=if(freq in listOf("Hourly","Every N days")) (interval.toIntOrNull() ?: 1) else 1,
                        anchor=if(freq=="Hourly" && first?.frequency==freq && first.time==it && m?.start==start) first.anchor else wall(start,it,if(freq=="Hourly") ZoneId.systemDefault() else s.prefs.basis))
                }
                val next = plans.flatMap { generate(med.copy(active=true),it,s.now,s.now,if(freq=="Hourly") ZoneId.systemDefault() else s.prefs.basis) }.minOfOrNull { it.scheduled }
                if(next==null || next<=System.currentTimeMillis()) Toast.makeText(c,"Choose a future time",Toast.LENGTH_LONG).show()
                else {
                    busy=true
                    vm.performChecked({ scheduled ->
                        Toast.makeText(c,if(!scheduled) translate(c,s.prefs.get("Interface"),"Saved. Check alarm settings.") else if(med.active) "Next reminder · "+Instant.ofEpochMilli(next).atZone(ZoneId.systemDefault()).toLocalDateTime() else "Saved · inactive",Toast.LENGTH_LONG).show()
                        back()
                    }) {
                        if (prescription == null) save(med,plans,originalStock)
                        else savePrescription(med,plans,prescription)
                    }
                }
            }
        }
        TextButton({if(page==0) back() else page--}){Text(tr(if(page==0) "Cancel" else "Back"))}
    } }
}

internal val doseUnits = listOf("tablet","capsule","mL","drop","unit","puff","mg","g","patch","spray","sachet")

@Composable internal fun doseLine(quantity:String,unit:String):String {
    val plural = mapOf("tablet" to "tablets","capsule" to "capsules","drop" to "drops","unit" to "units","puff" to "puffs","patch" to "patches","spray" to "sprays","sachet" to "sachets")
    val label = if ((units(quantity) ?: 0L)>1000L) plural[unit] ?: unit else unit
    val shown = if(unit in doseUnits) tr(label) else unit.trim()
    return tr("Take {dose}").replace("{dose}",quantity+" "+shown)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun DoseFields(quantity:String,unit:String,onQuantity:(String)->Unit,onUnit:(String)->Unit) {
    var expanded by remember {mutableStateOf(false)}
    var custom by rememberSaveable {mutableStateOf(unit.isNotBlank() && unit !in doseUnits)}
    Panel {
        Heading("Dose per reminder")
        val scale = androidx.compose.ui.platform.LocalDensity.current.fontScale
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val available = maxWidth
            val stacked = available < 232.dp * scale
            FlowRow(horizontalArrangement=Arrangement.spacedBy(10.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(quantity,{if(it.length<=13) onQuantity(it)},
                    Modifier.width(if(stacked) available else (available-10.dp)*0.44f),
                    label={Text(tr("Quantity"))},singleLine=true,
                    keyboardOptions=androidx.compose.foundation.text.KeyboardOptions(keyboardType=androidx.compose.ui.text.input.KeyboardType.Decimal),
                    shape=androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
                Box(Modifier.width(if(stacked) available else (available-10.dp)*0.56f).padding(top=8.dp)) {
                    OutlinedButton({expanded=true},Modifier.fillMaxWidth().heightIn(min=56.dp),
                        shape=androidx.compose.foundation.shape.RoundedCornerShape(14.dp),contentPadding=PaddingValues(horizontal=10.dp)) {
                        Text(tr(if(custom) "Custom" else unit.ifBlank {"Unit"}),Modifier.weight(1f))
                        Icon(Icons.Rounded.ArrowDropDown,tr("Choose unit"))
                    }
                    DropdownMenu(expanded,{expanded=false}) {
                        (doseUnits+"Custom").forEach { option ->
                            DropdownMenuItem(text={Text(tr(option))},onClick={
                                expanded=false
                                if(option=="Custom") {
                                    if(!custom) onUnit("")
                                    custom=true
                                } else {custom=false;onUnit(option)}
                            })
                        }
                    }
                }
            }
        }
        if(custom) Field("Custom unit",unit){onUnit(it)}
        if((units(quantity) ?: 0L)>0 && unit.isNotBlank()) {
            Text(doseLine(quantity,unit),color=MaterialTheme.colorScheme.primary,fontWeight=FontWeight.Bold)
        } else Hint("Enter the amount for one reminder. Strength is listed separately.")
    }
}
