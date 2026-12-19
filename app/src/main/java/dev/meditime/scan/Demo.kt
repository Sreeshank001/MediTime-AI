package dev.meditime.scan
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import dev.meditime.*
import dev.meditime.ui.Model
import dev.meditime.ui.State
import dev.meditime.ui.components.*
import dev.meditime.domain.usecases.*
import dev.meditime.data.entities.*
import dev.meditime.family.*
import dev.meditime.rhythm.*
import java.time.*
import kotlinx.coroutines.flow.first

fun Model.populate() {
    check(BuildConfig.JUDGE)
    perform {
        val today=LocalDate.now().toEpochDay()
        atomic {
            dao.wipe();dao.clearFamily()
            dao.seed(Profile(1,"Lakshmi").copy(info="""{"Relationship":"Mother"}"""))
            dao.seed(Profile(2,"Arjun"))
            val points=Rhythm.sample(today,2)
            for((index,name) in listOf("Veluna","Taviron","Lumiva").withIndex()){
                val minute=listOf(480,840,1200)[index]
                val id=save(Medicine(name=name,strength="10 mg",dosage="1 tablet",type="Tablet",instructions="After food",notes="Fictional sample",photo="",stock=listOf(9000L,2000L,14000L)[index],threshold=2000,consumption=1000,tracking=true,start=today,end=today+13),listOf(MedicineSchedule(medicineId=0,time=minute,frequency="Once daily",weekdays=0,interval=1,anchor=wall(today,minute))),null)
                val schedule=dao.schedules().first().first{it.medicineId==id}
                dao.disable(id)
                dao.insert(schedule.copy(id=0))
                dao.generate(points.filter{it.band==index}.map{
                    val at=wall(it.day,minute)
                    DoseOccurrence(medicineId=id,scheduleId=schedule.id,scheduled=at,actual=if(it.gap)null else at,status=if(it.gap)Status.Missed else Status.Taken,label=name,cost=1000,localDay=it.day)
                })
            }
            put(Entry(profileId=1,kind="Batch",title="Veluna",day=today+4).with("Strength","10 mg").with("Quantity","9").with("Unit","tablets").with("Alert days","7"))
        }
        store.set("Owner","1");store.set("Ready","true")
    }
}

@Composable fun Transparency(vm:Model,s:State,go:(String)->Unit){
    val c=LocalContext.current
    val access=dev.meditime.alarms.access(c)
    var reset by remember{mutableStateOf(false)}
    Page {
        Title("Privacy & AI")
        Heading("Offline by design")
        Hint("Bundled ML Kit reads printed text here. Review every field before saving. No cloud provider or Internet permission.")
        Hint("Reviewed pages use encrypted private files. Reminder records use local Room storage. Exports leave the app.")
        Heading("Reminder model")
        Hint("Eligible records · "+Rhythm.history(s.data.doses,s.now,ZoneId.systemDefault()).size)
        Hint("Trained in memory when Insights opens. Each profile is separate. A missing log does not prove a missed dose.")
        Hint("Notifications · "+access.notifications+"   Exact alarms · "+access.exact)
        Link("Alarm diagnostics"){go("Diagnostics")}
        Link("Privacy and data"){go("Privacy")}
        Link("Companion mode"){go("companion")}
        Link("Family recordings"){go("list/Voice")}
        if(BuildConfig.JUDGE){
            Action("Reset demo"){reset=true}
            if(reset)Confirm("Replace demo records?","This clears all records in this demo and creates fictional schedules.",{reset=false}){vm.populate()}
        }
    }
}
