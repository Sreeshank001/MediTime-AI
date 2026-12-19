package dev.meditime.notifications

import android.app.*
import android.content.*
import android.media.*
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.meditime.*
import dev.meditime.alarms.access
import dev.meditime.data.entities.*
import javax.inject.*

@Singleton class AlarmNotificationManager @Inject constructor(@ApplicationContext private val c: Context) {
    @Volatile var language="English"
    private fun message(value:String)=dev.meditime.ui.components.translate(c,language,value)
    private val n = c.getSystemService(NotificationManager::class.java)!!
    init {
        n.createNotificationChannel(NotificationChannel("ring","Ringing alarms",NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(null,null)
        })
        n.createNotificationChannel(NotificationChannel("backup","Reminder notifications",NotificationManager.IMPORTANCE_HIGH))
        n.createNotificationChannel(NotificationChannel("stock","Supply and diagnostics",NotificationManager.IMPORTANCE_DEFAULT))
    }
    private fun open(alarm: Boolean) = PendingIntent.getActivity(c,if(alarm) 1 else 2,
        Intent(c,if(alarm) AlarmActivity::class.java else MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    private fun base(channel: String,title: String,alarm: Boolean) = Notification.Builder(c,channel)
        .setSmallIcon(R.drawable.ic_alarm).setContentTitle(message(title)).setContentIntent(open(alarm))
        .setVisibility(Notification.VISIBILITY_PRIVATE).setAutoCancel(!alarm)
    fun ringing(label: String?, full: Boolean=true, fallback: Boolean=false): Notification {
        val builder=base(if(fallback) "backup" else "ring",c.getString(R.string.reminder),true)
            .setCategory(Notification.CATEGORY_ALARM).setOngoing(true).setOnlyAlertOnce(true)
            .setContentText(label ?: message("Open to review, snooze or record a dose"))
            .setPublicVersion(base("ring","MediTime reminder",true).build())
            .addAction(Notification.Action.Builder(null,message("Review reminder"),open(true)).build())
        if(full && access(c).full) builder.setFullScreenIntent(open(true),true)
        return builder.build()
    }
    private fun post(id: Int,notification: Notification) {
        if(n.areNotificationsEnabled()) runCatching { n.notify(id,notification) }
    }
    fun fallback() = post(11,ringing(null,fallback=true))
    fun pending() = post(11,ringing(null,false))
    fun dismiss() { n.cancel(11) }
    fun calendar(title:String)=post(14,base("backup",title.split(", ").joinToString { message(it) },false).setContentText(message("Open MediTime to review your calendar"))
        .setContentIntent(PendingIntent.getActivity(c,14,Intent(c,MainActivity::class.java).putExtra("screen","calendar"),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)).build())
    fun repaired() { n.cancel(13) }
    fun failure() = post(13,base("stock","Open MediTime to repair reminders",false).build())
    fun stock(meds: Collection<Medicine>) {
        val low = meds.filter { it.active && it.tracking && it.stock<=it.threshold }
        if(low.isEmpty()) n.cancel(12)
        else post(12,base("stock",if(low.any { it.stock==0L }) "Out of stock" else "Low medicine supply",false)
            .setContentText(message("Review inventory in MediTime")).setOnlyAlertOnce(true).build())
    }
}
