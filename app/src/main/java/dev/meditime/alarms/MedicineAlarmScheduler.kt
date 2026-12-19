package dev.meditime.alarms

import android.app.*
import android.content.*
import android.net.Uri
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.meditime.receivers.MedicineAlarmReceiver
import javax.inject.*

data class Access(val notifications: Boolean, val exact: Boolean, val full: Boolean) {
    val summary get() = when {
        !notifications -> "Notifications blocked · Check settings"
        !exact -> "Timing may be delayed · Check settings"
        !full -> "Notification only · Check settings"
        else -> "Alarm permissions ready"
    }
}
fun access(c: Context): Access {
    val n = c.getSystemService(NotificationManager::class.java)!!
    return Access(n.areNotificationsEnabled() && n.getNotificationChannel("ring")?.importance!=NotificationManager.IMPORTANCE_NONE,
        Build.VERSION.SDK_INT<31 || c.getSystemService(AlarmManager::class.java)!!.canScheduleExactAlarms(),
        Build.VERSION.SDK_INT<34 || n.canUseFullScreenIntent())
}

@Singleton class MedicineAlarmScheduler @Inject constructor(@ApplicationContext private val c: Context) {
    private val manager = c.getSystemService(AlarmManager::class.java)!!
    private val registered = c.getSharedPreferences("armed",Context.MODE_PRIVATE)
    private fun token(id: Long) = PendingIntent.getBroadcast(c,0,
        Intent(c,MedicineAlarmReceiver::class.java).setData(Uri.parse("meditime://dose/"+id)),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    fun replace(times: Map<Long,Long>): Boolean {
        var healthy=true
        val old = registered.getStringSet("ids",emptySet()).orEmpty().mapNotNull { it.toLongOrNull() }
        (old-times.keys).forEach { manager.cancel(token(it)) }
        val exact = access(c).exact
        val watchdog=token(-1)
        val first=times.values.minOrNull()
        // Preserve a second wakeup even if exact permission is revoked after scheduling.
        try {
            if(first!=null) manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,first+120000,watchdog)
            else manager.cancel(watchdog)
        } catch (_: RuntimeException) { healthy=false }
        times.forEach { (id,at) ->
            val pi = token(id)
            try {
                if(exact) manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,pi)
                else manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,pi)
            } catch (_: RuntimeException) {
                healthy=false
                if(exact) runCatching { manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,pi) }
            }
        }
        registered.edit().putStringSet("ids",times.keys.map { it.toString() }.toSet()).apply()
        return healthy
    }
}
