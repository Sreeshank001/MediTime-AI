package dev.meditime.receivers

import android.content.*
import android.os.PowerManager
import dagger.hilt.android.AndroidEntryPoint
import dev.meditime.alarms.AlarmRecoveryManager
import dev.meditime.notifications.AlarmNotificationManager
import kotlinx.coroutines.*
import javax.inject.Inject

abstract class RecoveryReceiver : BroadcastReceiver() {
    @Inject lateinit var recovery: AlarmRecoveryManager
    @Inject lateinit var alerts: AlarmNotificationManager
    override fun onReceive(context: Context, intent: Intent) {
        val result = goAsync()
        val lock = context.getSystemService(PowerManager::class.java)!!
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"MediTime:delivery")
        lock.acquire(15000)
        CoroutineScope(Dispatchers.IO).launch {
            try {
                recovery.sync(intent.action==Intent.ACTION_TIMEZONE_CHANGED,
                    intent.action!=Intent.ACTION_BOOT_COMPLETED)
            } catch (_: Exception) { alerts.failure() }
            finally { if(lock.isHeld) lock.release(); result.finish() }
        }
    }
}
@AndroidEntryPoint class MedicineAlarmReceiver : RecoveryReceiver()
@AndroidEntryPoint class BootCompletedReceiver : RecoveryReceiver()
@AndroidEntryPoint class TimeChangeReceiver : RecoveryReceiver()
