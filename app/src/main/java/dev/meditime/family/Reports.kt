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

import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.print.*
import android.os.*
import java.io.*
import android.content.Context

data class ReportRow(val label:String,val heading:Boolean,val y:Float)
fun paginate(lines:List<String>,w:Int=595,h:Int=842):List<List<ReportRow>> {
    val pad=if(w<300)10f else 38f
    val size=if(w<300)8f else 11f
    val ink=Paint(Paint.ANTI_ALIAS_FLAG)
    var y=pad+size*4
    val pages=mutableListOf(mutableListOf<ReportRow>())
    for(raw in lines) {
        val heading=raw.startsWith("#")
        ink.textSize=if(heading)size*1.1f else size
        ink.isFakeBoldText=heading
        for(fragment in raw.removePrefix("#").lines()) {
            var text=fragment
            do {
                if(y>h-pad-size*(if(heading) 4 else 2)) {
                    pages.add(mutableListOf())
                    y=pad+size*4
                }
                var count=ink.breakText(text,true,w-2*pad,null)
                if(count<text.length && count>0) {
                    val split=text.lastIndexOf(' ',count)
                    count=if(split>count/2)split else java.text.BreakIterator.getCharacterInstance().apply {setText(text)}.preceding(count+1)
                }
                if(count<=0 && text.isNotEmpty()) count=Character.charCount(text.codePointAt(0))
                pages.last().add(ReportRow(text.take(count),heading,y))
                y+=size*1.85f
                text=text.drop(count).trimStart()
            }while(text.isNotEmpty())
        }
    }
    return pages
}
fun reportPdf(title:String,lines:List<String>,w:Int=595,h:Int=842):ByteArray {
    val out=ByteArrayOutputStream()
    val pdf=PdfDocument()
    val ink=Paint(Paint.ANTI_ALIAS_FLAG)
    val pad=if(w<300)10f else 38f
    val size=if(w<300)8f else 11f
    val pages=paginate(lines,w,h)
    try {
        pages.forEachIndexed {i,rows->
            val page=pdf.startPage(PdfDocument.PageInfo.Builder(w,h,i+1).create())
            try {
                val canvas=page.canvas
                ink.color=0xff0f766e.toInt()
                ink.isFakeBoldText=true;ink.textSize=size*1.5f
                canvas.drawText(title,pad,pad+size,ink)
                canvas.drawRect(pad,pad+size*2,w-pad,pad+size*2+1,ink)
                ink.isFakeBoldText=false;ink.textSize=size*.84f
                canvas.drawText("MediTime    "+LocalDate.now()+"    "+(i+1)+" / "+pages.size,pad,h-pad,ink)
                rows.forEach { row->
                    ink.color=if(row.heading)0xff0f766e.toInt() else 0xff102a2a.toInt()
                    ink.isFakeBoldText=row.heading
                    ink.textSize=if(row.heading)size*1.1f else size
                    canvas.drawText(row.label,pad,row.y,ink)
                }
            } finally {pdf.finishPage(page)}
        }
        pdf.writeTo(out)
    } finally {pdf.close()}
    return out.toByteArray()
}
fun printPdf(c:Context,bytes:ByteArray) {
    c.getSystemService(PrintManager::class.java)!!.print("MediTime",object:PrintDocumentAdapter(){
        override fun onLayout(old:PrintAttributes?,new:PrintAttributes,cancel:CancellationSignal,cb:LayoutResultCallback,extras:Bundle?) {
            if(cancel.isCanceled)cb.onLayoutCancelled() else cb.onLayoutFinished(PrintDocumentInfo.Builder("MediTime.pdf")
                .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).build(),true)
        }
        override fun onWrite(pages:Array<out PageRange>,fd:ParcelFileDescriptor,signal:CancellationSignal,cb:WriteResultCallback) {
            CoroutineScope(Dispatchers.IO).launch {
                runCatching { ParcelFileDescriptor.AutoCloseOutputStream(fd).use {it.write(bytes)} }
                    .onSuccess { if(signal.isCanceled)cb.onWriteCancelled() else cb.onWriteFinished(arrayOf(PageRange.ALL_PAGES)) }
                    .onFailure {cb.onWriteFailed("Could not write PDF")}
            }
        }
    },PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.ISO_A4).build())
}
@Composable fun PdfPreview(bytes:ByteArray) {
    val c=LocalContext.current
    ContentViewer(bytes)
    Link("Print",Icons.Rounded.Print){runCatching {printPdf(c,bytes)}.onFailure {c.say("Printing unavailable")}}
}
fun Long.fullTime()=Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
val reports=listOf("Adherence","Medicines","Blood pressure","Blood glucose","Weight","All readings","Appointments","Expenses","Inventory")
fun longestCompleteRun(doses: List<DoseOccurrence>, today: Long): Int {
    var run = 0
    var best = 0
    var previous: Long? = null
    for ((day, rows) in doses.filter { it.localDay < today }.groupBy { it.localDay }.toSortedMap()) {
        if (previous != day - 1) run = 0
        run = if (rows.all { it.status == Status.Taken }) run + 1 else 0
        best = maxOf(best, run)
        previous = day
    }
    return best
}
fun reportLines(s:State,first:Long,last:Long,sections:List<String>,personal:Boolean)=buildList<String> {
    if(personal)add(s.owner.name)
    add(first.iso()+" to "+last.iso())
    val doses=s.data.doses.filter {it.scheduled<=s.now && it.localDay in first..last}
    val entries=s.records.filter {it.day in first..last && it.profileId==s.owner.id}
    sections.forEach { section ->
        add("#"+section)
        when(section) {
            "Adherence" -> {
                add("Recorded intake only · "+doses.adherence(s.now)+"% of "+doses.size+" elapsed scheduled doses")
                add("Longest complete run through yesterday · "+longestCompleteRun(doses,s.today)+" days")
                doses.forEach {add(it.scheduled.fullTime()+"   "+it.label+"   "+it.status+" "+it.actual?.fullTime().orEmpty())}
            }
            "Medicines" -> s.data.meds.filter {it.active}.forEach {m->
                add(m.name+" "+m.strength+" · "+m.dosage+" · "+m.instructions)
                s.data.schedules.filter {it.enabled && it.medicineId==m.id}.forEach {
                    add(it.time.hm()+" "+it.frequency+" "+if(it.frequency=="Weekdays")dev.meditime.ui.screens.daySummary(it.weekdays) else "× "+it.interval)
                }
            }
            "Inventory" -> s.records.filter {it.kind=="Batch" && it.profileId==s.owner.id}.forEach {add(it.title+" · "+it.stock()+" "+it["Unit"]+" · expiry "+it.day.iso())}
            "Expenses" -> entries.filter {it.kind=="Expense"}.groupBy {it["Currency"]}.forEach { (currency,items)->
                add(currency+" "+items.sumOf { it["Amount"].toBigDecimal() })
                items.forEach {add(it.day.iso()+" "+it["Category"]+" "+it.title+" "+it["Amount"])}
            }
            "Appointments" -> entries.filter {it.kind=="Appointment"}.forEach {add(it.day.iso()+" "+it.minute.hm()+" "+it.title+" "+it.status+if(personal)" "+it["Notes"] else "")}
            else -> entries.filter {it.kind=="Reading" && (section=="All readings" || it.title==section)}.forEach {
                add(it.day.iso()+" "+it.minute.hm()+"   "+it.title+"   "+it.reading()+" "+it["Context"]+if(personal)" "+it["Notes"] else "")
            }
        }
    }
}
@Composable fun Reports(s:State) {
    var start by rememberSaveable {mutableLongStateOf(s.today-29)}
    var end by rememberSaveable {mutableLongStateOf(s.today)}
    var selected by remember {mutableStateOf(listOf("Adherence"))}
    var personal by rememberSaveable {mutableStateOf(false)}
    val scope=rememberCoroutineScope()
    val c=LocalContext.current
    var pdf by remember(start,end,selected,personal){mutableStateOf<ByteArray?>(null)}
    val doses=s.data.doses.filter {it.localDay in start..end && it.scheduled<=s.now}
    Page {
        Title("Reports")
        RangePicker(s.today){a,b->start=a;end=b}
        Panel {
            Heading(doses.adherence(s.now).toString()+"% recorded adherence")
            Hint("Includes skipped doses in the total. Entries cannot verify consumption.")
            Text("Longest complete run through yesterday · "+longestCompleteRun(doses,s.today)+" days")
            val week=doses.filter {it.localDay >= end-6}
            if(week.isNotEmpty()) Text("Last "+minOf(7L,end-start+1)+" days of selection · "+week.adherence(s.now)+"%")
            val missed=doses.filter {it.status==Status.Missed}.groupingBy {it.scheduled.fullTime().takeLast(5)}.eachCount().maxByOrNull {it.value}
            missed?.let {Text("Most missed · "+it.key+" ("+it.value+")")}
            doses.groupBy {YearMonth.from(it.scheduled.date())}.forEach { (mo,d)->Text("$mo · "+d.adherence(s.now)+"%")}
            doses.groupBy {it.medicineId}.forEach { (_,d)->Text(d.last().label+" · "+d.adherence(s.now)+"%")}
        }
        Heading("Include in PDF")
        Link("Complete summary"){selected=reports-listOf("Blood glucose","Blood pressure","Weight")}
        reports.forEach {label->FilterChip(label in selected,{selected=if(label in selected) selected-label else selected+label},{Text(label)})}
        Link(if(personal)"Remove profile name and notes" else "Include profile name and notes"){personal=!personal}
        Hint("Review the contents before sharing. User-entered labels may identify someone.")
        Action("Preview report",selected.isNotEmpty() && start<=end) {
            scope.launch {runCatching {withContext(Dispatchers.Default) {reportPdf("Health report",reportLines(s,start,end,selected,personal))}}
                .onSuccess {pdf=it}.onFailure {c.say("Cannot generate report")}}
        }
        pdf?.let { PdfPreview(it) }
    }
}