package dev.meditime.data.entities

import androidx.room.*

@Entity
data class Medicine(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String, val strength: String, val dosage: String, val type: String,
    val instructions: String, val notes: String, val photo: String,
    val stock: Long, val threshold: Long, val consumption: Long, val tracking: Boolean,
    val start: Long, val end: Long?, val active: Boolean = true,
    val archived: Boolean = false, val deleted: Boolean = false,
    val created: Long = System.currentTimeMillis(), val updated: Long = created,
    @ColumnInfo(defaultValue="1") val profileId: Long=1,
    @ColumnInfo(defaultValue="''") val token: String=""
)

@Entity(indices = [Index("medicineId")], foreignKeys = [
    ForeignKey(entity = Medicine::class, parentColumns = ["id"], childColumns = ["medicineId"], onDelete = ForeignKey.CASCADE)])
data class MedicineSchedule(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val medicineId: Long, val time: Int, val frequency: String,
    val weekdays: Int, val interval: Int, val anchor: Long,
    val enabled: Boolean = true, val scheduleType: String = if (frequency == "Hourly") "Elapsed" else "Local"
)

enum class Status { Upcoming, Ringing, Snoozed, Taken, Skipped, Missed }

@Entity(indices = [Index("medicineId"), Index("status","scheduled"), Index("scheduleId","localDay"), Index("scheduleId","scheduled",unique = true)],
    foreignKeys = [
        ForeignKey(entity = Medicine::class, parentColumns = ["id"], childColumns = ["medicineId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = MedicineSchedule::class, parentColumns = ["id"], childColumns = ["scheduleId"], onDelete = ForeignKey.CASCADE)])
data class DoseOccurrence(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val medicineId: Long, val scheduleId: Long, val scheduled: Long,
    val actual: Long? = null, val status: Status = Status.Upcoming,
    val snoozes: Int = 0, val next: Long? = null, val notes: String = "",
    val deducted: Long = 0, val repeats: Int = 0, val ringStart: Long? = null,
    val label: String, val cost: Long, val localDay: Long
)

@Entity(indices = [Index("medicineId")], foreignKeys = [
    ForeignKey(entity = Medicine::class, parentColumns = ["id"], childColumns = ["medicineId"], onDelete = ForeignKey.CASCADE)])
data class StockTransaction(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val medicineId: Long, val change: Long, val reason: String, val timestamp: Long = System.currentTimeMillis()
)


@Entity
data class Profile(@PrimaryKey(autoGenerate=true) val id:Long=0, val name:String,
    val info:String="{}", val archived:Boolean=false, val created:Long=System.currentTimeMillis())

@Entity(indices=[Index("profileId","kind","day")],foreignKeys=[
    ForeignKey(entity=Profile::class,parentColumns=["id"],childColumns=["profileId"],onDelete=ForeignKey.CASCADE)])
data class Entry(@PrimaryKey(autoGenerate=true) val id:Long=0,val profileId:Long,
    val kind:String,val title:String,val day:Long,val minute:Int=540,
    val info:String="{}",val status:String="",val revision:Long=0)

fun String.field(key:String):String = runCatching { org.json.JSONObject(this).optString(key) }.getOrDefault("")
operator fun Entry.get(key:String)=info.field(key)
operator fun Profile.get(key:String)=info.field(key)
fun Entry.with(key:String,value:String)=copy(info=org.json.JSONObject(info).put(key,value).toString())

