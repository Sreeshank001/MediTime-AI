package dev.meditime

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.meditime.data.database.MedicineDb
import dev.meditime.data.entities.*
import dev.meditime.data.repository.Medicines
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],application=Application::class)
class MigrationTest {
    @Test fun preservesV1()=upgrade(1)
    @Test fun preservesV2()=upgrade(2)
    private fun upgrade(version:Int) {
        val c=ApplicationProvider.getApplicationContext<Application>()
        val file=c.getDatabasePath("fixture-$version")
        file.parentFile?.mkdirs()
        val json=javaClass.getResourceAsStream("/dev.meditime.data.database.MedicineDb/$version.json")!!.bufferedReader().use {it.readText()}
        SQLiteDatabase.openOrCreateDatabase(file,null).use { old ->
            val tables=JSONObject(json).getJSONObject("database").getJSONArray("entities")
            for(i in 0 until tables.length()) {
                val obj=tables.getJSONObject(i)
                fun create(o:JSONObject) = old.execSQL(o.getString("createSql").replace("\${TABLE_NAME}",obj.getString("tableName")))
                create(obj)
                val indices=obj.optJSONArray("indices") ?: continue
                for(j in 0 until indices.length()) create(indices.getJSONObject(j))
            }
            old.execSQL("INSERT INTO Medicine VALUES(7,'Fixture','s','unit','Tablet','','','photo.jpg',3250,1000,250,1,1,NULL,1,0,0,1,2)")
            old.execSQL("INSERT INTO MedicineSchedule VALUES(8,7,480,'Once daily',0,1,0,1,'Local')")
            old.execSQL("INSERT INTO DoseOccurrence VALUES(9,7,8,500,NULL,'Snoozed',1,800,'',0,0,NULL,'fixture',250,1)")
            old.execSQL("INSERT INTO DoseOccurrence VALUES(10,7,8,100,120,'Taken',0,NULL,'',250,0,NULL,'fixture',250,0)")
            old.execSQL("INSERT INTO StockTransaction VALUES(11,7,-250,'Dose',120)")
            old.version=version
        }
        val db=Room.databaseBuilder(c,MedicineDb::class.java,file.name).allowMainThreadQueries().build()
        try { runBlocking {
            val dao=db.records()
            assertEquals("Me",dao.profile(1)!!.name)
            val m=dao.medicine(7)!!
            assertEquals(1L,m.profileId)
            assertEquals(3250L,m.stock)
            assertEquals("photo.jpg",m.photo)
            assertEquals(800L,dao.dose(9)!!.next)
            assertEquals(120L,dao.dose(10)!!.actual)
            assertEquals(-250L,dao.stock().first().single().change)
            val repo=Medicines(db)
            val second=dao.seed(Profile(name="Other"))
            assertTrue(repo.flow.first().owned(second).doses.isEmpty())
            assertEquals(2,repo.flow.first().owned(1).doses.size)
            runCatching {repo.atomic {dao.wipe(); error("abort")}}
            assertNotNull(dao.medicine(7))
        } } finally {db.close()}
    }
}