package dev.meditime

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.meditime.data.database.MedicineDb
import dev.meditime.data.entities.*
import dev.meditime.data.repository.Medicines
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.*
import org.junit.Assert.*

class RecordsTest {
    private val db=Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(),MedicineDb::class.java).build()
    private val repo=Medicines(db)
    private val dao=db.records()
    private val m=Medicine(1,"Test","","1 unit","Other","","","",3000,500,1250,true,1,null)
    private val plan=MedicineSchedule(1,1,60,"Once daily",0,1,0)
    private val dose=DoseOccurrence(1,1,1,100,label="Test",cost=1250,localDay=1)
    @Before fun setup() { runBlocking {
        dao.insert(m); dao.insert(plan); dao.generate(listOf(dose,dose.copy(id=2)))
    } }
    @After fun close()=db.close()
    @Test fun uniqueAndAtomic() { runBlocking {
        assertEquals(1,dao.pending().size)
        coroutineScope { repeat(5){ launch {repo.act(dose,Status.Taken)} } }
        assertEquals(1750L,dao.medicine(1)!!.stock)
        assertEquals(1,dao.stock().first().size)
        repo.act(dao.dose(1)!!,Status.Skipped,correction=true)
        assertEquals(3000L,dao.medicine(1)!!.stock)
    } }
    @Test fun editKeepsHistory() { runBlocking {
        repo.act(dose,Status.Skipped)
        dao.generate(listOf(dose.copy(id=3,scheduled=System.currentTimeMillis()+600000)))
        repo.save(m.copy(name="Changed"),listOf(plan),m.stock)
        assertEquals(Status.Skipped,dao.dose(1)!!.status)
        assertNull(dao.dose(3))
    } }
    @Test fun deleteAndWipe() { runBlocking {
        repo.manage(1,"Delete")
        assertTrue(dao.pending().isEmpty())
        assertTrue(dao.medicine(1)!!.deleted)
        dao.wipe()
        assertTrue(dao.doses().first().isEmpty())
    } }
    @Test fun snoozeResistsDuplicate() { runBlocking {
        repeat(2) {repo.act(dose,Status.Snoozed,minutes=10)}
        assertEquals(1,dao.dose(1)!!.snoozes)
        assertEquals(3000L,dao.medicine(1)!!.stock)
    } }
}
