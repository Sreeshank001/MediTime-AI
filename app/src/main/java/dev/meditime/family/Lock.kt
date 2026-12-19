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

import android.content.Context
import androidx.biometric.BiometricPrompt
import androidx.biometric.BiometricManager
import androidx.fragment.app.FragmentActivity
import java.security.*
import javax.crypto.*
import javax.crypto.spec.PBEKeySpec
import android.util.Base64

fun Context.security()=getSharedPreferences("security",Context.MODE_PRIVATE)
fun lockedApp(c:Context)=c.security().contains("verifier")
fun randomBytes(size:Int)=ByteArray(size).also {SecureRandom().nextBytes(it)}
fun derive(password:String,salt:ByteArray):ByteArray {
    require(salt.size==16 && password.length in 6..256)
    val spec=PBEKeySpec(password.toCharArray(),salt,600000,256)
    return try {SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded} finally {spec.clearPassword()}
}
private val guard=Any()
fun pinCheck(c:Context,pin:String):Boolean=synchronized(guard) {
    val prefs=c.security()
    if(System.currentTimeMillis()<prefs.getLong("retry",0))return false
    val blob=unseal(privateKey("lock"),Base64.decode(prefs.getString("verifier",""),Base64.NO_WRAP))
    val correct=MessageDigest.isEqual(derive(pin,blob.copyOfRange(0,16)),blob.copyOfRange(16,48))
    val n=if(correct)0 else (prefs.getInt("fails",0)+1).coerceAtMost(12)
    prefs.edit().putInt("fails",n).putLong("retry",if(n<3)0 else System.currentTimeMillis()+1000L*(1 shl n)).commit()
    correct
}
@Composable fun LockPanel(vm:Model,s:State,setup:Boolean,passed:()->Unit) {
    val c=LocalContext.current
    val prefs=c.security()
    val enabled=lockedApp(c)
    val scope=rememberCoroutineScope()
    var input by remember {mutableStateOf("")}
    var repeat by remember {mutableStateOf("")}
    var busy by remember {mutableStateOf(false)}
    val retry=((prefs.getLong("retry",0)-s.now+999)/1000).coerceAtLeast(0)
    fun authenticate() {
        val prompt=BiometricPrompt(c as FragmentActivity,object:BiometricPrompt.AuthenticationCallback(){
            override fun onAuthenticationSucceeded(result:BiometricPrompt.AuthenticationResult){passed()}
        })
        prompt.authenticate(BiometricPrompt.PromptInfo.Builder().setTitle("Unlock MediTime")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG).setNegativeButtonText("Use PIN").build())
    }
    Page {
        Icon(Icons.Rounded.Lock,null,Modifier.size(48.dp))
        Title(if(setup)"Application lock" else "Unlock MediTime")
        if(setup) Hint("Use 6–12 digits. Keep an encrypted backup. Without the PIN or enabled biometric there is no recovery through MediTime. Widgets hide details while protection is enabled.")
        Secret(if(enabled)"Current PIN" else "New PIN",input){input=it.filter(Char::isDigit).take(12)}
        if(!enabled) Secret("Repeat PIN",repeat){repeat=it}
        if(retry>0) Hint("Try again in $retry seconds")
        Action(if(!enabled)"Enable PIN" else if(setup)"Disable lock" else "Unlock",
            !busy && retry==0L && input.length>=6 && (enabled || input==repeat)) {
            busy=true
            scope.launch {
                val ok=runCatching {withContext(Dispatchers.Default) {
                    if(enabled) {
                        val valid=pinCheck(c,input)
                        if(valid && setup)prefs.edit().clear().commit() else valid
                    } else {
                        val salt=randomBytes(16)
                        val encoded=Base64.encodeToString(seal(privateKey("lock"),salt+derive(input,salt)),Base64.NO_WRAP)
                        prefs.edit().putString("verifier",encoded).commit()
                    }
                }}.getOrDefault(false)
                busy=false;input="";repeat=""
                if(ok) {if(setup)vm.perform();passed()} else c.say("Unable to unlock or change PIN")
            }
        }
        if(enabled && !setup && prefs.getBoolean("biometric",false)) Action("Use biometric"){authenticate()}
        if(enabled && setup) {
            if(BiometricManager.from(c).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)==BiometricManager.BIOMETRIC_SUCCESS) {
                var bio by remember {mutableStateOf(prefs.getBoolean("biometric",false))}
                Link(if(bio)"Disable biometric" else "Enable biometric"){bio=!bio;prefs.edit().putBoolean("biometric",bio).apply()}
            } else Hint("Enroll a supported biometric in Android settings to enable it here.")
            Heading("Idle timeout · minutes")
            Choices(listOf("1","5","15"),s.prefs.get("Timeout","5")){vm.set("Timeout",it)}
            Hint("The app also locks when it enters the background.")
        }
    }
}
@Composable fun Secret(title:String,text:String,set:(String)->Unit) {
    OutlinedTextField(text,{if(it.length<=256)set(it)},label={Text(title)},singleLine=true,
        visualTransformation=androidx.compose.ui.text.input.PasswordVisualTransformation(),modifier=Modifier.fillMaxWidth(),
        keyboardOptions=androidx.compose.foundation.text.KeyboardOptions(keyboardType=androidx.compose.ui.text.input.KeyboardType.Password))
}