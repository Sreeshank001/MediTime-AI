package dev.meditime

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.meditime.alarms.*
import dev.meditime.data.database.MedicineDb
import dev.meditime.data.entities.*
import dev.meditime.data.repository.Medicines
import dev.meditime.domain.usecases.*
import dev.meditime.notifications.AlarmNotificationManager
import dev.meditime.settings.PreferencesStore
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],application=Application::class)
class RecoveryTest {
    private val app=ApplicationProvider.getApplicationContext<Application>()
    private val db=Room.inMemoryDatabaseBuilder(app,MedicineDb::class.java).allowMainThreadQueries().build()
    private val repo=Medicines(db)
    private val dao=repo.dao
    private val scheduler=MedicineAlarmScheduler(app)
    private val engine=AlarmRecoveryManager(app,repo,PreferencesStore(app),scheduler,AlarmNotificationManager(app))
    private val now=System.currentTimeMillis()
    private val today=now.date().toEpochDay()
    private val m=Medicine(1,"Test","","1 unit","Other","","","",3000,500,1250,true,today,null)
    private val plan=MedicineSchedule(1,1,1439,"Once daily",0,1,0)
    private val dose=DoseOccurrence(1,1,1,now-1000,label="Test",cost=1250,localDay=today)
    @Before fun setup() { runBlocking { dao.insert(m);dao.insert(plan);dao.generate(listOf(dose)) } }
    @After fun cleanup() { db.close() }
    @Test fun duplicateDoesNotDoubleCharge() { runBlocking {
        coroutineScope { repeat(4) { launch(Dispatchers.IO) { repo.act(dose,Status.Taken) } } }
        assertEquals(1750L,dao.medicine(1)!!.stock)
        assertEquals(1,dao.stock().first().size)
        repo.act(dao.dose(1)!!,Status.Skipped,correction=true)
        assertEquals(3000L,dao.medicine(1)!!.stock)
    } }
    @Test fun westwardRebuildRespectsCompletedLocalDay() { runBlocking {
        repo.act(dose,Status.Taken)
        engine.sync(zoneChanged=true,allowService=false)
        assertEquals(1,dao.doses().first().count { it.localDay==today })
        assertTrue(dao.pending().isNotEmpty())
    } }
    @Test fun editPreservesSnooze() { runBlocking {
        repo.act(dose,Status.Snoozed,minutes=5)
        dao.generate(listOf(dose.copy(id=2,scheduled=now+600000)))
        repo.save(m.copy(name="Changed"),listOf(plan),m.stock)
        assertNull(dao.dose(2))
        assertEquals(Status.Snoozed,dao.dose(1)!!.status)
    } }
    @Test fun deleteCancelsReminders() { runBlocking {
        repo.manage(1,"Delete")
        engine.sync(allowService=false)
        assertTrue(dao.pending().isEmpty())
        assertTrue(dao.medicine(1)!!.deleted)
    } }
    @Test fun replacingSelectedDaysRemovesPreviousFutureAlarms() { runBlocking {
        repo.act(dose,Status.Taken)
        val first=dao.medicine(1)!!
        val weekly=plan.copy(frequency="Weekdays",weekdays=21,time=480)
        engine.sync(allowService=false) {
            save(first.copy(start=today+1),listOf(weekly,weekly.copy(time=1200)),first.stock)
        }
        val before=dao.pending()
        assertTrue(before.isNotEmpty())
        assertTrue(before.all { 21.includesDay(it.scheduled.date().dayOfWeek) })
        val firstWeek=before.filter { it.localDay<=today+7 }
        assertEquals(6,firstWeek.size)
        assertTrue(firstWeek.groupBy { it.localDay }.values.all { it.size==2 })
        val edited=dao.medicine(1)!!
        engine.sync(allowService=false) {
            save(edited,listOf(weekly.copy(weekdays=96)),edited.stock)
        }
        val after=dao.pending()
        assertTrue(after.isNotEmpty())
        assertTrue(after.all { 96.includesDay(it.scheduled.date().dayOfWeek) })
        assertTrue(after.none { item -> before.any { it.id==item.id } })
        assertEquals(Status.Taken,dao.dose(1)!!.status)
    } }
    @Test fun snoozeAndRepair() { runBlocking {
        engine.sync(allowService=false)
        val ringing=dao.dose(1)!!
        assertEquals(Status.Ringing,ringing.status)
        engine.sync(allowService=false) { act(ringing,Status.Snoozed,minutes=10) }
        engine.sync(allowService=false)
        assertEquals(Status.Snoozed,dao.dose(1)!!.status)
        assertEquals(3000L,dao.medicine(1)!!.stock)
    } }
    @Test fun overdueIsMissed() { runBlocking {
        dao.update(dose.copy(scheduled=now-2*60*MINUTE))
        engine.sync(allowService=false)
        assertEquals(Status.Missed,dao.dose(1)!!.status)
    } }
}
