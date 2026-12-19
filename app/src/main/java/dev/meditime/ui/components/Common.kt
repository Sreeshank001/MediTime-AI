package dev.meditime.ui.components

import android.graphics.BitmapFactory
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.meditime.ui.theme.*
import kotlinx.coroutines.*
import java.time.*
import java.time.format.DateTimeFormatter

@Composable fun clock(time: Long): String = formatTime(Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()).toLocalTime())
@Composable fun formatTime(time: LocalTime): String = time.format(DateTimeFormatter.ofPattern(if(LocalOptions.current.flag("24h")) "HH:mm" else "h:mm a"))
@Composable fun Page(body: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize(),contentAlignment=Alignment.TopCenter) {
        Column(Modifier.widthIn(max=680.dp).fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(horizontal=16.dp,vertical=20.dp).imePadding(), verticalArrangement=Arrangement.spacedBy(16.dp)) {
            body()
            Spacer(Modifier.height(12.dp))
        }
    }
}
@Composable fun Title(value: String) = Text(tr(value),style=MaterialTheme.typography.headlineMedium,fontWeight=FontWeight.Bold)
@Composable fun Heading(value: String) = Text(tr(value),style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
@Composable fun Hint(value: String) = Text(tr(value),style=MaterialTheme.typography.bodyMedium,color=LocalContentColor.current.copy(alpha=.79f))
@Composable fun Panel(color: Color=MaterialTheme.colorScheme.surface, body: @Composable ColumnScope.() -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape=RoundedCornerShape(22.dp),color=color,
        border=if(color==MaterialTheme.colorScheme.surface) BorderStroke(1.dp,MaterialTheme.colorScheme.outlineVariant) else null) {
        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp),content=body)
    }
}
@Composable fun Action(label: String, enabled: Boolean=true, color: Color=MaterialTheme.colorScheme.primary, click: () -> Unit) {
    Button(click,Modifier.fillMaxWidth().heightIn(min=if(LocalOptions.current.large) 64.dp else 52.dp),
        enabled=enabled,shape=RoundedCornerShape(16.dp), colors=ButtonDefaults.buttonColors(containerColor=color)) {
        Text(tr(label),fontWeight=FontWeight.Bold)
    }
}
@Composable fun Link(label: String, icon: ImageVector=Icons.Rounded.ChevronRight, click: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min=52.dp).clickable(onClick=click).padding(8.dp),
        verticalAlignment=Alignment.CenterVertically) {
        Text(tr(label),Modifier.weight(1f),fontWeight=FontWeight.Medium)
        Icon(icon,null,tint=MaterialTheme.colorScheme.primary)
    }
}
@OptIn(ExperimentalLayoutApi::class)
@Composable fun Choices(items: List<String>, selected: String, onChange: (String) -> Unit) {
    FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        items.forEach { FilterChip(it==selected,{onChange(it)},{Text(tr(it))},Modifier.heightIn(min=48.dp)) }
    }
}
@Composable fun AddMedicine(go:(String)->Unit) {
    FloatingActionButton(onClick={go("edit/0")},containerColor=MaterialTheme.colorScheme.primary,
        elevation=FloatingActionButtonDefaults.elevation(defaultElevation=2.dp)) {
        Icon(Icons.Rounded.Add,tr(androidx.compose.ui.res.stringResource(dev.meditime.R.string.add)),Modifier.size(28.dp))
    }
}
@Composable fun Field(label: String,value: String,change: (String)->Unit) {
    OutlinedTextField(value,{if(it.length<=500) change(it)},Modifier.fillMaxWidth(),label={Text(tr(label))},shape=RoundedCornerShape(14.dp))
}
@Composable fun Photo(path: String, big: Boolean=false, expanded: Boolean=false) {
    var bitmap by remember(path,big) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(path,big) {
        if(path.isNotBlank()) bitmap = withContext(Dispatchers.IO) {
            BitmapFactory.decodeFile(path,BitmapFactory.Options().apply { inSampleSize=if(big) 1 else 4 })?.asImageBitmap()
        }
    }
    Surface(if(expanded) Modifier.fillMaxWidth().aspectRatio(1f) else Modifier.size(if(big) 144.dp else if(LocalOptions.current.large) 88.dp else 56.dp),
        shape=RoundedCornerShape(18.dp),color=MaterialTheme.colorScheme.primaryContainer) {
        bitmap?.let { Image(it,"Medicine photo",contentScale=if(expanded) ContentScale.Fit else ContentScale.Crop) }
            ?: Icon(Icons.Rounded.Medication,null,Modifier.padding(10.dp),tint=MaterialTheme.colorScheme.primary)
    }
}
@Composable fun Confirm(title: String, message: String, close: () -> Unit, accept: () -> Unit) {
    AlertDialog(onDismissRequest=close,title={Heading(title)},text={Text(message)},
        confirmButton={TextButton({close();accept()}){Text(tr("Confirm"))}},
        dismissButton={TextButton(close){Text(tr("Cancel"))}})
}
