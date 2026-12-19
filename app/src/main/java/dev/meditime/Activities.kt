package dev.meditime

import android.app.KeyguardManager
import android.os.*
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.*
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint
import dev.meditime.ui.Model
import dev.meditime.family.*
import dev.meditime.data.entities.get
import dev.meditime.settings.Options
import dev.meditime.ui.State
import dev.meditime.ui.navigation.Navigation
import dev.meditime.ui.screens.*
import dev.meditime.ui.theme.*

abstract class BaseActivity : androidx.fragment.app.FragmentActivity() {
    private var authenticated by mutableStateOf(false)
    private var lastActivity=android.os.SystemClock.elapsedRealtime()
    override fun onUserInteraction() { super.onUserInteraction();lastActivity=android.os.SystemClock.elapsedRealtime() }
    override fun onStop() {authenticated=false;super.onStop()}
    val vm: Model by viewModels()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        setContent {
            val state by vm.state.collectAsStateWithLifecycle()
            LaunchedEffect(vm) { vm.messages.collect { Toast.makeText(this@BaseActivity,it,Toast.LENGTH_LONG).show() } }
            val s=state
            if(s==null) Surface(Modifier.fillMaxSize(),color=Teal) {
                Column(verticalArrangement=Arrangement.Center,horizontalAlignment=Alignment.CenterHorizontally) {
                    Image(painterResource(R.drawable.brand),null,Modifier.size(120.dp))
                    Text("MediTime",color=androidx.compose.ui.graphics.Color.White,style=MaterialTheme.typography.headlineLarge)
                }
            } else Style(Options(s.prefs.values+mapOf(
                "Interface" to s.owner["Language"].ifBlank {s.prefs.get("Interface","English")},
                "Elderly" to (s.owner["Accessibility"]=="Companion" || s.prefs.large).toString()))) {
                Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background) {
                    Box(Modifier.safeDrawingPadding()) {
                        val protect=lockedApp(this@BaseActivity)
                        val idle=android.os.SystemClock.elapsedRealtime()-lastActivity
                        var opened by remember {mutableStateOf(!protect)}
                        if(opened) Content(s)
                        if(protect && (!authenticated || idle>s.prefs.number("Timeout",5)*60000L)) {
                            LaunchedEffect(Unit){authenticated=false}
                            androidx.compose.ui.window.Dialog({finish()},properties=androidx.compose.ui.window.DialogProperties(
                                dismissOnClickOutside=false,usePlatformDefaultWidth=false,securePolicy=androidx.compose.ui.window.SecureFlagPolicy.SecureOn)) {
                                Surface(Modifier.fillMaxSize()) {
                                    LockPanel(vm,s,false){lastActivity=android.os.SystemClock.elapsedRealtime();authenticated=true;opened=true}
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    @Composable abstract fun Content(s: State)
}
@AndroidEntryPoint class MainActivity : BaseActivity() {
    override fun onResume() { super.onResume(); vm.perform() }
    @Composable override fun Content(s: State) {
        val testing=s.prefs.get("Test").toLongOrNull()?.let { s.now in it until it+s.prefs.duration*1000L }==true
        if(testing || s.data.doses.any { it.status==dev.meditime.data.entities.Status.Ringing })
            Ringing(vm,s,false,{},{})
        else if(s.prefs.flag("Ready")) {
            val widget=intent.getIntExtra("widget",-1)
            val target=intent.getStringExtra("screen")?.takeIf {it in listOf("family","edit/0","form/Reading/0","calendar","list/Batch")} ?: "home"
            val member=s.prefs.get("Widget$widget").toLongOrNull()
            LaunchedEffect(widget) {
                if(member!=null && s.data.profiles.any { it.id==member && !it.archived }) vm.set("Owner",member)
            }
            Navigation(vm,s,target)
        } else Welcome(vm,s)
    }
}
@AndroidEntryPoint class AlarmActivity : BaseActivity() {
    private var locked by mutableStateOf(true)
    private val keyguard by lazy { getSystemService(KeyguardManager::class.java)!! }
    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if(Build.VERSION.SDK_INT>=27) { setShowWhenLocked(true); setTurnScreenOn(true) }
        else window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
    }
    override fun onResume() { super.onResume(); locked=keyguard.isKeyguardLocked }
    @Composable override fun Content(s: State) {
        Ringing(vm,s,locked,{
            keyguard.requestDismissKeyguard(this,object: KeyguardManager.KeyguardDismissCallback(){
                override fun onDismissSucceeded() { locked=false }
            })
        }) { finishAndRemoveTask() }
    }
}
