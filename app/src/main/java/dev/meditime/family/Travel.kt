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

fun tripError(e:Entry)=runCatching {
    require(e.ids("Profiles").isNotEmpty() && e["Extra days"].toIntOrNull() in 0..365)
    require(e["Return date"].dayOrNull()!!-e.day in 0..1095)
    require(e.returnAt()>e.departAt())
    null
}.getOrElse {"Check traveller selection, dates, HH:mm and timezones such as Asia/Kolkata. Maximum three years plus 365 extra days."}
fun Entry.departAt()=wall(day,minute,ZoneId.of(this["Home zone"]))
fun Entry.returnAt()=wall(this["Return date"].dayOrNull()!!,LocalTime.parse(this["Return time"]).toSecondOfDay()/60,ZoneId.of(this["Destination zone"]))
data class Packed(val medicine:Medicine,val need:Long?,val home:List<Long>,val local:List<Long>)
fun packing(data:Snapshot,trip:Entry):List<Packed> {
    val home=ZoneId.of(trip["Home zone"])
    val local=ZoneId.of(trip["Destination zone"])
    val start=trip.departAt()
    val end=Instant.ofEpochMilli(trip.returnAt()).atZone(local).plusDays(trip["Extra days"].toLong()).toInstant().toEpochMilli()
    return data.meds.filter {it.active && it.profileId in trip.ids("Profiles") && data.profiles.any {p->p.id==it.profileId && !p.archived}}.mapNotNull { m->
        val plans=data.schedules.filter {it.medicineId==m.id}
        fun at(zone:ZoneId)=plans.flatMap { plan ->
            generate(m,plan,maxOf(start,m.updated),end,zone).map {it.scheduled}.filter {it<end}
        }.sorted()
        val a=at(home);val b=at(local)
        val cost=if(m.tracking)m.consumption else units(m.dosage.substringBefore(" "))
        if(a.isEmpty() && b.isEmpty()) null else Packed(m,cost?.let {Math.multiplyExact(it,a.size.toLong())},a,b)
    }
}
@Composable fun Packing(vm:Model,s:State,trip:Entry) {
    val family=vm.state.collectAsState().value ?: return
    var rows by remember {mutableStateOf<List<Packed>?>(null)}
    LaunchedEffect(family.data,trip) {rows=withContext(Dispatchers.Default){packing(family.data,trip)}}
    val list=rows ?: return
    val selected=trip.ids("Packed")
    Heading("Packed "+list.count {it.medicine.id in selected}+" of "+list.size)
    Hint("Quantities follow home times through the return instant, plus extra days. Check both previews. Fixed hourly schedules keep their original interval.")
    val lines=mutableListOf<String>()
    list.forEach { r->
        val m=r.medicine
        val name=family.data.profiles.find {it.id==m.profileId}?.name.orEmpty()+" · "+m.name+" "+m.strength
        val amount="Required "+(r.need?.amount() ?: "unknown")+" · available "+if(m.tracking)m.stock.amount()+" · short "+((r.need ?: 0)-m.stock).coerceAtLeast(0).amount() else "untracked"
        lines.add(name+" · "+amount+" · "+if(m.id in selected)"Packed" else "Pending")
        Panel {
            Photo(m.photo)
            Heading(name)
            Text(amount)
            Hint("Consumption basis · "+if(m.tracking)"inventory units" else m.dosage.substringAfter(" "))
            fun preview(times:List<Long>,zone:String)=times.take(4).joinToString(", "){Instant.ofEpochMilli(it).atZone(ZoneId.of(zone)).format(DateTimeFormatter.ofPattern("dd MMM HH:mm"))}
            Text("Home ("+r.home.size+") · "+preview(r.home,trip["Home zone"]))
            Text("Destination ("+r.local.size+") · "+preview(r.local,trip["Destination zone"]))
            if(r.home.zipWithNext {a,b->b-a}!=r.local.zipWithNext {a,b->b-a} || r.home.size!=r.local.size)
                Text("Intervals or dose counts differ. Review before changing times.",color=MaterialTheme.colorScheme.error)
            Link(if(m.id in selected)"Packed · Undo" else "Mark packed"){vm.perform {put(trip.with("Packed",toggle(trip["Packed"],m.id.toString())))}}
        }
    }
    var pdf by remember(trip){mutableStateOf<ByteArray?>(null)}
    Action("Packing PDF"){pdf=reportPdf("Packing list",lines)}
    pdf?.let {PdfPreview(it)}
    var confirm by remember {mutableStateOf(false)}
    val pinned=s.prefs.get("Fixed zone")
    Hint("Time basis for all profiles · "+pinned.ifEmpty {"Device timezone"}+". This setting applies immediately and remains until reset. The original local schedules are retained.")
    Link(if(pinned.isEmpty())"Keep home timezone" else "Return to device timezone"){confirm=true}
    if(confirm) Confirm("Change all local reminders?","This can shorten or lengthen intervals. Hourly schedules stay fixed. Review your prescription first.",{confirm=false}){
        vm.set("Fixed zone",if(pinned.isEmpty())trip["Home zone"] else "")
    }
}