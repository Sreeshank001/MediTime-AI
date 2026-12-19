package dev.meditime
import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.meditime.family.*
import dev.meditime.data.entities.*
import dev.meditime.data.repository.*
import dev.meditime.data.database.*
import dev.meditime.domain.usecases.*
import dev.meditime.settings.PreferencesStore
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import java.time.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],application=Application::class)
class V2IntegrationTest {
    private val c=ApplicationProvider.getApplicationContext<Application>()
    private val db=Room.inMemoryDatabaseBuilder(c,MedicineDb::class.java).allowMainThreadQueries().build()
    private val repo=Medicines(db)
    private val dao=repo.dao
    private val m=Medicine(1,"Fixture","","0.5 unit","Other","","","",5000,500,500,true,20000,20005,created=1)
    private val plan=MedicineSchedule(1,1,480,"Every N days",0,2,0)
    @Before fun setup(){runBlocking {repo.ensureMe();dao.insert(m);dao.insert(plan)}}
    @After fun close(){db.close()}
    @Test fun prescriptionLinkRejectsStaleOrForeignSources(){runBlocking {
        val doc=dao.entry(repo.put(Entry(profileId=1,kind="Document",title="Fixture",day=20000)))!!
        val newMed=m.copy(id=0)
        val id=repo.savePrescription(newMed,listOf(plan),doc)
        assertEquals(setOf(id),dao.entry(doc.id)!!.ids("Medicine IDs"))
        assertTrue(runCatching { repo.savePrescription(newMed,listOf(plan),doc) }.isFailure)
        val other=dao.seed(Profile(name="Other"))
        assertTrue(runCatching { repo.savePrescription(newMed.copy(profileId=other),listOf(plan),dao.entry(doc.id)!!) }.isFailure)
        assertEquals(2,dao.medicines().first().size)
    }}
    @Test fun profilesAndGroupIsolation(){runBlocking {
        val owner=dao.seed(Profile(name="Other"))
        dao.insert(m.copy(id=2,profileId=owner))
        dao.insert(plan.copy(id=2,medicineId=2))
        val a=DoseOccurrence(1,1,1,100,status=Status.Ringing,label="A",cost=500,localDay=0,ringStart=100)
        val b=a.copy(id=2,medicineId=2,scheduleId=2)
        dao.generate(listOf(a,b))
        assertTrue(runCatching {repo.confirmGroup(1,listOf(a,b))}.isFailure)
        assertEquals(2,dao.pending().size)
        repo.confirmGroup(1,listOf(a))
        assertEquals(4500L,dao.medicine(1)!!.stock)
        assertEquals(5000L,dao.medicine(2)!!.stock)
        assertEquals(listOf(b),repo.flow.first().owned(owner).doses)
        repo.retire(dao.profile(owner)!!,true)
        assertNull(dao.medicine(2))
        assertNotNull(dao.medicine(1))
    }}
    @Test fun tripPacking(){runBlocking {
        val trip=Entry(profileId=1,kind="Trip",title="Trip",day=20000,minute=0)
            .with("Profiles","1").with("Home zone","UTC").with("Destination zone","UTC")
            .with("Return date",20007L.iso()).with("Return time","00:00").with("Extra days","2")
        val packed=packing(repo.flow.first(),trip).single()
        assertEquals(3,packed.home.size)
        assertEquals(1500L,packed.need)
    }}
    @Test fun remindersAndExpiry(){
        val visit=Entry(profileId=1,kind="Appointment",title="Clinic",day=20000)
            .with("Reminders","60,0,60").with("Repeat days","7")
        val start=wall(20000,0)
        assertEquals(4,visit.events(start,start+8*DAY).size)
        assertTrue(visit.copy(status="Cancelled").events(start,start+8*DAY).isEmpty())
        val batch=visit.copy(kind="Batch").with("Quantity","1.5").with("Alert days","7")
        assertEquals("Expired",batch.expiry(20001))
        assertEquals("Expiring soon",batch.expiry(19993))
        assertEquals("Within recorded period",batch.expiry(19990))
    }
    @Test fun restoresAndRollsBackPartialFailure(){runBlocking {
        val store=PreferencesStore(c)
        val key=javax.crypto.spec.SecretKeySpec(randomBytes(32),"AES")
        val first=validate(c,snapshot(c,repo,store))
        dao.update(m.copy(stock=555))
        store.set("Grace","120")
        val failed=runCatching { restore(c,repo,store,first,key){error("Injected transaction abort")} }
        assertTrue(failed.isFailure)
        assertEquals(555L,dao.medicine(1)!!.stock)
        assertEquals("120",store.flow.first().get("Grace"))
        restore(c,repo,store,first,key)
        assertEquals(m.stock,dao.medicine(1)!!.stock)
        val previous=validate(c,unseal(key,recoveryFile(c).readFully()))
        val intact=recoveryFile(c).readFully()
        assertTrue(runCatching {restore(c,repo,store,previous,key){error("Abort recovery")}}.isFailure)
        assertArrayEquals(intact,recoveryFile(c).readFully())
        restore(c,repo,store,previous,key)
        assertEquals(555L,dao.medicine(1)!!.stock)
        assertEquals("120",store.flow.first().get("Grace"))
    }}
    @Test fun relationalBackup(){runBlocking {
        val store=PreferencesStore(c)
        val payload=snapshot(c,repo,store)
        val summary=validate(c,payload)
        assertTrue("Medicine · 1" in summary.summary)
        val legacy=org.json.JSONObject(String(payload))
        val schedule=legacy.getJSONArray("MedicineSchedule").getJSONObject(0)
        schedule.put("interval",0)
        assertTrue(runCatching {validate(c,legacy.toString().toByteArray())}.isFailure)
        schedule.put("frequency","Once daily")
        validate(c,legacy.toString().toByteArray())
        val tampered=org.json.JSONObject(String(payload))
        tampered.getJSONArray("Medicine").getJSONObject(0).put("profileId",45)
        assertTrue(runCatching { validate(c,tampered.toString().toByteArray()) }.isFailure)
        assertEquals(5000L,dao.medicine(1)!!.stock)
    }}
    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) fun offlineLabelsAndPagination(){
        val raw=PREFIX+java.util.UUID.randomUUID()
        assertEquals(raw,decode(qr(raw)))
        val pages=paginate(List(85){"Long line ".repeat(15)+" हिन्दी తెలుగు"})
        assertTrue(pages.size>1)
        assertTrue(pages.flatten().all {it.y in 38f..790f})
        assertEquals(85,pages.flatten().count {it.label.contains("తెలుగు")})
    }
}