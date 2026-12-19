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

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import java.util.UUID
import kotlinx.coroutines.flow.first

val categories=mapOf(
    "Document" to "Prescription|Blood test|X-ray|Discharge summary|Medical bill|Vaccination|Insurance|Other",
    "Expense" to "Medicines|Doctor consultation|Laboratory|Hospital|Equipment|Insurance|Other")
val fields=mapOf(
    "Batch" to "Brand|Generic name|Strength|Type|Manufacturer|Batch number|Manufactured|Quantity|Unit|Low threshold|Purchased|Price|Location|Sharing|Alert days",
    "Document" to "Category|Doctor|Hospital|Follow-up|Tags",
    "Appointment" to "Specialization|Clinic|Address|Phone|Consultation fee|Reason|Follow-up|Reminders|Repeat days|Repeat until",
    "Reading" to "Value|Unit|Diastolic|Pulse|Context|Target minimum|Target maximum|Reminders|Repeat days|Repeat until",
    "Expense" to "Amount|Currency|Category|Provider|Payment method",
    "Course" to "End date|Hospital|Follow-up",
    "Trip" to "Destination|Return date|Return time|Home zone|Destination zone|Extra days|Profiles",
    "Refill" to "Pharmacy",
    "Voice" to "Assignment|Schedule ID")
val names=mapOf("Document" to "Document title","Batch" to "Medicine name","Appointment" to "Doctor name",
    "Reading" to "Measurement","Trip" to "Trip name","Expense" to "Description","Voice" to "Recording name",
    "Course" to "Treatment group","Refill" to "Medicine name")
val links=listOf("Medicine IDs","Document IDs","Course ID")
fun Entry.ids(key:String)=this[key].split(",").mapNotNull {it.toLongOrNull()}.toSet()
fun toggle(raw:String,value:String):String {
    val ids=raw.split(",").filter(String::isNotBlank)
    return (if(value in ids) ids-value else ids+value).joinToString(",")
}
fun validateEntry(e:Entry):String? {
    val numeric=listOf("Quantity","Low threshold","Price","Amount","Consultation fee","Value","Pulse","Diastolic","Target minimum","Target maximum")
    val bad=numeric.firstOrNull { e[it].isNotBlank() && !e[it].matches(Regex("-?[0-9]{1,9}(\\.[0-9]{1,4})?")) }
    if(bad!=null)return "Check $bad."
    for(key in listOf("Manufactured","Purchased","Follow-up","Repeat until","End date","Return date")) {
        if(e[key].isNotBlank() && e[key].dayOrNull()==null)return "Check $key."
    }
    if(e["Repeat days"].isNotEmpty() && e["Repeat days"].toIntOrNull() !in 1..3650)return "Repeat every 1 to 3650 days."
    if((e["Repeat until"].dayOrNull() ?: e.day)<e.day)return "Repeat until must follow the start."
    if(e["Reminders"].isNotBlank() && e["Reminders"].split(",").any { it.trim().toIntOrNull() !in 0..525600 }) return "Use comma-separated minutes from 0 to 525600."
    return when(e.kind) {
        "Batch" -> when {
            units(e["Quantity"])==null || e["Unit"].isBlank()->"Enter quantity and unit."
            e["Alert days"].toIntOrNull() !in 0..3650 ->"Use 0 to 3650 alert days."
            (e["Manufactured"].dayOrNull() ?: e.day)>e.day -> "Manufacture date follows expiry."
            listOf("Price","Low threshold").any {e[it].startsWith("-")} -> "Enter nonnegative price and threshold."
            else -> null
        }
        "Document" -> if(e["Files"].isBlank()) "Attach at least one image or PDF." else null
        "Reading" -> when {
            e["Value"].isBlank() || e["Unit"].isBlank()->"Enter a measurement and unit."
            e.title=="Blood pressure" && e["Diastolic"].isBlank()->"Enter both blood pressure values."
            e["Target minimum"].isNotEmpty() && e["Target maximum"].isNotEmpty() && e["Target minimum"].toDouble()>e["Target maximum"].toDouble()->"Check target order."
            else -> null
        }
        "Expense" -> if(!validMoney(e["Amount"],e["Currency"])) "Check amount and three-letter currency." else null
        "Trip" -> tripError(e)
        "Course" -> if((e["End date"].dayOrNull() ?: e.day)<e.day) "Check treatment dates." else null
        "Voice" -> if(e["Audio"].isBlank()) "Record a message." else null
        else -> null
    }
}
@Composable fun RecordForm(vm:Model,s:State,kind:String,id:Long,back:()->Unit) {
    val original=remember { s.records.find {it.kind==kind && it.id==id && it.profileId==s.owner.id} }
    if(id!=0L && original==null) {Text("Record unavailable");return}
    val c=LocalContext.current
    val initial=remember {
        JSONObject(original?.info ?: "{}").apply {
            if(original==null) {
                categories[kind]?.let {put("Category",it.substringBefore("|"))}
                when(kind) {
                    "Batch" -> {put("Sharing","Personal");put("Alert days","30")}
                    "Reading" -> put("Unit","mmHg")
                    "Expense" -> put("Currency",s.prefs.get("Currency","INR"))
                    "Appointment" -> put("Reminders","60,0")
                    "Trip" -> {put("Home zone",ZoneId.systemDefault().id);put("Destination zone",ZoneId.systemDefault().id);put("Extra days","0");put("Return time","18:00");put("Profiles",s.owner.id.toString())}
                }
                put("Reference",UUID.randomUUID().toString())
            }
        }.toString()
    }
    var raw by rememberSaveable {mutableStateOf(initial)}
    val info=JSONObject(raw)
    fun set(k:String,v:String){raw=JSONObject(raw).put(k,v).toString()}
    var title by rememberSaveable {mutableStateOf(original?.title ?: if(kind=="Reading") "Blood pressure" else "")}
    var type by rememberSaveable {mutableStateOf(if(title in measurements) title else "Custom")}
    var date by rememberSaveable {mutableStateOf(original?.day?.iso() ?: if(kind=="Batch") "" else s.today.iso())}
    var minute by rememberSaveable {mutableIntStateOf(original?.minute ?: LocalTime.now().toSecondOfDay()/60)}
    var saving by remember {mutableStateOf(false)}
    LaunchedEffect(vm){vm.messages.collect {saving=false}}
    fun picker(value:String,onDate:(String)->Unit) {
        val d=LocalDate.ofEpochDay(value.dayOrNull() ?: s.today)
        DatePickerDialog(c,{_,y,m,n -> onDate(LocalDate.of(y,m+1,n).toString())},d.year,d.monthValue-1,d.dayOfMonth).show()
    }
    val day=expiryDate(date)
    val row=(original ?: Entry(profileId=s.owner.id,kind=kind,title="",day=0)).copy(
        title=title.trim(),day=day ?: 0,minute=minute,info=raw)
    val error=when {
        day==null || day !in -150000L..300000L || kind!="Batch" && date.dayOrNull()==null -> "Check the date."
        title.isBlank() -> "Enter "+names[kind].orEmpty().lowercase()+"."
        else -> validateEntry(row)
    }
    Page {
        Hint(s.owner.name)
        Title((if(id==0L) "Add " else "Edit ")+kind.lowercase())
        if(kind=="Reading") {
            Choices(measurements.keys.toList(),type){
                if(it!=type) {
                    type=it; title=if(it=="Custom") "" else it
                    raw=JSONObject(raw).put("Unit",measurements[it]!!.substringBefore("|")).apply {
                        listOf("Value","Diastolic","Pulse","Target minimum","Target maximum","Context").forEach {k->remove(k)}
                    }.toString()
                }
            }
            if(type=="BMI (adult)") Hint("Record a supplied adult BMI only. No classification is applied.")
        }
        if(kind!="Reading" || type=="Custom") Field(names[kind] ?: "Name",title){title=it}
        if(kind=="Batch") Field("Expiry (YYYY-MM or YYYY-MM-DD)",date){date=it}
        Link(when(kind){"Batch"->"Expiry";"Trip"->"Departure";"Course"->"Start";else->"Date"}+" · "+date,Icons.Rounded.CalendarMonth){picker(date){date=it}}
        if(kind in listOf("Appointment","Reading","Trip","Refill")) Link("Time · "+minute.hm(),Icons.Rounded.Schedule){
            TimePickerDialog(c,{_,h,m->minute=h*60+m},minute/60,minute%60,s.prefs.flag("24h")).show()
        }
        fields[kind].orEmpty().split("|").forEach { k ->
            val value=info.optString(k)
            when {
                k=="Quantity" && original!=null -> Hint("Adjust quantity from stock movements.")
                k=="Category" -> Choices(categories.getValue(kind).split("|"),value){set(k,it)}
                k=="Assignment" -> Choices(listOf("Profile","Medicine","Schedule","Default"),value){set(k,it)}
                k=="Sharing" -> Choices(listOf("Personal","Household"),value){set(k,it)}
                k=="Profiles" -> {
                    Heading("Travellers")
                    s.data.profiles.filterNot {it.archived}.forEach {p->
                        Link(p.name,if(p.id in row.ids(k)) Icons.Rounded.CheckCircle else Icons.Rounded.Add){set(k,toggle(value,p.id.toString()))}
                    }
                }
                k=="Unit" && kind=="Reading" && type!="Custom" -> Choices(measurements.getValue(type).split("|"),value){new->
                    val obj=JSONObject(raw)
                    listOf("Value","Target minimum","Target maximum").forEach {key->obj.optString(key).toDoubleOrNull()?.takeIf {it.isFinite()}?.let {obj.put(key,convert(it,value,new).display())}}
                    raw=obj.put(k,new).toString()
                }
                k in listOf("Diastolic","Pulse") && type!="Blood pressure" -> Unit
                k=="Reminders" -> {
                    Hint("Minutes before. Select multiple times or type a comma-separated list. Zero means on time.")
                    val leads=linkedMapOf("1 week" to "10080","1 day" to "1440","3 hours" to "180","1 hour" to "60","30 min" to "30","On time" to "0")
                    leads.forEach { (label,n) -> FilterChip(n in value.split(","),{set(k,toggle(value,n))},{Text(label)}) }
                    Field(k,value){set(k,it)}
                }
                k in listOf("Manufactured","Purchased","Follow-up","Repeat until","End date","Return date") -> {
                    Link(k+" · "+value.ifBlank {"Select"}){picker(value){set(k,it)}}
                    if(value.isNotBlank()) TextButton({set(k,"")}){Text("Clear "+k.lowercase())}
                }
                else -> {
                    if(k=="Alert days") Choices(listOf("90","60","30","15","7"),value){set(k,it)}
                    if(k=="Context" && type=="Blood glucose") Choices(listOf("Fasting","Before meal","After meal","Random"),value){set(k,it)}
                    Field(when {k=="Value" && type=="Blood pressure"->"Systolic";k=="Return time" -> "Return time (HH:mm)";else->k},value){set(k,it)}
                }
            }
        }
        if(kind=="Voice") VoiceRecorder(row["Audio"]){set("Audio",it)}
        if(kind in listOf("Document","Expense","Batch","Course")) Attachments(row["Files"]){set("Files",it)}
        if(kind !in listOf("Trip","Reading")) {
            val refs=mapOf("Medicine IDs" to s.data.meds.filterNot {it.deleted}.map {it.id to it.name},
                "Document IDs" to s.records.filter {it.kind=="Document" && kind!="Document"}.map {it.id to it.title},
                "Course ID" to s.records.filter {it.kind=="Course" && kind=="Appointment"}.map {it.id to it.title})
            refs.filterValues {it.isNotEmpty()}.forEach { (k,options)->
                Heading("Link "+k.substringBefore(" ").lowercase())
                options.forEach { (ref,label)->FilterChip(ref in row.ids(k),{set(k,toggle(row[k],ref.toString()))},{Text("$label #$ref")}) }
            }
        }
        Field("Notes",row["Notes"]){set("Notes",it)}
        error?.let { Text(it,color=MaterialTheme.colorScheme.error) }
        Action("Save "+kind.lowercase(),error==null && !saving){
            saving=true
            vm.perform(back) {
                atomic {
                    if(id==0L) check(dao.entries().first().none {it["Reference"]==row["Reference"]})
                    put(row)
                }
            }
        }
    }
}
suspend fun Medicines.savePrescription(medicine: Medicine, plans: List<MedicineSchedule>, source: Entry) = atomic {
    check(medicine.id == 0L && source.kind == "Document" && source.profileId == medicine.profileId)
    val id = save(medicine, plans, null)
    put(source.with("Medicine IDs", (source.ids("Medicine IDs") + id).joinToString(",")))
    id
}
