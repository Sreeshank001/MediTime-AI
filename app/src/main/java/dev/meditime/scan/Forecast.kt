package dev.meditime.scan
import androidx.compose.runtime.*
import androidx.compose.material3.Text
import dev.meditime.data.entities.*
import dev.meditime.domain.usecases.*
import dev.meditime.family.*
import dev.meditime.settings.*
import dev.meditime.ui.State
import dev.meditime.ui.components.*
import dev.meditime.rhythm.Rhythm
import java.time.*
import kotlinx.coroutines.*

@Composable fun WeekAhead(s:State,go:(String)->Unit) {
    val zone=ZoneId.systemDefault()
    var day by remember(s.today){mutableLongStateOf(s.today)}
    val rows=s.data.doses
    var lead by remember { mutableStateOf<Pair<Long,Int>?>(null) }
    LaunchedEffect(rows,s.now/60000){
        lead=withContext(Dispatchers.Default){
            Rhythm.analyze(Rhythm.history(rows,s.now,zone),Rhythm.upcoming(rows,s.now,zone))?.lead?.let{it.day to it.band}
        }
    }
    Page {
        Title("Week ahead")
        val days=(s.today..s.today+6).map{LocalDate.ofEpochDay(it).toString()}
        Choices(days,LocalDate.ofEpochDay(day).toString()){day=LocalDate.parse(it).toEpochDay()}
        lead?.takeIf{it.first==day}?.let {Panel {
            Heading("Model estimate")
            Hint(Rhythm.names[it.second]+" reminders may go unconfirmed. No schedules changed.")
            Link("View evidence"){go("rhythm")}
        }}
        Heading("Scheduled and recorded")
        val events=rows.filter{it.localDay==day}
        if(events.isEmpty())Hint("No doses on this day")
        events.forEach{e->Panel{
            Heading(clock(e.scheduled)+" · "+e.label)
            Hint(e.status.name)
            s.data.meds.find{it.id==e.medicineId}?.let{m->
                Text(m.instructions)
                if(m.tracking){
                    val demand=rows.filter{it.medicineId==m.id && it.status==Status.Upcoming && it.localDay<=day}.sumOf{it.cost}
                    Hint("Stock now "+m.stock.amount()+" · projected at day end "+(m.stock-demand).coerceAtLeast(0).amount())
                    if(demand>m.stock)Heading("Projected shortage · "+(demand-m.stock).amount())
                }
                Link("History"){go("history/"+m.id)}
            }
        }}
        s.records.filter{it.kind in listOf("Batch","Appointment","Course","Refill") && it.status !in listOf("Cancelled","Disposed")}.forEach{entry->
            if(entry.dates(day,day).any() || entry["End date"].dayOrNull()==day)
                Link((if(entry.kind=="Batch")"Expiry" else entry.kind)+" · "+entry.title){go("view/"+entry.id)}
        }
        Hint("Estimates subtract upcoming scheduled quantities only. No stock is changed.")
    }
}
