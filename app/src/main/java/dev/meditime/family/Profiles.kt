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

val State.records get()=data.entries
val State.today get()=now.date().toEpochDay()
typealias Open=(String)->Unit
fun String.dayOrNull()=runCatching {LocalDate.parse(trim()).toEpochDay()}.getOrNull()?.takeIf {it in -150000L..300000L}
fun Long.iso()=LocalDate.ofEpochDay(this).toString()
fun Int.hm()=LocalTime.of(this/60,this%60).toString()

@Composable fun Family(vm:Model,s:State,go:Open) {
    Page {
        Title("Family")
        Action("New profile"){go("person/0")}
        s.data.profiles.forEach { p ->
            val data=s.data.owned(p.id)
            val doses=data.doses.filter { it.localDay==s.today }
            Panel {
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                    Photo(p["Photo"])
                    Column {
                        Heading(p.name)
                        Hint(if(p.archived) "Archived" else p["Relationship"].ifBlank {"Self"})
                    }
                }
                if(!p.archived) {
                    Text(doses.count {it.status==Status.Taken}.toString()+" taken · "+doses.count {it.open}+" left · "+
                        doses.count {it.open && it.due<=s.now}+" unconfirmed")
                    data.doses.filter {it.open}.minByOrNull {it.due}?.let {Text("Next · "+it.due.date()+" "+clock(it.due))}
                    val low=data.meds.filter {it.active && it.tracking && it.stock<=it.threshold}
                    if(low.isNotEmpty()) Hint("Refill · "+low.joinToString {it.name})
                    val spending=data.entries.filter {it.kind=="Expense" && it.day in s.now.date().withDayOfMonth(1).toEpochDay()..s.today}
                    spending.groupBy {it["Currency"]}.forEach { (currency,items)->
                        Hint("This month · "+currency+" "+items.sumOf {it["Amount"].toBigDecimal()})
                    }
                    if(s.owner.id!=p.id) Action("Switch to "+p.name){vm.set("Owner",p.id)}
                }
                Link("Profile details"){go("person/"+p.id)}
            }
        }
    }
}

@Composable fun Person(vm:Model,s:State,id:Long,back:()->Unit) {
    val profile=s.data.profiles.find { it.id==id } ?: Profile(name="")
    var name by rememberSaveable {mutableStateOf(profile.name)}
    var raw by rememberSaveable {mutableStateOf(profile.info)}
    val info=JSONObject(raw)
    fun field(key:String,value:String){raw=info.put(key,value).toString()}
    val c=LocalContext.current
    val scope=rememberCoroutineScope()
    var pending by remember {mutableStateOf(false)}
    val photo=rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) {uri ->
        if(uri!=null) scope.launch {
            pending=true
            runCatching { withContext(Dispatchers.IO) {
                val bytes=c.contentResolver.openInputStream(uri)!!.use {it.limited(8000000)}
                val opts=android.graphics.BitmapFactory.Options().apply {inJustDecodeBounds=true}
                android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.size,opts)
                require(opts.outWidth in 1..6000 && opts.outHeight in 1..6000)
                java.io.File.createTempFile("photo",".img",c.filesDir).apply {writeBytes(bytes)}.absolutePath
            }}.onSuccess { raw=JSONObject(raw).put("Photo",it).toString() }.onFailure {Toast.makeText(c,"Choose a smaller image",Toast.LENGTH_LONG).show()}
            pending=false
        }
    }
    var action by remember {mutableStateOf("")}
    var confirmation by remember {mutableStateOf("")}
    Page {
        Title(if(id==0L) "New profile" else "Profile details")
        Photo(info.optString("Photo"))
        Link("Choose profile photo"){photo.launch("image/*")}
        Field("Full name",name){name=it}
        listOf("Relationship" to "Self|Mother|Father|Grandparent|Spouse|Child|Other",
            "Language" to "System|English|Hindi|Telugu","Color" to "Teal|Blue|Plum","Accessibility" to "Standard|Companion").forEach { (k,values) ->
            Heading(k)
            Choices(values.split("|"),info.optString(k,values.substringBefore("|"))){field(k,if(k=="Language" && it=="System") "" else it)}
        }
        listOf("Birth date (YYYY-MM-DD)","Gender","Blood group","Height (cm)","Weight (kg)","Allergies","Medical conditions","Emergency contacts","Preferred hospital").forEach { k ->
            Field(k,info.optString(k)){field(k,if(k=="Language" && it=="System") "" else it)}
            if(k=="Emergency contacts") Hint("Enter numbers separated by commas. Put the primary number first.")
        }
        val dob=info.optString("Birth date (YYYY-MM-DD)")
        val valid=dob.isBlank() || (dob.dayOrNull() ?: Long.MAX_VALUE)<=s.today
        if(!valid) Text("Check birth date",color=MaterialTheme.colorScheme.error)
        Action("Save profile",valid && name.isNotBlank() && !pending){
            vm.perform(back) {
                val updated=profile.copy(name=name.trim(),info=raw)
                if(id==0L) dao.seed(updated) else dao.update(updated)
            }
        }
        if(id>1) {
            Link(if(profile.archived) "Restore profile" else "Archive profile"){action="Archive"}
            Link("Delete profile"){action="Delete"}
        }
        if(action=="Delete") {
            Field("Type DELETE to permanently remove all records",confirmation){confirmation=it}
            Action("Delete "+profile.name,confirmation=="DELETE",MaterialTheme.colorScheme.error) {
                vm.perform(back){retire(profile,true)}
            }
        }
        if(action=="Archive") Confirm(if(profile.archived)"Restore profile?" else "Archive and stop alarms?",
            "This changes reminder delivery for "+profile.name,{action=""}) {vm.perform(back){retire(profile,false)}}
    }
}

fun java.io.InputStream.limited(limit:Int):ByteArray {
    val out=java.io.ByteArrayOutputStream()
    val buffer=ByteArray(32768)
    while(true) {
        val n=read(buffer)
        if(n<0) break
        require(out.size()+n<=limit)
        out.write(buffer,0,n)
    }
    return out.toByteArray()
}