package dev.meditime.ui.screens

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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.meditime.data.entities.*
import dev.meditime.domain.usecases.*
import dev.meditime.ui.Model
import dev.meditime.ui.State
import dev.meditime.ui.components.*
import dev.meditime.ui.theme.*
import java.time.*
import java.time.format.DateTimeFormatter
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.IntentCompat
import dev.meditime.services.Speech

@Composable fun SettingsPage(vm: Model,s: State,page: String,go: (String)->Unit) {
    val p=s.prefs
    val c=LocalContext.current
    val voice=remember { Speech(c.applicationContext) }
    DisposableEffect(Unit) { onDispose { voice.stop() } }
    val tone=rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        r.data?.let { IntentCompat.getParcelableExtra(it,RingtoneManager.EXTRA_RINGTONE_PICKED_URI,Uri::class.java) }
            ?.let {vm.set("Tone",it.toString())}
    }
    @Composable fun toggle(key: String,title: String,default: Boolean=false) {
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            Text(tr(title),Modifier.weight(1f))
            Switch(p.flag(key,default),{vm.set(key,it)})
        }
    }
    @Composable fun choose(key: String,title: String,values: String,default: String) {
        Heading(title)
        Choices(values.split("|"),p.get(key,default)){vm.set(key,it)}
    }
    Page {
        if(page!="Diagnostics") Title(page)
        when(page) {
            "Settings" -> {
                Panel {
                    if(p.get("Fixed zone").isNotBlank()) {
                        var reset by remember {mutableStateOf(false)}
                        Link("Reset timezone to device · "+p.get("Fixed zone")){reset=true}
                        if(reset) Confirm("Use device time?", "Future medicine reminders for all profiles will follow the device timezone.",{reset=false}){reset=false;vm.set("Fixed zone","")}
                    }
                    Link("Alarm diagnostics",Icons.Rounded.Alarm){go("Diagnostics")}
                    Link("Alarm settings",Icons.Rounded.Notifications){go("Alarms")}
                    Link("Voice and language",Icons.Rounded.RecordVoiceOver){go("Voice")}
                }
                Panel {
                    Link("Appearance",Icons.Rounded.Palette){go("Appearance")}
                    Link("Accessibility",Icons.Rounded.Accessibility){go("Accessibility")}
                    Link("Privacy and data",Icons.Rounded.Lock){go("Privacy")}
                    Link("About MediTime",Icons.Rounded.Info){go("About")}
                }
            }
            "Diagnostics" -> Diagnostics(vm,s)
            "Appearance" -> {
                choose("Interface","Interface language","English|Telugu|Hindi","English")
                choose("Theme","Theme","System|Light|Dark","System")
                toggle("24h","24-hour time")
            }
            "Accessibility" -> {
                toggle("Elderly","Elderly mode")
                Hint("Larger text, photos and controls with more contrast. Your system text size still applies.")
            }
            "Voice" -> {
                toggle("Voice","Voice reminders")
                choose("Language","Spoken language","English|Telugu|Hindi","English")
                choose("Speed","Speech speed","0.7|0.85|1.0|1.2","1.0")
                Action("Preview offline voice"){ voice.speak(p) }
                Hint("Uses installed offline voices. Written medicine details are read as entered.")
            }
            "Alarms" -> {
                Link(if(p.get("Tone").isBlank()) "System alarm sound" else "Change selected ringtone"){
                    runCatching {
                        tone.launch(Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                            .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE,RingtoneManager.TYPE_ALARM)
                            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT,false))
                    }.onFailure { android.widget.Toast.makeText(c,"No ringtone picker available",android.widget.Toast.LENGTH_LONG).show() }
                }
                if(p.get("Tone").isNotBlank()) Link("Restore default sound"){vm.set("Tone","")}
                toggle("Vibration","Vibration",true)
                choose("Duration","Ring duration · seconds","15|30|60|120|180","60")
                choose("Snooze","Default snooze · minutes","5|10|15|30","10")
                choose("Repeat","Repeat every · minutes","5|10|15|30","5")
                choose("Count","Maximum repeats","0|1|2|3|5","2")
                choose("Grace","Mark missed after · minutes","15|30|60|120|240","60")
                Hint("Repeats stop when the grace period ends. Snoozing starts a new grace period at the snoozed time.")
            }
            "Privacy" -> {
                toggle("Private","Hide details when locked",true)
                toggle("Mute details","Disable spoken medicine details",true)
                Hint("Records are stored on this device. Deleting a medicine keeps history. Erasing all data removes medicines, history, private photos and preferences.")
                var confirm by remember {mutableStateOf(false)}
                Action("Erase all data",color=MaterialTheme.colorScheme.error){confirm=true}
                if(confirm) Confirm("Erase all data?","This cannot be undone. All reminders will stop.",{confirm=false}){vm.erase()}
            }
            "About" -> {
                Heading("MediTime · 2.1.0")
                Text("Offline reminders and medication records. No account, analytics, network permission or cloud backup.")
                Text("MediTime records your schedule. It does not provide medical advice. For dosing questions, contact your healthcare professional.")
                Text("Delivery depends on device settings. Test reminders after changing permissions or battery settings.")
            }
        }
    }
}
