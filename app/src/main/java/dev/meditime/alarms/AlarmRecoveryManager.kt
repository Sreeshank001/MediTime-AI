package dev.meditime.alarms

import android.content.*
import android.app.NotificationManager
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.meditime.data.entities.*
import dev.meditime.data.repository.Medicines
import dev.meditime.domain.usecases.*
import dev.meditime.notifications.AlarmNotificationManager
import dev.meditime.services.MedicineAlarmService
import dev.meditime.settings.*
import dev.meditime.family.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.*
import javax.inject.*

fun DoseOccurrence.wake(p: Options): Long {
    val started = ringStart ?: return due
    return minOf(deadline(p.grace), when {
        repeats < p.repeats -> started + maxOf(p.duration*1000L,p.interval*MINUTE)
        else -> deadline(p.grace)
    })
}

@Singleton class AlarmRecoveryManager @Inject constructor(
    @ApplicationContext private val c: Context, private val repo: Medicines,
    private val settings: PreferencesStore, private val scheduler: MedicineAlarmScheduler,
    private val alerts: AlarmNotificationManager
) {
    private val gate = Mutex()
    suspend fun test() = settings.set("Test",(System.currentTimeMillis()+30000).toString())
    suspend fun clear() {
        scheduler.replace(emptyMap())
        c.getSystemService(NotificationManager::class.java)!!.cancelAll()
        c.filesDir.listFiles()?.filter { f->listOf("photo","vault-","voice-").any {f.name.startsWith(it)} }?.forEach { it.delete() }
        recoveryFile(c).delete()
        pendingRecovery(c).delete()
        java.io.File(c.cacheDir,"out").listFiles()?.forEach {it.delete()}
    }
    suspend fun sync(zoneChanged: Boolean=false, allowService: Boolean=true,
        change: suspend Medicines.()->Unit = {}) = withContext(Dispatchers.IO) {
        gate.withLock {
            repo.ensureMe()
            repo.change()
            val now = System.currentTimeMillis()
            val p = settings.flow.first()
            alerts.language=p.get("Interface","English")
            val zone=p.get("Fixed zone").ifBlank {java.time.ZoneId.systemDefault().id}
            val rebuild=zoneChanged || p.get("Zone",zone)!=zone
            val dao = repo.dao
            val owners=dao.profiles().first().filterNot {it.archived}.map {it.id}.toSet()
            val meds = dao.medicines().first().filter { it.profileId in owners }.associateBy { it.id }
            val plans = dao.schedules().first()
            val pending = repo.atomic {
                if(rebuild) {
                    val local = plans.filter { it.scheduleType=="Local" }.map { it.id }.toSet()
                    dao.pending().filter { it.status==Status.Upcoming }.forEach {
                        if(it.scheduleId in local && it.scheduled>now) dao.remove(it.id)
                        else if(it.scheduleId !in local) dao.update(it.copy(localDay=it.scheduled.date().toEpochDay()))
                    }
                }
                for(plan in plans) {
                    val m = meds[plan.medicineId] ?: continue
                    if(!m.active) continue
                    val last = dao.last(plan.id)
                    val localRebuild=rebuild && plan.scheduleType=="Local"
                    if(!localRebuild && last!=null && last>now+8*DAY) continue
                    val from = if(localRebuild) now else maxOf(m.updated,last?.plus(1) ?: m.updated)
                    val days = if(localRebuild) dao.days(plan.id,now.date().toEpochDay()).toSet() else emptySet()
                    val basis=if(plan.scheduleType=="Local") java.time.ZoneId.of(zone) else java.time.ZoneId.systemDefault()
                    dao.generate(generate(m,plan,from,now,basis).map {it.copy(localDay=it.scheduled.date().toEpochDay())}.filterNot { it.localDay in days })
                }
                dao.pending().forEach { d ->
                    when {
                        now>=d.deadline(p.grace) -> dao.update(d.copy(status=Status.Missed,next=null,ringStart=null))
                        d.status!=Status.Ringing && now>=d.due -> dao.update(d.copy(status=Status.Ringing,ringStart=now))
                        d.status==Status.Ringing && now>=d.wake(p) -> dao.update(d.copy(repeats=d.repeats+1,ringStart=now))
                    }
                }
                dao.pending().filter { it.medicineId in meds }
            }
            val test = p.get("Test").toLongOrNull()
            val testing = test!=null && now>=test && now<test+p.duration*1000L
            val ringing = pending.filter { it.status==Status.Ringing }
            val audible = ringing.filter { now<it.ringStart!!+p.duration*1000L }
            val intent = Intent(c,MedicineAlarmService::class.java)
            if(audible.isNotEmpty() || testing) {
                val started = allowService && runCatching { c.startForegroundService(intent)!=null }.getOrDefault(false)
                if(!started) runCatching {alerts.fallback()}
            } else {
                runCatching {c.stopService(intent)}
                runCatching {if(ringing.isEmpty()) alerts.dismiss() else alerts.pending()}
            }
            val times = pending.sortedBy { it.wake(p) }.take(96).associate { it.id to it.wake(p) }.toMutableMap()
            if(test!=null && test>now) times[0]=test
            if(testing) times[0]=test!!+p.duration*1000L
            // A separate token cannot collide with positive Room occurrence IDs or the test token.
            val checked=p.get("EventsChecked").toLongOrNull()?.coerceIn(now-DAY,now) ?: now
            val entries=dao.entries().first().filter {it.profileId in owners}
            val events=entries.flatMap {e -> runCatching {e.events(checked+1,now+370*DAY)}.getOrDefault(emptyList()).map { it to e }}
            val notice=events.filter {it.first<=now}
            val nextEvent=events.filter {it.first>now}.minOfOrNull {it.first}
            if(nextEvent!=null) times[-2]=nextEvent
            else if(entries.any {it.kind in listOf("Appointment","Reading","Batch","Course","Refill")}) times[-2]=now+DAY
            val scheduled=runCatching {scheduler.replace(times)}.getOrDefault(false)
            if(!scheduled) runCatching {alerts.failure()} else runCatching {alerts.repaired()}
            runCatching {
                if(notice.isNotEmpty()) alerts.calendar(notice.map {it.second.eventKind()}.distinct().joinToString())
                if(entries.isNotEmpty()) settings.set("EventsChecked",now.toString())
            }
            runCatching {alerts.stock(meds.values)}
            runCatching {
                if(p.get("Zone")!=zone) settings.set("Zone",zone)
                if(!scheduled) settings.set("Last schedule error",now.toString())
                if(p.flag("Schedule warning")!= !scheduled) settings.set("Schedule warning",(!scheduled).toString())
            }
            runCatching {dev.meditime.family.renderWidgets(c,repo,p)}
            scheduled
        }
    }
}
