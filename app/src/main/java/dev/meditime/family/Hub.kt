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

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import dev.meditime.ui.screens.Editor
import dev.meditime.ui.screens.DoseActions
import dev.meditime.services.Speech
import dev.meditime.settings.Options

val shortcuts=linkedMapOf("Week ahead" to "weekAhead","Calendar" to "calendar","Health" to "health","Privacy & AI transparency" to "privacyAI","Family profiles" to "family","Medicine cabinet" to "list/Batch","Document vault" to "list/Document",
    "Appointments" to "list/Appointment","Doctor directory" to "doctors","Expenses" to "list/Expense",
    "Treatment & discharge" to "list/Course","Refill reminders" to "list/Refill","Reports" to "reports",
    "History" to "history","Travel" to "list/Trip","Scan medicine" to "scan","Emergency card" to "emergency",
    "Family recordings" to "list/Voice","Widgets" to "widgets","Customize home" to "custom",
    "Companion mode" to "companion","Application lock" to "lock","Backup and restore" to "backup","Settings" to "settings")
@Composable fun More(go:Open) {
    Page {
        Title("More")
        shortcuts.entries.chunked(5).forEach {group->Panel {group.forEach {Link(it.key){go(it.value)}}}}
    }
}
fun NavGraphBuilder.extraRoutes(vm:Model,s:State,all:State,go:Open,closePrescription:()->Unit) {
    composable("backup"){Backup(vm)}
    composable("reports"){Reports(s)}
    composable("label/{id}"){Labels(vm,s,it.arguments!!.getString("id")!!.toLong())}
    composable("scan"){Scan(s,go)}
    composable("emergency"){Emergency(s,go)}
    composable("widgets"){Widgets(vm,all)}
    composable("doctors"){Directory(s,go)}
    composable("search"){Search(s,go)}
    composable("lock"){LockPanel(vm,s,true){go("more")}}
    composable("companion"){Companion(vm,s,go)}
    composable("prescription/{id}"){ entry->
        val doc=s.records.find {it.id==entry.arguments!!.getString("id")!!.toLong()}
        val file=doc?.get("Files")?.substringBefore(",")
        Column {
            if(!file.isNullOrBlank()) Box(Modifier.fillMaxWidth().weight(0.4f).verticalScroll(rememberScrollState())){Column { DocumentImage(file) }}
            Box(Modifier.weight(0.6f)){if(doc?.kind=="Document") Editor(vm,s,0,doc){closePrescription()} else Hint("Document unavailable")}
        }
    }
}
@Composable fun Directory(s:State,go:Open) {
    Page {
        Title("Doctor directory")
        val visits=s.records.filter {it.kind=="Appointment"}
        if(visits.isEmpty())Hint("Add a visit to include your doctor here.")
        visits.groupBy {it.title}.forEach { (name,appointments) ->
            val e=appointments.first()
            Panel {
                Heading(name);Text(e["Specialization"]+" · "+e["Clinic"]);Hint(e["Address"]+" "+e["Phone"])
                appointments.forEach {Link(it.day.iso()+" "+it.status){go("view/"+it.id)}}
                s.records.filter {it.kind=="Document" && it["Doctor"].equals(name,true)}.forEach {Link(it.title){go("view/"+it.id)}}
            }
        }
    }
}
@Composable fun Search(s:State,go:Open) {
    var query by rememberSaveable { mutableStateOf("") }
    Page {
        Title("Search · "+s.owner.name)
        Field("Medicine, doctor, document or course",query){query=it}
        if(query.isNotBlank()) {
            val meds=s.data.meds.filter {!it.deleted && (it.name+" "+it.strength+" "+it.notes).contains(query,true)}
            val entries=s.records.filter {it.kind in titles && it.search(query)}
            if(meds.isEmpty() && entries.isEmpty()) Hint("No results")
            meds.forEach {Link(it.name){go("detail/"+it.id)}}
            entries.take(100).forEach {Link(it.kind+" · "+it.title){go("view/"+it.id)}}
        }
    }
}
@Composable fun Companion(vm:Model,s:State,go:Open) {
    val context=LocalContext.current
    val speech=remember { Speech(context.applicationContext) }
    DisposableEffect(Unit){onDispose {speech.stop()}}
    val lang=s.owner["Language"].ifBlank {s.prefs.get("Language","English")}
    fun translate(en:String,hi:String,te:String)=when(lang){"Hindi"->hi;"Telugu"->te;else->en}
    var family by remember {mutableStateOf(false)}
    val next=s.data.doses.filter {it.open}.minByOrNull {it.due}
    Page {
        if(s.owner["Photo"].isNotBlank()) Photo(s.owner["Photo"],true)
        Title(s.owner.name)
        Text(clock(s.now),style=MaterialTheme.typography.displayMedium)
        if(next!=null) {
            val m=s.data.meds.find {it.id==next.medicineId}
            Panel {
                Photo(m?.photo.orEmpty(),true)
                Title(next.label)
                Heading(clock(next.due)+" · "+((next.due-s.now)/MINUTE).coerceAtLeast(0)+" min")
                Action(translate("Read aloud","सुनें","వినండి")){speech.speak(Options(s.prefs.values+("Language" to lang)),next.label+" "+m?.instructions.orEmpty())}
                if(next.localDay==s.today)DoseActions(vm,next,true)
            }
        }
        Action(translate("My medicines","मेरी दवाएँ","నా మందులు")){go("meds")}
        Action(translate("Today's schedule","आज का समय","ఈ రోజు షెడ్యూల్")){go("calendar")}
        Action(translate("Call family","परिवार को कॉल करें","కుటుంబానికి కాల్ చేయండి")){family=!family}
        if(family)Contacts(s.owner)
        Link("Profile preferences"){go("person/"+s.owner.id)}
    }
}