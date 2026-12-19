package dev.meditime.ui.screens

import android.app.*
import android.content.*
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.*
import androidx.compose.ui.unit.dp
import dev.meditime.R
import dev.meditime.ui.Model
import dev.meditime.ui.State
import dev.meditime.ui.components.*
import dev.meditime.domain.usecases.*
import dev.meditime.alarms.*
import dev.meditime.scan.populate

@Composable fun Welcome(vm: Model, s: State) {
    var demo by rememberSaveable { mutableStateOf(false) }
    if(demo) {
        androidx.activity.compose.BackHandler { demo=false }
        dev.meditime.rhythm.RhythmScreen(null,{demo=false})
        return
    }
    var step by rememberSaveable { mutableIntStateOf(0) }
    Crossfade(step,label="Introduction") { page ->
        Page {
            if (page == 3) {
                Diagnostics(vm,s)
                Action("Continue") { vm.set("Ready",true) }
            } else {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Image(painterResource(R.drawable.brand),null,Modifier.size(48.dp))
                    Spacer(Modifier.width(12.dp))
                    Heading("MediTime AI")
                }
                if(page==0 && dev.meditime.BuildConfig.JUDGE) {
                    dev.meditime.scan.StartDemo(vm)
                    return@Page
                }
                if(page==0) dev.meditime.rhythm.RhythmTile(true){demo=true}
                Surface(shape=MaterialTheme.shapes.extraLarge,color=MaterialTheme.colorScheme.primaryContainer) {
                    Icon(listOf(Icons.Rounded.Alarm,Icons.Rounded.CalendarMonth,Icons.Rounded.Lock)[page],null,
                        Modifier.fillMaxWidth().height(210.dp).padding(48.dp),tint=MaterialTheme.colorScheme.primary)
                }
                Hint("0"+(page+1)+"   /   03")
                Title(stringArrayResource(R.array.welcome)[page])
                Text(tr(listOf("Set reminders that ring even when you’re offline.","See upcoming doses, record each intake and track your supply.","No account or internet needed. Your records and photos stay in private storage.")[page]))
                Action(if(page==2) "Set up reminders" else "Next") { step++ }
                if(page>0) TextButton({step--}){ Text(tr("Back")) }
            }
        }
    }
}
@Composable fun Diagnostics(vm: Model,s: State) {
    val c = LocalContext.current
    var refresh by remember { mutableIntStateOf(0) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh++ }
    val access = remember(s.now,refresh) { access(c) }
    fun launch(action: String, pkg: Boolean=true) {
        runCatching { c.startActivity(Intent(action).apply { if(pkg) data=Uri.parse("package:"+c.packageName) }) }
            .onFailure { Toast.makeText(c,"Open app settings manually",Toast.LENGTH_LONG).show() }
    }
    Title("Alarm health")
    Heading(access.summary)
    val next = s.data.doses.filter { it.open }.minByOrNull { it.due }
    Text(next?.let { tr("Next reminder")+" · "+it.due.date()+" · "+clock(it.due) } ?: tr("No reminders scheduled"))
    @Composable fun Item(title: String, ok: Boolean, detail: String, click: () -> Unit) {
        Panel {
            Heading(tr(title)+"  ·  "+tr(if(ok) "On" else "Off"))
            Hint(detail)
            if(!ok) Action("Grant permission",click=click)
        }
    }
    Item("Notifications",access.notifications,"Show a reminder and open dose actions.") {
        if(Build.VERSION.SDK_INT>=33 && !s.prefs.flag("Asked")) {
            vm.set("Asked",true)
            request.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        } else launch(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
    }
    Item("Alarms and reminders",access.exact,"Without exact access, reminders may arrive late or only show a notification.") {
        if(Build.VERSION.SDK_INT>=31) launch(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
    }
    if(Build.VERSION.SDK_INT>=34) Item("Full screen",access.full,"Show the alarm over the lock screen. Otherwise look for a notification.") {
        launch(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT)
    }
    Panel {
        val free = c.getSystemService(PowerManager::class.java)!!.isIgnoringBatteryOptimizations(c.packageName)
        Heading(if(free) "Battery · Unrestricted" else "Battery · Optimized")
        Hint("If alerts are delayed, check "+Build.MANUFACTURER+" battery settings, background activity and automatic startup. Reopen after force stop. Unlock once after restart. A powered-off device cannot ring.")
        Link("Battery settings"){launch(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS,false)}
    }
    s.prefs.get("Last schedule error").toLongOrNull()?.let {Hint(tr("Last scheduling issue")+" · "+it.date()+" "+clock(it))}
    s.prefs.get("Last playback").toLongOrNull()?.let {Hint(tr("Last playback started")+" · "+it.date()+" "+clock(it))}
    Heading("Upcoming reminders")
    s.data.doses.filter {it.open}.sortedBy {it.due}.take(5).forEach {Hint(it.due.date().toString()+" · "+clock(it.due))}
    Action("Check again"){ refresh++; vm.perform() }
    Action("Test alarm in 30 seconds"){ vm.performChecked({Toast.makeText(c,if(it) "Test scheduled" else "Check alarm scheduling",Toast.LENGTH_SHORT).show()}) { vm.alarms.test() } }
    Action("Repair and reschedule alarms"){ vm.performChecked({Toast.makeText(c,if(it) "Schedules refreshed" else "Check alarm scheduling",Toast.LENGTH_SHORT).show()}) }
}
