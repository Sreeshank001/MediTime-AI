package dev.meditime.family

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.meditime.data.entities.*
import dev.meditime.data.repository.*
import dev.meditime.domain.usecases.*
import dev.meditime.ui.Model
import dev.meditime.ui.State
import dev.meditime.ui.components.*
import dev.meditime.ui.theme.*
import java.time.*
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.*
import org.json.JSONObject

import android.content.Context
import android.content.ContentValues
import android.util.Base64
import android.util.AtomicFile
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import dev.meditime.data.database.MedicineDb
import dev.meditime.settings.PreferencesStore
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import java.io.File
import java.util.UUID
import javax.crypto.spec.SecretKeySpec

private const val LIMIT=24000000
private val header="MED2.001".toByteArray()
private val tables=listOf("Profile","Medicine","MedicineSchedule","DoseOccurrence","StockTransaction","Entry")
fun encryptBackup(plain:ByteArray,password:String):ByteArray {
    require(plain.size<=LIMIT)
    val salt=randomBytes(16)
    return header+salt+seal(SecretKeySpec(derive(password,salt),"AES"),plain)
}
fun decryptBackup(file:ByteArray,password:String):ByteArray {
    require(file.size in 52..LIMIT+52 && file.copyOfRange(0,8).contentEquals(header))
    val key=SecretKeySpec(derive(password,file.copyOfRange(8,24)),"AES")
    return unseal(key,file.copyOfRange(24,file.size))
}
private fun allowed(key:String)=key !in setOf("Test","Zone","Asked","EventsChecked","Last schedule error","Schedule warning","Last playback","Tone") &&
    !key.startsWith("Visible") && !key.startsWith("Widget")
private fun JSONObject.rows(table:String)=getJSONArray(table).let {a->List(a.length()){a.getJSONObject(it)}}
private fun JSONObject.attachments(transform:(String,String)->String) {
    rows("Medicine").forEach { if(it.getString("photo")!="")it.put("photo",transform("photo",it.getString("photo"))) }
    (rows("Profile")+rows("Entry")).forEach {
        val info=JSONObject(it.getString("info"))
        if(info.optString("Photo").isNotEmpty())info.put("Photo",transform("photo",info.getString("Photo")))
        if(info.optString("Audio").isNotEmpty())info.put("Audio",transform("voice",info.getString("Audio")))
        if(info.optString("Files").isNotEmpty())info.put("Files",info.getString("Files").split(",").joinToString(","){id->transform("vault",id)})
        it.put("info",info.toString())
    }
}
suspend fun snapshot(c:Context,repo:Medicines,store:PreferencesStore):ByteArray {
    val payload=JSONObject().put("schema",3).put("created",System.currentTimeMillis())
        .put("settings",JSONObject(store.flow.first().values.filterKeys(::allowed)))
    var size=0L
    repo.atomic {
        val db=repo.db.openHelper.writableDatabase
        for(table in tables) {
            val array=JSONArray()
            db.query("SELECT * FROM $table").use { cur ->
                while(cur.moveToNext()) {
                    val row=JSONObject()
                    cur.columnNames.forEachIndexed { i,name->
                        row.put(name,when(cur.getType(i)){
                            android.database.Cursor.FIELD_TYPE_NULL->JSONObject.NULL;android.database.Cursor.FIELD_TYPE_INTEGER->cur.getLong(i);else->cur.getString(i)
                        } as Any)
                    }
                    size+=row.toString().length
                    require(size<=LIMIT)
                    array.put(row)
                }
            }
            payload.put(table,array)
        }
    }
    val files=JSONObject()
    val keys=mutableMapOf<Pair<String,String>,String>()
    payload.attachments {kind,id->
        keys.getOrPut(kind to id) {
            val f=when(kind) {
                "photo" -> File(id).also { require(it.canonicalFile.parentFile==c.filesDir.canonicalFile && it.name.startsWith("photo")) }
                "voice" -> voiceFile(c,id)
                else -> vaultFile(c,id)
            }
            require(f.length() in 1..20000032L && f.isFile)
            size+=f.length()*4/3
            require(size<=LIMIT)
            val raw=if(kind=="vault")readFile(c,id) else f.readBytes()
            val token=kind+"-"+UUID.randomUUID()
            files.put(token,Base64.encodeToString(raw,Base64.NO_WRAP))
            token
        }
    }
    return payload.put("files",files).toString().toByteArray().also {require(it.size<=LIMIT)}
}
private fun JSONObject.loadTables(db:SupportSQLiteDatabase) {
    require(getInt("schema")==3)
    for(table in tables.reversed()) db.execSQL("DELETE FROM $table")
    tables.forEach { table->
        val columns=db.query("SELECT * FROM $table LIMIT 0").use {it.columnNames.toSet()}
        val rows=rows(table)
        require(rows.size<=100000)
        for(row in rows) {
            require(row.keys().asSequence().toSet()==columns && row.getLong("id")>0)
            // Older editors retained hidden values when switching frequency.
            if(table=="MedicineSchedule" && row.getString("frequency") !in listOf("Hourly","Every N days")) {
                row.put("interval",1)
            }
            val values=ContentValues()
            columns.forEach {key->
                when(val v=row.get(key)) {
                    JSONObject.NULL -> values.putNull(key)
                    is String -> {require(v.length<=200000);values.put(key,v)}
                    is Number -> {require(v is Long || v is Int);values.put(key,v.toLong())}
                    else -> error("Invalid value")
                }
            }
            check(db.insert(table,android.database.sqlite.SQLiteDatabase.CONFLICT_ABORT,values)>0)
        }
        db.query("SELECT COUNT(*) FROM $table").use {check(it.moveToFirst() && it.getInt(0)==rows.size)}
    }
    val invalid=listOf(
        "SELECT id FROM Medicine WHERE updated NOT BETWEEN 0 AND 32503680000000 OR (end IS NOT NULL AND end NOT BETWEEN start AND 300000)",
        "SELECT id FROM DoseOccurrence WHERE scheduled NOT BETWEEN -13000000000000 AND 26000000000000 OR localDay NOT BETWEEN -150000 AND 300000 OR deducted<0 OR cost<0",
        "SELECT id FROM MedicineSchedule WHERE anchor NOT BETWEEN -13000000000000 AND 26000000000000 OR scheduleType NOT IN ('Elapsed','Local')","SELECT id FROM Entry WHERE day NOT BETWEEN -150000 AND 300000 OR minute NOT BETWEEN 0 AND 1439", "PRAGMA foreign_key_check","SELECT 1 WHERE NOT EXISTS(SELECT id FROM Profile WHERE id=1 AND archived=0)",
        "SELECT id FROM Medicine WHERE profileId NOT IN(SELECT id FROM Profile) OR stock<0 OR consumption<0 OR start NOT BETWEEN -150000 AND 300000",
        "SELECT id FROM MedicineSchedule WHERE time NOT BETWEEN 0 AND 1439 OR interval NOT BETWEEN 1 AND 365 OR (frequency='Weekdays' AND weekdays NOT BETWEEN 1 AND 127)",
        "SELECT d.id FROM DoseOccurrence d JOIN MedicineSchedule s ON d.scheduleId=s.id WHERE d.medicineId!=s.medicineId OR status NOT IN ('Upcoming','Taken','Missed','Skipped','Ringing','Snoozed') OR (status='Ringing' AND ringStart IS NULL)")
    invalid.forEach { sql->db.query(sql).use {check(!it.moveToFirst())} }
}
data class Preview(val bytes:ByteArray,val summary:String)
suspend fun validate(c:Context,bytes:ByteArray):Preview=withContext(Dispatchers.IO) {
    require(bytes.size in 1..LIMIT)
    val data=JSONObject(bytes.decodeToString(throwOnInvalidSequence=true))
    val files=data.getJSONObject("files")
    val seen=mutableSetOf<String>()
    data.attachments {kind,id->
        require(id.matches(Regex(kind+"-[a-f0-9-]{36}")))
        val blob=Base64.decode(files.getString(id),Base64.NO_WRAP)
        require(blob.size in 1..20000000)
        if(kind=="photo")bitmap(blob).recycle()
        if(kind=="vault")render(c,blob,0).first.recycle()
        seen.add(id);id
    }
    require(seen.size==files.length())
    val prefs=data.getJSONObject("settings")
    prefs.keys().forEach { require(allowed(it) && prefs.get(it) is String) }
    if(prefs.has("Speed")) require(prefs.getString("Speed").toFloat() in 0.25f..3f)
    if(prefs.optString("Fixed zone").isNotEmpty())ZoneId.of(prefs.getString("Fixed zone"))
    val temp=Room.inMemoryDatabaseBuilder(c,MedicineDb::class.java).build()
    try {
        data.loadTables(temp.openHelper.writableDatabase)
        val repo=Medicines(temp)
        val records=repo.flow.first()
        require(records.entries.all { it.kind in setOf("Stage","Movement") || it.kind in titles && validateEntry(it)==null })
        val profiles=records.profiles.map {it.id}.toSet()
        val medicines=records.meds.associateBy {it.id}
        val entries=records.entries.associateBy {it.id}
        for(record in records.entries) {
            require(record.profileId in profiles)
            require(record.ids("Medicine IDs").all {medicines[it]?.profileId==record.profileId})
            if(record.kind=="Stage") {
                val parent=entries[record["Course ID"].toLong()]
                require(parent?.kind=="Course" && parent.profileId==record.profileId && record.stageEnd()>=record.day)
                record["Times"].split(",").forEach {LocalTime.parse(it)}
            }
            if(record.kind=="Movement") {
                val parent=entries[record["Batch"].toLong()]
                require(parent?.kind=="Batch" && parent.profileId==record.profileId)
            }
        }
        require(records.schedules.all {it.scheduleType in listOf("Local","Elapsed")})
    } finally {temp.close()}
    Preview(bytes,data.getLong("created").fullTime()+"\n"+tables.joinToString("\n"){it+" · "+data.getJSONArray(it).length()}+"\nFiles · "+files.length())
}
fun pendingRecovery(c:Context)=AtomicFile(File(c.noBackupFilesDir,"pending-restore"))
fun recoveryFile(c:Context)=AtomicFile(File(c.noBackupFilesDir,"before-restore"))
internal suspend fun restore(c:Context,repo:Medicines,store:PreferencesStore,preview:Preview,
    rollbackKey:javax.crypto.SecretKey=privateKey("rollback"), verify:()->Unit={}) {
    val data=JSONObject(validate(c,preview.bytes).bytes.decodeToString())
    val old=validate(c,snapshot(c,repo,store)).bytes
    val safety=pendingRecovery(c)
    check(!safety.baseFile.exists()) { "A recovery snapshot is pending" }
    val stream=safety.startWrite()
    try { stream.write(seal(rollbackKey,old));safety.finishWrite(stream) }
    catch(t:Throwable){safety.failWrite(stream);throw t}
    val files=data.getJSONObject("files")
    val remapped=mutableMapOf<String,String>()
    val previous=store.flow.first().values
    val added=mutableListOf<File>()
    try {
        data.attachments {kind,key->
            remapped.getOrPut(key) {
                val bytes=Base64.decode(files.getString(key),Base64.NO_WRAP)
                when(kind){
                    "photo" -> File.createTempFile("photo",".img",c.filesDir).also {added.add(it);it.writeBytes(bytes)}.absolutePath
                    "voice" -> UUID.randomUUID().toString().also {val file=voiceFile(c,it);added.add(file);file.writeBytes(bytes)}
                    else -> storeFile(c,bytes).also {added.add(vaultFile(c,it))}
                }
            }
        }
        val settings=data.getJSONObject("settings")
        repo.atomic {
            data.loadTables(repo.db.openHelper.writableDatabase)
            val local=previous.filterKeys {it=="Tone" || it=="Asked" || it.startsWith("Widget")}
            // Invalidate prior launcher consent. Re-evaluate local dates against this device.
            store.replace(settings.keys().asSequence().associateWith {settings.getString(it)}+local+("Zone" to "restored"))
            verify()
        }
    } catch(t:Throwable) {
        store.replace(previous)
        added.forEach {it.delete()}
        safety.delete()
        throw t
    }
    // Same private directory. Replace the prior rollback only once Room committed.
    if (!safety.baseFile.renameTo(recoveryFile(c).baseFile)) {
        android.util.Log.w("MediTime","Recovery snapshot retained as pending")
    }
}
@Composable fun Backup(vm:Model) {
    val c=LocalContext.current
    val scope=rememberCoroutineScope()
    var password by remember {mutableStateOf("")}
    var pending by remember {mutableStateOf<Preview?>(null)}
    var busy by remember {mutableStateOf(false)}
    var confirm by remember {mutableStateOf(false)}
    fun task(block:suspend ()->Preview?) {
        busy=true
        scope.launch {
            runCatching {withContext(Dispatchers.IO){block()}}.onSuccess {pending=it;if(it==null)c.say("Encrypted backup saved")}
                .onFailure {pending=null;c.say("Could not verify or save. Check password, compatibility and size.")}
            password="";busy=false
        }
    }
    val save=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")){ uri->
        if(uri!=null)task {
            val sealed=encryptBackup(validate(c,snapshot(c,vm.repo,vm.store)).bytes,password)
            c.contentResolver.openOutputStream(uri,"wt")!!.use {it.write(sealed)}
            null
        }
    }
    val open=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){ uri->
        if(uri!=null)task {validate(c,decryptBackup(c.contentResolver.openInputStream(uri)!!.use {it.limited(LIMIT+52)},password))}
    }
    Page {
        Title("Backup and restore")
        Hint("Save all family records on local storage. Use a unique passphrase of at least 12 characters. Keep it safe. Backups over 24 MB including encoded files are rejected. Device PIN, widget privacy and ringtone selections stay device-specific.")
        Secret("Backup password",password){password=it}
        if(busy) LinearProgressIndicator()
        Action("Save encrypted file",password.length>=12 && !busy){save.launch("MediTime.mtb")}
        Action("Inspect backup",password.length>=12 && !busy){open.launch(arrayOf("*/*"))}
        val interrupted=pendingRecovery(c)
        var recoveryPending by remember {mutableStateOf(interrupted.baseFile.exists())}
        if(recoveryPending && !busy) {
            Hint("A restore was interrupted. Review the saved snapshot before replacing the previous recovery copy.")
            Link("Review interrupted restore") {
                task {validate(c,unseal(privateKey("rollback"),interrupted.readFully()))}
            }
            var promote by remember {mutableStateOf(false)}
            Link("Keep interrupted snapshot as recovery copy"){promote=true}
            if(promote) Confirm("Replace previous recovery copy?","This keeps the interrupted snapshot and allows another restore. Current app records are unchanged.",{promote=false}){
                if(!interrupted.baseFile.renameTo(recoveryFile(c).baseFile)) c.say("Could not move recovery file")
                else {recoveryPending=false;pending=null;c.say("Recovery copy saved")}
            }
        }
        if(recoveryFile(c).baseFile.exists() && !busy) Link("Inspect previous local snapshot"){
            task {validate(c,unseal(privateKey("rollback"),recoveryFile(c).readFully()))}
        }
        pending?.let { preview ->
            Panel {
                Heading("Verified contents")
                Text(preview.summary)
                Action("Review replacement",!busy){confirm=true}
            }
            if(confirm) Confirm("Replace all profiles?","All current records, reminders and preferences will be replaced. An encrypted rollback snapshot will be kept on this device.",{confirm=false}){
                pending=null
                vm.perform({c.say("Restored and rescheduled")}){restore(c,this,vm.store,preview)}
            }
        }
    }
}