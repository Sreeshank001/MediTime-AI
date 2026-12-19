package dev.meditime.services

import android.app.Service
import android.content.Intent
import android.media.*
import android.net.Uri
import android.os.*
import dagger.hilt.android.AndroidEntryPoint
import dev.meditime.data.repository.Medicines
import dev.meditime.family.*
import dev.meditime.data.entities.*
import dev.meditime.notifications.AlarmNotificationManager
import dev.meditime.settings.*
import javax.inject.Inject
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

@AndroidEntryPoint class MedicineAlarmService : Service() {
    @Inject lateinit var alerts: AlarmNotificationManager
    @Inject lateinit var repo: Medicines
    @Inject lateinit var settings: PreferencesStore
    private val scope = CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private var player: MediaPlayer?=null
    private val speech by lazy { Speech(this) }
    private var job: Job?=null
    private var current=""
    @Suppress("DEPRECATION")
    private val vibrator by lazy {
        if(Build.VERSION.SDK_INT>=31) getSystemService(VibratorManager::class.java)!!.defaultVibrator
        else getSystemService(Vibrator::class.java)!!
    }
    override fun onBind(intent: Intent?) = null
    override fun onStartCommand(intent: Intent?,flags: Int,startId: Int): Int {
        try { startForeground(10,alerts.ringing(null)) }
        catch (_: RuntimeException) { alerts.fallback(); stopSelf(startId); return START_NOT_STICKY }
        job?.cancel()
        job=scope.launch {
            try {
                val p=settings.flow.first()
                val now=System.currentTimeMillis()
                val rows=repo.dao.pending().filter { it.status==Status.Ringing && it.ringStart!!+p.duration*1000L>now }
                val test=p.get("Test").toLongOrNull()?.takeIf { now in it until it+p.duration*1000L }
                val last=listOfNotNull(rows.maxOfOrNull { it.ringStart!! },test).maxOrNull()
                if(last==null) { stopSelf(startId); return@launch }
                alerts.dismiss()
                val owners=rows.map {repo.dao.medicine(it.medicineId)?.profileId}.distinct()
                val mixed=owners.size>1
                val details=if(mixed) "Multiple family reminders" else rows.joinToString(". ") { it.label }
                if(!p.privacy && !lockedApp(this@MedicineAlarmService)) startForeground(10,alerts.ringing(details.ifBlank { "Test alarm" }))
                val key=rows.joinToString { it.id.toString() + "/" + it.ringStart }+test
                if(key!=current) {
                    current=key
                    silence()
                    val allowDetails=!mixed && !lockedApp(this@MedicineAlarmService) && !p.flag("Mute details",true)
                    val first=rows.firstOrNull()
                    val member=owners.singleOrNull()
                    val custom=if(first!=null && allowDetails && p.flag("Voice")) repo.dao.entries().first()
                        .filter {it.kind=="Voice" && it.profileId==member}.sortedBy {listOf("Schedule","Medicine","Profile","Default").indexOf(it["Assignment"])}
                        .firstOrNull { when(it["Assignment"]) {
                            "Schedule" -> it["Schedule ID"]==first.scheduleId.toString()
                            "Medicine" -> first.medicineId in it.ids("Medicine IDs")
                            else -> true
                        }}?.get("Audio")?.let {runCatching {voiceFile(this@MedicineAlarmService,it)}.getOrNull()?.takeIf {f->f.isFile}}
                        else null
                    play(p,custom)
                    if(p.flag("Voice") && custom==null) {
                        val spoken=if(!allowDetails) "" else
                            rows.map { it.label+". "+repo.dao.medicine(it.medicineId)?.instructions.orEmpty() }.joinToString(". ")
                        val language=member?.let {repo.dao.profile(it)?.info?.field("Language")}.orEmpty()
                        speech.speak(if(language.isBlank())p else Options(p.values+("Language" to language)),spoken)
                    }
                }
                delay((last+p.duration*1000L-System.currentTimeMillis()).coerceAtLeast(1))
                if(rows.isNotEmpty()) alerts.pending()
                stopSelf(startId)
            } catch(e: CancellationException) { throw e }
            catch(_: Exception) { alerts.fallback(); stopSelf(startId) }
        }
        return START_REDELIVER_INTENT
    }
    private fun play(p: Options,recording:java.io.File?) {
        val attrs=AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        if(p.flag("Vibration",true) && vibrator.hasVibrator()) {
            @Suppress("DEPRECATION")
            vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0,500,500,500,1500),0),attrs)
        }
        val fallback=RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        val uri=recording?.let(Uri::fromFile) ?: p.get("Tone").takeIf { it.isNotBlank() }?.let(Uri::parse) ?: fallback
        fun start(sound: Uri) {
            val mp=MediaPlayer()
            player=mp
            mp.setAudioAttributes(attrs)
            mp.setWakeMode(this,PowerManager.PARTIAL_WAKE_LOCK)
            mp.setDataSource(this,sound)
            mp.isLooping=true
            mp.setOnPreparedListener { if(it===player) {it.start();scope.launch {settings.set("Last playback",System.currentTimeMillis().toString())}} }
            mp.setOnErrorListener { failed,_,_ ->
                if(failed===player && sound!=fallback) {
                    failed.release()
                    runCatching { start(fallback) }.onFailure { alerts.fallback() }
                } else alerts.fallback()
                true
            }
            mp.prepareAsync()
        }
        runCatching { start(uri) }.onFailure { player?.release(); start(fallback) }
    }
    private fun silence() { player?.release(); player=null; vibrator.cancel(); speech.stop() }
    override fun onDestroy() { scope.cancel(); silence(); super.onDestroy() }
}
