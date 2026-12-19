package dev.meditime.family

import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd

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
import dev.meditime.ui.screens.low
import dev.meditime.ui.State
import dev.meditime.ui.components.*
import dev.meditime.ui.theme.*
import java.time.*
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.*
import org.json.JSONObject

@Composable fun ProfileBar(s:State,go:Open) {
    var menu by remember {mutableStateOf(false)}
    Row(Modifier.fillMaxWidth().padding(horizontal=16.dp),verticalAlignment=Alignment.CenterVertically) {
        TextButton({go("family")},Modifier.weight(1f)) {
            Icon(Icons.Rounded.AccountCircle,null,tint=when(s.owner["Color"]){
                "Blue" -> Color(0xFF2563EB); "Plum"->Color(0xFFAA5387);else->MaterialTheme.colorScheme.primary })
            Spacer(Modifier.width(8.dp))
            Text(s.owner.name,Modifier.weight(1f),maxLines=1)
            Icon(Icons.Rounded.ExpandMore,null)
        }
        IconButton({go("search")}){Icon(Icons.Rounded.Search,"Search")}
        Box {
            SmallFloatingActionButton({menu=true}){Icon(Icons.AutoMirrored.Rounded.PlaylistAdd,tr("Quick add"))}
            DropdownMenu(menu,{menu=false}) {
                listOf("Medicine","Reading","Appointment","Document","Expense").forEach { k ->
                    DropdownMenuItem({Text(tr(if(k=="Document") "Prescription" else if(k=="Reading") "Health reading" else k))},
                        {menu=false;go(if(k=="Medicine") "edit/0" else "form/$k/0")})
                }
            }
        }
    }
}

private val cards=listOf("Appointments","Expiry","Health","Spending","Adherence","Refills")
fun sections(s:State)=s.prefs.get("Cards"+s.owner.id,cards.joinToString("|")).split("|").filter {it in cards}
@Composable fun Customize(vm:Model,s:State) {
    val order=sections(s)
    Page {
        Title("Your home")
        val key="Compact"+s.owner.id
        Choices(listOf("Compact","Detailed"),if(s.prefs.flag(key)) "Compact" else "Detailed"){vm.set(key,it=="Compact")}
        (order+(cards-order.toSet())).forEach { label ->
            val on=label in order
            Row(verticalAlignment=Alignment.CenterVertically) {
                Switch(on,{ vm.set("Cards"+s.owner.id,(if(on) order-label else order+label).joinToString("|")) })
                Text(label,Modifier.weight(1f).padding(start=12.dp))
                if(on && order.first()!=label) IconButton({
                    val list=order.toMutableList()
                    java.util.Collections.swap(list,list.indexOf(label),list.indexOf(label)-1)
                    vm.set("Cards"+s.owner.id,list.joinToString("|"))
                }){Icon(Icons.Rounded.ArrowUpward,"Move $label up")}
            }
        }
    }
}
@Composable fun Dashboard(s:State,go:Open) {
    val compact=s.prefs.flag("Compact"+s.owner.id)
    sections(s).forEach { card ->
        if(card=="Refills") s.data.meds.filter { it.active && it.low }.forEach {
            Link(it.name+if(it.stock==0L) " · Out of stock" else " · Low stock",Icons.Rounded.Inventory2){go("detail/"+it.id)}
        }
        val list=when(card) {
            "Appointments" -> s.records.filter {it.kind=="Appointment" && it.day>=s.today && it.status.isBlank()}.sortedBy {it.day}
            "Expiry" -> s.records.filter {it.kind=="Batch" && it.day<=s.today+(it["Alert days"].toIntOrNull() ?: 30)}
            "Health" -> s.records.filter {it.kind=="Reading"}
            "Spending" -> s.records.filter {it.kind=="Expense" && YearMonth.from(LocalDate.ofEpochDay(it.day))==YearMonth.from(s.now.date())}
            else -> emptyList()
        }
        if(list.isNotEmpty()) Panel {
            Heading(if(card=="Spending") "This month" else card)
            if(card=="Spending") list.groupBy {it["Currency"]}.forEach { (unit,items) ->
                Link(unit+" "+items.sumOf { it["Amount"].toBigDecimalOrNull() ?: java.math.BigDecimal.ZERO }){go("list/Expense")}
            } else list.take(if(compact) 1 else 3).forEach { e ->
                Link(e.title+" · "+if(card=="Health") e["Value"]+" "+e["Unit"] else e.day.iso()){go("view/"+e.id)}
            }
        }
        if(card=="Adherence" && !compact && s.data.doses.any {it.scheduled<=s.now}) Panel {
            Link("Last 7 days"){go("history")}
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                for(i in 6 downTo 0) {
                    val elapsed=s.data.doses.filter {it.localDay==s.today-i && it.scheduled<=s.now}
                    val pct=elapsed.adherence(s.now)
                    Column(horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Bottom,modifier=Modifier.height(90.dp)) {
                        Hint(if(elapsed.isEmpty()) "–" else "$pct")
                        Surface(Modifier.width(16.dp).height((pct/2+2).dp),color=MaterialTheme.colorScheme.primary){}
                        Hint(LocalDate.ofEpochDay(s.today-i).dayOfWeek.name.take(1))
                    }
                }
            }
        }
    }
}