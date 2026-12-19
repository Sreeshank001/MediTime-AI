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

import java.math.BigDecimal
fun printedExpiry(labels:List<String>):Long? {
    val line=labels.singleOrNull{it.contains("expiry",true)} ?: return null
    val date=Regex("(?i)expiry *:? *([0-9]{4}-[0-9]{2}(?:-[0-9]{2})?)").matchEntire(line.trim()) ?: return null
    return expiryDate(date.groupValues[1])
}

fun expiryDate(text:String):Long? = text.dayOrNull() ?: runCatching { YearMonth.parse(text).atEndOfMonth().toEpochDay() }.getOrNull()
fun Entry.stock()=this["Quantity"].toBigDecimalOrNull() ?: BigDecimal.ZERO
fun Entry.expiry(today:Long)=when {
    day<today -> "Expired"
    day<=today+(this["Alert days"].toLongOrNull() ?: 30) -> "Expiring soon"
    else -> "Within recorded period"
}
fun Entry.balance()=when {
    stock().signum()==0 -> "Out of stock"
    stock()<=(this["Low threshold"].toBigDecimalOrNull() ?: BigDecimal.ZERO) -> "Low stock"
    else -> "Available"
}
@Composable fun BatchStatus(e:Entry,s:State) {
    val status=e.expiry(s.today)
    val color=when(status){"Expired" -> Color(0xFFDC2626);"Expiring soon" -> Color(0xFFD97706);else->Color(0xFF16A34A)}
    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        Surface(Modifier.size(12.dp),shape=MaterialTheme.shapes.small,color=color){}
        Heading(status+" · "+e.day.iso())
    }
    Text(e.balance()+" · "+e.stock()+" "+e["Unit"]+" · "+e["Location"])
}
@Composable fun AdjustBatch(vm:Model,s:State,e:Entry) {
    var operation by rememberSaveable {mutableStateOf("")}
    var amount by rememberSaveable {mutableStateOf("")}
    var location by rememberSaveable {mutableStateOf("")}
    Panel {
        Heading("Stock movements")
        Hint("This ledger is independent. Recording a dose only changes the linked medicine’s tracked stock.")
        Choices(listOf("Add","Remove","Dispose","Correct","Transfer"),operation){operation=it}
        if(operation.isNotBlank()) {
            Field(if(operation=="Correct")"New quantity" else "Quantity",amount){amount=it}
            if(operation=="Transfer") Field("New storage location",location){location=it}
            val n=amount.toBigDecimalOrNull() ?: BigDecimal.ZERO
            val after=when(operation){"Correct" -> n;"Add" -> e.stock()+n;else->e.stock()-n}
            Action("Confirm movement",units(amount)!=null && (n.signum()>0 || operation=="Correct") &&
                after.signum()>=0 && units(after.toPlainString())!=null && (operation!="Transfer" || location.isNotBlank() && location!=e["Location"])) {
                val op=operation
                val destination=location
                vm.perform({operation="";amount=""}) { atomic {
                    val moved=op=="Transfer"
                    val whole=moved && after.signum()==0
                    put(if(whole)e.with("Location",destination) else e.with("Quantity",after.toPlainString()))
                    if(moved && !whole) put(e.copy(id=0,revision=0).with("Location",destination).with("Quantity",n.toPlainString()).with("Price",""))
                    put(Entry(profileId=e.profileId,kind="Movement",title="$op $n "+e["Unit"]+if(moved)" to $destination" else "",
                        day=s.today,info=JSONObject().put("Batch",e.id.toString()).toString()))
                } }
            }
        }
        s.records.filter {it.kind=="Movement" && it["Batch"]==e.id.toString()}.forEach {Hint(it.day.iso()+" · "+it.title)}
    }
}