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
import dev.meditime.family.*
import dev.meditime.ui.State
import dev.meditime.ui.components.*
import dev.meditime.ui.theme.*
import java.time.*
import java.time.format.DateTimeFormatter


@OptIn(ExperimentalLayoutApi::class)
@Composable fun DoseActions(vm: Model,d: DoseOccurrence,big: Boolean) {
    var dialog by rememberSaveable(d.id) { mutableStateOf("") }
    var value by rememberSaveable(d.id) { mutableStateOf("") }
    val options=LocalOptions.current
    fun taken() { vm.perform { act(d,Status.Taken) } }
    fun snooze() { value=options.get("Snooze","10"); dialog="Snooze" }
    fun skip() { value=""; dialog="Skip" }
    if(big || options.large) {
        Action("TAKEN",color=Color(0xFF11763D)){taken()}
        Action("SNOOZE",color=Color(0xFFAB5005)){snooze()}
        OutlinedButton({skip()},Modifier.fillMaxWidth().heightIn(min=56.dp)){Text(tr("SKIP"))}
    } else FlowRow(horizontalArrangement=Arrangement.spacedBy(4.dp)) {
        Button({taken()}){ Text(tr("Taken")) }
        TextButton({snooze()}){Text(tr("Snooze"))}
        TextButton({skip()}){Text(tr("Skip"))}
    }
    if(dialog!="") {
        val snoozing=dialog=="Snooze"
        AlertDialog(onDismissRequest={dialog=""},title={Heading(if(snoozing) "Snooze reminder" else "Skip this dose?")},
            text={ Column(Modifier.verticalScroll(rememberScrollState())) {
                if(snoozing) Choices(listOf("5","10","15","30"),value){value=it}
                Field(if(snoozing) "Minutes (1–1440)" else "Reason (optional)",value){value=it}
            } },dismissButton={TextButton({dialog=""}){Text(tr("Cancel"))}},
            confirmButton={TextButton({
                dialog=""
                if(snoozing) vm.perform { act(d,Status.Snoozed,minutes=value.toInt()) }
                else vm.perform { act(d,Status.Skipped,note=value) }
            },enabled=!snoozing || value.toIntOrNull() in 1..1440){Text(tr(dialog))}})
    }
}
@Composable fun Ringing(vm: Model,s: State,locked: Boolean,unlock: ()->Unit,finish: ()->Unit) {
    val rows=s.data.doses.filter { it.status==Status.Ringing }
    val test=s.prefs.get("Test").toLongOrNull()?.let { s.now in it until it+s.prefs.duration*1000L }==true
    LaunchedEffect(rows,test) { if(rows.isEmpty() && !test) finish() }
    Page {
        Text(clock(s.now),style=MaterialTheme.typography.displayMedium,fontWeight=FontWeight.Bold)
        if(test) Action("Dismiss test alarm"){vm.set("Test","")}
        if(locked && s.prefs.privacy && rows.isNotEmpty()) {
            Title("Medicine reminder")
            Action("Unlock to review"){unlock()}
        } else rows.groupBy { d -> s.data.meds.find {it.id==d.medicineId}?.profileId to d.due }.forEach { (keyPair,group)->
            val owner=keyPair.first ?: return@forEach
            val profile=s.data.profiles.find {it.id==owner} ?: return@forEach
            Heading(profile.name+" · "+clock(keyPair.second)+" · "+group.size+" reminders")
            var review by remember(group) {mutableStateOf(false)}
            if(group.size>1) Link("Review group confirmation"){review=true}
            if(review) Confirm("Record all for "+profile.name+"?",group.joinToString("\n"){it.label},{review=false}){
                vm.perform {confirmGroup(owner,group)}
            }
            group.forEach { d -> key(d.id) {
            val m=s.data.meds.find { it.id==d.medicineId }
            Panel {
                var full by remember {mutableStateOf(false)}
                Box(Modifier.clickable {full=true}){Photo(m?.photo.orEmpty(),true)}
                if(full) androidx.compose.ui.window.Dialog({full=false}) {
                    Column { Photo(m?.photo.orEmpty(),true,expanded=true);Button({full=false}){Text(tr("Close"))} }
                }
                s.data.doses.filter {it.medicineId==d.medicineId}.mapNotNull {it.actual}.maxOrNull()?.let {Hint(tr("Last recorded")+" · "+it.fullTime())}
                val dose=m?.dosage.orEmpty()
                if(m!=null && dose.contains(" ") && d.label.endsWith(" · "+dose)) {
                    Title(d.label.removeSuffix(" · "+dose))
                    Heading(doseLine(dose.substringBefore(" "),dose.substringAfter(" ")))
                } else Title(d.label)
                Text(tr("Scheduled")+" · "+clock(d.scheduled))
                Heading(m?.instructions.orEmpty())
                if(!m?.notes.isNullOrBlank()) Text(m!!.notes)
                DoseActions(vm,d,true)
            }
        } } }
    }
}
