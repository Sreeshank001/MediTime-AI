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

import java.util.Currency
fun validMoney(raw:String,code:String):Boolean=runCatching {
    val digits=Currency.getInstance(code).defaultFractionDigits
    raw.matches(Regex("[0-9]{1,9}(\\.[0-9]+)?")) && raw.toBigDecimal().signum()>0 && raw.toBigDecimal().scale()<=digits
}.getOrDefault(false)
fun csvCell(value:String):String {
    val out=if(value.trimStart().firstOrNull() in listOf('=','+','-','@')) "'"+value else value
    return "\""+out.replace("\"","\"\"")+"\""
}
@Composable fun Expenses(vm:Model,s:State,go:Open) {
    var span by rememberSaveable {mutableStateOf("Month")}
    val start=when(span){"Year"->s.now.date().withDayOfYear(1).toEpochDay();"Week"->s.today-6;"Today"->s.today;else->s.now.date().withDayOfMonth(1).toEpochDay()}
    val c=LocalContext.current
    val scope=rememberCoroutineScope()
    val rows=s.records.filter {it.kind=="Expense" && it.day in start..s.today}
    val csv=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) {uri->
        if(uri!=null) scope.launch {
            runCatching { withContext(Dispatchers.IO) {
                c.contentResolver.openOutputStream(uri,"wt")!!.bufferedWriter().use { writer->
                    writer.write("Date,Description,Category,Amount,Currency,Provider,Payment,Notes\n")
                    rows.forEach {e->writer.write(listOf(e.day.iso(),e.title,e["Category"],e["Amount"],e["Currency"],e["Provider"],e["Payment method"],e["Notes"]).joinToString(","){csvCell(it)}+"\n")}
                }
            }}.onFailure {c.say("Export failed")}
        }
    }
    var currency by rememberSaveable {mutableStateOf(s.prefs.get("Currency","INR"))}
    val key="Budget"+s.owner.id+currency
    var budget by rememberSaveable(key){mutableStateOf(s.prefs.get(key))}
    Panel {
        Choices(listOf("Today","Week","Month","Year"),span){span=it}
        rows.groupBy {it["Currency"]}.forEach { (code,list)->
            val sum=list.sumOf {it["Amount"].toBigDecimal()}
            Heading("$code $sum")
            val limit=s.prefs.get("Budget"+s.owner.id+code).toBigDecimalOrNull()
            if(span=="Month" && limit!=null && sum>=limit) Text("Monthly budget reached",color=MaterialTheme.colorScheme.error)
            list.groupBy {it["Category"]}.forEach { (category,group)->
                val amount=group.sumOf {it["Amount"].toBigDecimal()}
                Text("$category · $amount")
                LinearProgressIndicator({(amount.toDouble()/sum.toDouble()).toFloat()},Modifier.fillMaxWidth())
            }
        }
        Field("Default currency",currency){currency=it.uppercase()}
        Field("Monthly budget (optional)",budget){budget=it}
        Action("Save budget",validMoney("1",currency) && (budget.isBlank() || validMoney(budget,currency))){
            vm.set("Currency",currency);vm.set(key,budget)
        }
        Link("Export selected period as CSV"){csv.launch("Expenses.csv")}
        Link("PDF reports"){go("reports")}
    }
}