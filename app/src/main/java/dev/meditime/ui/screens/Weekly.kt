package dev.meditime.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.meditime.R
import dev.meditime.domain.usecases.*
import dev.meditime.ui.components.*
import java.time.DayOfWeek
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

fun daySummary(mask: Int) = when(mask) {
    127 -> "Every day"
    else -> "Every " + DayOfWeek.entries.filter { mask.includesDay(it) }
        .joinToString(", ") { it.getDisplayName(TextStyle.SHORT,Locale.ENGLISH) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable fun DayPicker(mask: Int, select: (Int)->Unit) {
    Panel {
        Heading(stringResource(R.string.weekly))
        FlowRow(horizontalArrangement=Arrangement.spacedBy(4.dp)) {
            TextButton({ select(31) }) { Text(tr(stringResource(R.string.workweek))) }
            TextButton({ select(96) }) { Text(tr(stringResource(R.string.weekend))) }
            TextButton({ select(0) },enabled=mask!=0) { Text(tr(stringResource(R.string.clear_days))) }
        }
        HorizontalDivider()
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val scale=androidx.compose.ui.platform.LocalDensity.current.fontScale
            val columns=(maxWidth/(126.dp*scale.coerceAtLeast(1f))).toInt().coerceIn(1,4)
            val width=(maxWidth-8.dp*(columns-1))/columns
            val palette=MaterialTheme.colorScheme
            FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                DayOfWeek.entries.forEach { day ->
                    val picked=mask.includesDay(day)
                    Surface(
                        checked=picked, onCheckedChange={select(mask xor day.bit)},
                        modifier=Modifier.width(width).heightIn(min=48.dp),
                        shape=RoundedCornerShape(12.dp),
                        border=if(picked) null else BorderStroke(1.dp,palette.outline),
                        color=if(picked) palette.primary else palette.surface
                    ) {
                        Row(Modifier.padding(horizontal=8.dp,vertical=8.dp),
                            horizontalArrangement=Arrangement.spacedBy(6.dp),
                            verticalAlignment=Alignment.CenterVertically) {
                            Icon(if(picked) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                null,Modifier.size(16.dp))
                            Text(tr(day.getDisplayName(TextStyle.FULL,Locale.ENGLISH)),style=MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
        if(mask!=0) Heading(daySummary(mask))
    }
}

@Composable fun WeeklyPreview(reminders:List<Long>,active:Boolean) {
    Panel(MaterialTheme.colorScheme.primaryContainer) {
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.EventAvailable,null)
            Heading(stringResource(if(active) R.string.reminder_preview else R.string.inactive_preview))
        }
        reminders.forEach {
            val label=it.date().format(DateTimeFormatter.ofPattern("EEE, d MMM"))
            val time=clock(it)
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                if(maxWidth < 216.dp * androidx.compose.ui.platform.LocalDensity.current.fontScale) {
                    Column { Text(label); Heading(time) }
                } else Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                    Text(label)
                    Heading(time)
                }
            }
        }
        if(reminders.distinct().size!=reminders.size)
            Text("Two reminders coincide after a clock change. Check the selected times.")
    }
}
