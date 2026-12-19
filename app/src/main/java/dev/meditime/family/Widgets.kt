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

import android.appwidget.*
import android.app.PendingIntent
import android.content.*
import android.widget.RemoteViews
import android.view.View
import dagger.hilt.android.AndroidEntryPoint
import dev.meditime.R
import dev.meditime.settings.*
import javax.inject.Inject
import kotlinx.coroutines.flow.first

private val providers=listOf(Widget0::class.java,Widget1::class.java,Widget2::class.java,Widget3::class.java,Widget4::class.java)
private val labels=listOf(R.string.widget0,R.string.widget1,R.string.widget2,R.string.widget3,R.string.widget4)
fun widgetIds(c:Context)=providers.flatMapIndexed { i,clazz ->
    AppWidgetManager.getInstance(c).getAppWidgetIds(ComponentName(c,clazz)).map {it to i}
}

suspend fun renderWidgets(c:Context,repo:Medicines,p:Options) {
    val ids=widgetIds(c)
    if(ids.isEmpty()) return
    val all=repo.flow.first()
    val now=System.currentTimeMillis()
    val day=now.date().toEpochDay()
    for((id,type) in ids) {
        val profile=all.profiles.find {it.id==p.get("Widget$id").toLongOrNull() && !it.archived}
        val visible=p.flag("Visible$id") && !lockedApp(c) && profile!=null
        fun pending(route:String):PendingIntent {
            val intent=Intent(c,dev.meditime.MainActivity::class.java)
                .setData(Uri.parse("meditime://widget/$id/"+Uri.encode(route)))
                .putExtra("screen",route).putExtra("widget",id)
            return PendingIntent.getActivity(c,id,intent,PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
        fun hour(at:Long)=Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("EEE HH:mm"))
        fun progress(owner:Long):String {
            val rows=all.owned(owner).doses.filter {it.localDay==day}
            return rows.count {it.status==Status.Taken}.toString()+"/"+rows.size+" taken · "+rows.count {it.open}+" left"
        }
        val data=all.owned(profile?.id ?: 1)
        val today=data.doses.filter {it.localDay==day}
        val next=data.doses.filter {it.open}.minByOrNull {it.due}
        val view=RemoteViews(c.packageName,R.layout.dashboard_widget)
        val dark=p.get("Theme")=="Dark" || p.get("Theme")!="Light" && c.resources.configuration.uiMode and 48 == 32
        view.setInt(R.id.box,"setBackgroundColor",if(dark) 0xff0c1919.toInt() else 0xff084c49.toInt())
        view.setTextViewText(R.id.banner,if(visible && type<3) profile!!.name else c.getString(labels[type]))
        view.setOnClickPendingIntent(R.id.box,pending(if(type==3)"family" else "home"))
        val summary=when {
            type==4 -> ""
            !visible -> if(profile==null) "Set up in More · Widgets" else "Open MediTime"
            type==0 -> next?.let { hour(it.due)+"\n"+it.label } ?: "No pending reminders"
            type==1 -> progress(profile!!.id)+"\n"+today.take(3).joinToString("\n"){hour(it.due)+" "+it.label+" · "+it.status}+"\nTap to review"
            type==2 -> progress(profile!!.id)
            else -> all.profiles.filterNot {it.archived}.joinToString("\n") { member ->
                val alarm=all.owned(member.id).doses.filter {it.open}.minOfOrNull {it.due}
                member.name+" · "+progress(member.id)+(alarm?.let {" · "+hour(it)} ?: "")
            }
        }
        view.setTextViewText(R.id.summary,summary)
        view.setViewVisibility(R.id.progress,if(visible && type==2) View.VISIBLE else View.GONE)
        view.setProgressBar(R.id.progress,today.size.coerceAtLeast(1),today.count {it.status==Status.Taken},false)
        view.setViewVisibility(R.id.shortcuts,if(type==4) View.VISIBLE else View.GONE)
        if(type==4) {
            view.setViewVisibility(R.id.banner,View.GONE)
            view.setViewVisibility(R.id.summary,View.GONE)
            listOf(R.id.med,R.id.read,R.id.dates,R.id.cab).forEachIndexed { index,key ->
                view.setTextViewText(key,listOf("+ Med","+ Vital","Calendar","Cabinet")[index])
                view.setOnClickPendingIntent(key,pending(listOf("edit/0","form/Reading/0","calendar","list/Batch")[index]))
            }
        }
        AppWidgetManager.getInstance(c).updateAppWidget(id,view)
    }
}
abstract class WidgetBase:AppWidgetProvider() {
    @Inject lateinit var repo:Medicines
    @Inject lateinit var store:PreferencesStore
    override fun onUpdate(c:Context,manager:AppWidgetManager,ids:IntArray) {
        val result=goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try { renderWidgets(c,repo,store.flow.first()) } finally {result.finish()}
        }
    }
    override fun onDeleted(c:Context,ids:IntArray) {
        val result=goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try { ids.forEach {store.set("Visible$it","false");store.set("Widget$it","")} } finally {result.finish()}
        }
    }
}
@AndroidEntryPoint class Widget0:WidgetBase()
@AndroidEntryPoint class Widget1:WidgetBase()
@AndroidEntryPoint class Widget2:WidgetBase()
@AndroidEntryPoint class Widget3:WidgetBase()
@AndroidEntryPoint class Widget4:WidgetBase()
@Composable fun Widgets(vm:Model,s:State) {
    val ids=widgetIds(LocalContext.current)
    Page {
        Title("Widgets")
        Hint("Add a MediTime widget from the launcher, then select its profile here. Enabling details exposes data on your home screen. Family overview reveals all active profiles.")
        if(ids.isEmpty()) Heading("No widgets installed")
        ids.forEach { (id,type) -> Panel {
            Heading(androidx.compose.ui.res.stringResource(labels[type])+" #"+id)
            val people=s.data.profiles.filterNot {it.archived}
            Choices(people.map {it.name+" #"+it.id},people.find {it.id==s.prefs.get("Widget$id").toLongOrNull()}?.let {it.name+" #"+it.id}.orEmpty()){
                vm.set("Widget$id",it.substringAfterLast("#"))
            }
            if(type!=4) Link(if(s.prefs.flag("Visible$id")) "Hide details" else "Show details on launcher"){vm.set("Visible$id",!s.prefs.flag("Visible$id"))}
        }}
    }
}
