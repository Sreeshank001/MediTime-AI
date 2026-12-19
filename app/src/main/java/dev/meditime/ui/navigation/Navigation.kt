package dev.meditime.ui.navigation

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.compose.*
import dev.meditime.R
import dev.meditime.ui.components.tr
import dev.meditime.family.*
import dev.meditime.data.entities.get
import dev.meditime.ui.Model
import dev.meditime.ui.State
import dev.meditime.ui.screens.*

@Composable fun Navigation(vm: Model,all: State,initial:String="home") {
    key(all.owner.id) { FamilyNav(vm,all,initial) }
}

@Composable private fun FamilyNav(vm:Model,all:State,initial:String) {
    val s=remember(all){all.scoped()}
    val nav=rememberNavController()
    val current by nav.currentBackStackEntryAsState()
    val tabs=listOf("home","meds","rxscan","rhythm","more")
    val labels=listOf("Today","Medicines","Scan","Insights","More")
    val icons=listOf(Icons.Rounded.Home,Icons.Rounded.Medication,Icons.Rounded.DocumentScanner,Icons.Rounded.Insights,Icons.Rounded.MoreHoriz)
    val route=current?.destination?.route ?: "home"
    val go: (String)->Unit={nav.navigate(it){launchSingleTop=true}}
    LaunchedEffect(Unit) {if(initial!="home") go(initial)}
    Scaffold(contentWindowInsets=WindowInsets(0),topBar={
        if(route in tabs) ProfileBar(s,go) else TextButton({nav.popBackStack()}) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack,null)
            Text(tr("Back"))
        }
    },bottomBar={
        if(route in tabs) NavigationBar(containerColor=MaterialTheme.colorScheme.surface,windowInsets=WindowInsets(0)) {
            tabs.forEachIndexed { i,t ->
                NavigationBarItem(route==t,{
                    nav.navigate(t){ popUpTo("home"); launchSingleTop=true }
                },icon={Icon(icons[i],tr(labels[i]),Modifier.size(if(t=="rxscan")32.dp else 24.dp))},label={Text(tr(labels[i]),fontSize=11.sp,maxLines=1)},
                    alwaysShowLabel=!s.prefs.large)
            }
        }
    }) { pad ->
        NavHost(nav,"home",Modifier.padding(pad)) {
            composable("overview"){dev.meditime.scan.Overview(s,go)}
            composable("weekAhead"){dev.meditime.scan.WeekAhead(s,go)}
            composable("rxscan"){dev.meditime.scan.Review(vm,s,go)}
            composable("privacyAI"){dev.meditime.scan.Transparency(vm,s,go)}
            composable("rhythm"){dev.meditime.rhythm.RhythmScreen(s,{nav.popBackStack()}){go("Diagnostics")}}
            composable("home"){if(s.owner["Accessibility"]=="Companion") Companion(vm,s,go) else Home(vm,s,go)}
            composable("family"){Family(vm,all,go)}
            composable("person/{id}"){Person(vm,all,it.arguments!!.getString("id")!!.toLong()){nav.popBackStack()}}
            composable("custom"){Customize(vm,s)}
            composable("more"){More(go)}
            composable("health"){RecordList(vm,s,"Reading",go)}
            composable("calendar"){CalendarPage(vm,s,go)}
            composable("list/{kind}"){RecordList(vm,s,it.arguments!!.getString("kind")!!,go)}
            composable("form/{kind}/{id}"){RecordForm(vm,s,it.arguments!!.getString("kind")!!,it.arguments!!.getString("id")!!.toLong()){nav.popBackStack()}}
            composable("view/{id}"){RecordView(vm,s,it.arguments!!.getString("id")!!.toLong(),go){nav.popBackStack()}}
            extraRoutes(vm,s,all,go){nav.popBackStack()}
            composable("meds"){Library(s,go)}
            composable("history"){History(vm,s,0)}
            composable("history/{id}"){History(vm,s,it.arguments!!.getString("id")!!.toLong())}
            composable("settings"){SettingsPage(vm,s,"Settings",go)}
            composable("edit/{id}"){Editor(vm,s,it.arguments!!.getString("id")!!.toLong()){nav.popBackStack()}}
            composable("detail/{id}"){Details(vm,s,it.arguments!!.getString("id")!!.toLong(),go){nav.popBackStack()}}
            listOf("Diagnostics","Voice","Alarms","Privacy","Accessibility","Appearance","About").forEach { name ->
                composable(name){SettingsPage(vm,s,name,go)}
            }
        }
    }
}
