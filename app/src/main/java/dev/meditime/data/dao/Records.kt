package dev.meditime.data.dao

import androidx.room.*
import dev.meditime.data.entities.*
import kotlinx.coroutines.flow.Flow

@Dao
interface Records {
    @Insert(onConflict=OnConflictStrategy.IGNORE) suspend fun seed(profile:Profile):Long
    @Query("SELECT * FROM Profile ORDER BY id") fun profiles():Flow<List<Profile>>
    @Query("SELECT * FROM Profile WHERE id=:id") suspend fun profile(id:Long):Profile?
    @Update suspend fun update(profile:Profile)
    @Query("DELETE FROM Profile WHERE id=:id") suspend fun deleteProfile(id:Long)
    @Query("DELETE FROM Medicine WHERE profileId=:id") suspend fun deleteMedicines(id:Long)
    @Query("DELETE FROM Profile") suspend fun clearFamily()
    @Query("SELECT * FROM Entry ORDER BY day DESC,minute DESC,id DESC") fun entries():Flow<List<Entry>>
    @Query("SELECT * FROM Entry WHERE id=:id") suspend fun entry(id:Long):Entry?
    @Insert suspend fun insert(e:Entry):Long
    @Update suspend fun update(e:Entry)
    @Delete suspend fun remove(e:Entry)
    @Query("SELECT * FROM Medicine ORDER BY name COLLATE NOCASE") fun medicines(): Flow<List<Medicine>>
    @Query("SELECT * FROM MedicineSchedule WHERE enabled=1 ORDER BY time") fun schedules(): Flow<List<MedicineSchedule>>
    @Query("SELECT * FROM DoseOccurrence ORDER BY scheduled") fun doses(): Flow<List<DoseOccurrence>>
    @Query("SELECT * FROM StockTransaction ORDER BY id DESC") fun stock(): Flow<List<StockTransaction>>
    @Query("SELECT * FROM Medicine WHERE id=:id") suspend fun medicine(id: Long): Medicine?
    @Query("SELECT * FROM DoseOccurrence WHERE id=:id") suspend fun dose(id: Long): DoseOccurrence?
    @Query("SELECT * FROM DoseOccurrence WHERE status IN ('Upcoming','Snoozed','Ringing') ORDER BY scheduled") suspend fun pending(): List<DoseOccurrence>
    @Query("SELECT MAX(scheduled) FROM DoseOccurrence WHERE scheduleId=:id") suspend fun last(id: Long): Long?
    @Query("SELECT localDay FROM DoseOccurrence WHERE scheduleId=:id AND localDay>=:day") suspend fun days(id: Long,day: Long): List<Long>
    @Insert suspend fun insert(m: Medicine): Long
    @Update suspend fun update(m: Medicine)
    @Insert suspend fun insert(s: MedicineSchedule): Long
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun generate(rows: List<DoseOccurrence>)
    @Update suspend fun update(d: DoseOccurrence)
    @Insert suspend fun log(t: StockTransaction)
    @Query("UPDATE MedicineSchedule SET enabled=0 WHERE medicineId=:id") suspend fun disable(id: Long)
    @Query("DELETE FROM DoseOccurrence WHERE id=:id") suspend fun remove(id: Long)
    @Query("DELETE FROM Medicine") suspend fun wipe()
}
