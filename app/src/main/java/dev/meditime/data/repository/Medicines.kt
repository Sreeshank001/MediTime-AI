package dev.meditime.data.repository

import androidx.room.withTransaction
import dev.meditime.data.database.MedicineDb
import dev.meditime.data.entities.*
import dev.meditime.domain.usecases.*
import javax.inject.*
import kotlinx.coroutines.flow.*

data class Snapshot(val meds: List<Medicine>, val schedules: List<MedicineSchedule>,
    val doses: List<DoseOccurrence>, val transactions: List<StockTransaction>,val profiles:List<Profile> = emptyList(), val entries:List<Entry> = emptyList()) {
    fun owned(id:Long):Snapshot {
        val mine=meds.filter { it.profileId==id }
        val ids=mine.map { it.id }.toSet()
        return copy(meds=mine,schedules=schedules.filter {it.medicineId in ids}, doses=doses.filter {it.medicineId in ids},
            transactions=transactions.filter {it.medicineId in ids},entries=entries.filter { it.profileId==id })
    }
}

@Singleton class Medicines @Inject constructor(val db: MedicineDb) {
    val duplicate=MutableSharedFlow<Long>(extraBufferCapacity=8)
    val dao = db.records()
    private val core=combine(dao.medicines(),dao.schedules(),dao.doses(),dao.stock()) { m,s,d,t -> Snapshot(m,s,d,t) }
    val flow=combine(core,dao.profiles(),dao.entries()) { data,p,e -> data.copy(profiles=p,entries=e) }
        .onStart { ensureMe() }
    suspend fun ensureMe() { if(dao.profile(1)==null) dao.seed(Profile(1,"Me")) }
    suspend fun put(e:Entry):Long = atomic {
        check(dao.profile(e.profileId)?.archived==false)
        if(e.id==0L) dao.insert(e) else {
            val old=checkNotNull(dao.entry(e.id))
            check(old.kind==e.kind && old.profileId==e.profileId && old.revision==e.revision)
            dao.update(e.copy(revision=e.revision+1))
            e.id
        }
    }
    suspend fun retire(p:Profile,delete:Boolean)=atomic {
        check(p.id!=1L && dao.profile(p.id)==p)
        if(delete) { dao.deleteMedicines(p.id); dao.deleteProfile(p.id) }
        else {
            val now=System.currentTimeMillis()
            dao.medicines().first().filter { it.profileId==p.id }.forEach {
                if(!p.archived) invalidate(it.id,now)
                dao.update(it.copy(updated=now))
            }
            dao.update(p.copy(archived=!p.archived))
        }
    }
    suspend fun <T> atomic(block: suspend () -> T) = db.withTransaction { block() }

    suspend fun save(m: Medicine, times: List<MedicineSchedule>, originalStock: Long?) = atomic {
        val now = System.currentTimeMillis()
        ensureMe()
        check(dao.profile(m.profileId)?.archived==false)
        val old = dao.medicine(m.id)
        if (m.id != 0L) {
            check(old != null && !old.deleted && old.profileId==m.profileId && old.stock == originalStock && old.updated == m.updated)
            dao.pending().filter { it.medicineId==m.id && it.scheduled>now && it.status==Status.Upcoming }
                .forEach { dao.remove(it.id) }
            dao.disable(m.id)
            dao.update(m.copy(updated = now))
        }
        val id = old?.id ?: dao.insert(m.copy(token=java.util.UUID.randomUUID().toString()))
        val delta = m.stock - (old?.stock ?: 0)
        if (delta != 0L) dao.log(StockTransaction(medicineId=id, change=delta, reason="Inventory"))
        times.forEach { dao.insert(it.copy(id=0, medicineId=id)) }
        id
    }

    private suspend fun invalidate(id: Long, now: Long) {
        dao.pending().filter { it.medicineId == id }.forEach {
            if (it.scheduled > now) dao.remove(it.id)
            else dao.update(it.copy(status=Status.Skipped, notes="Schedule changed", next=null, ringStart=null))
        }
    }

    suspend fun manage(id: Long, action: String) = atomic {
        val m = checkNotNull(dao.medicine(id))
        check(!m.deleted)
        val now = System.currentTimeMillis()
        if (action != "Resume") invalidate(id, now)
        dao.update(m.copy(active=action=="Resume", archived=action=="Archive",
            deleted=action=="Delete", updated=now))
        if (action == "Delete") dao.disable(id)
    }

    suspend fun inventory(id: Long, amount: Long, refill: Boolean, expected: Long) = atomic {
        val m = checkNotNull(dao.medicine(id))
        check(m.stock == expected && !m.deleted && amount >= 0)
        val value = if (refill) Math.addExact(m.stock, amount) else amount
        check(value <= 999999999999L)
        dao.update(m.copy(stock=value))
        dao.log(StockTransaction(medicineId=id, change=value-m.stock, reason=if(refill) "Refill" else "Correction"))
    }

    suspend fun act(expected: DoseOccurrence, status: Status, note: String="", minutes: Int=0, correction: Boolean=false) = atomic {
        val d = dao.dose(expected.id) ?: return@atomic
        if(d.status==Status.Taken && !correction) {duplicate.tryEmit(d.actual ?: 0);return@atomic}
        if (d != expected || status == d.status && status != Status.Snoozed || !d.open && !correction) return@atomic
        val now = System.currentTimeMillis()
        val m = checkNotNull(dao.medicine(d.medicineId))
        if (status == Status.Snoozed) {
            check(d.open && minutes in 1..1440)
            dao.update(d.snooze(now, minutes))
        } else {
            check(status in listOf(Status.Taken, Status.Skipped, Status.Missed))
            val taken = status == Status.Taken
            val used = if (taken) deduction(m.stock,d.cost) else 0
            val change = d.deducted - used
            if (change != 0L) {
                dao.update(m.copy(stock=m.stock+change))
                dao.log(StockTransaction(medicineId=m.id,change=change,reason="Dose #"+d.id+" · "+status))
            }
            dao.update(d.copy(status=status, actual=if(taken) now else null, deducted=used,
                notes=note, next=null, ringStart=null))
        }
    }
}


