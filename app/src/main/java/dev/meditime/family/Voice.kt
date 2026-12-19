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

import android.media.MediaRecorder
import android.media.MediaPlayer
import android.os.Build
import java.io.File
import android.content.Context

fun voiceFile(c:Context,id:String):File {
    require(id.matches(Regex("[0-9a-f-]{36}")))
    return File(c.filesDir,"voice-$id.m4a")
}
@Suppress("DEPRECATION")
@Composable fun VoiceRecorder(id:String,update:((String)->Unit)?) {
    val c=LocalContext.current
    var recorder by remember {mutableStateOf<MediaRecorder?>(null)}
    var player by remember {mutableStateOf<MediaPlayer?>(null)}
    var token by remember {mutableStateOf("")}
    fun stop() {
        val active=recorder ?: return
        recorder=null
        runCatching {active.stop();update?.invoke(token)}.onFailure {c.say("Recording too short or unavailable")}
        active.release()
    }
    val request=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {granted->
        if(granted) {
            player?.release();player=null
            token=java.util.UUID.randomUUID().toString()
            val r=if(Build.VERSION.SDK_INT>=31) MediaRecorder(c) else MediaRecorder()
            runCatching {
                r.setAudioSource(MediaRecorder.AudioSource.MIC)
                r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                r.setOutputFile(voiceFile(c,token).absolutePath)
                r.prepare();r.start();recorder=r
            }.onFailure {r.release();c.say("Microphone unavailable")}
        } else c.say("Microphone permission needed for recording")
    }
    LaunchedEffect(recorder){if(recorder!=null){delay(30000);stop()}}
    DisposableEffect(Unit){onDispose {recorder?.release();player?.release()}}
    if(update!=null) {
        Hint("Up to 30 seconds. Enable voice reminders and allow spoken details for recorded messages. A schedule assignment uses the ID in medicine details.")
        if(recorder==null) Action("Record message"){request.launch(android.Manifest.permission.RECORD_AUDIO)}
        else Action("Stop recording"){stop()}
    }
    if(id!="" && recorder==null) Link(if(player==null)"Play message" else "Stop preview"){
        if(player!=null) {player?.release();player=null}
        else {
            val p=MediaPlayer()
            runCatching {
                p.setDataSource(voiceFile(c,id).absolutePath)
                p.setOnPreparedListener {it.start()}
                p.setOnCompletionListener {it.release();player=null}
                p.setOnErrorListener {mp,_,_->mp.release();player=null;true}
                p.prepareAsync(); player=p
            }.onFailure {p.release();c.say("Playback unavailable")}
        }
    }
}
suspend fun Medicines.confirmGroup(owner:Long,rows:List<DoseOccurrence>)=atomic {
    require(rows.isNotEmpty() && rows.map {it.due}.distinct().size==1)
    rows.forEach {check(it.status==Status.Ringing && dao.medicine(it.medicineId)?.profileId==owner && dao.dose(it.id)==it)}
    rows.forEach {act(it,Status.Taken)}
}