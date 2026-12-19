package dev.meditime.scan

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import dev.meditime.ui.components.*
import dev.meditime.ui.theme.*
import dev.meditime.ui.Model
import kotlinx.coroutines.flow.collect

@Composable fun Guide(label:String,title:String,body:String,click:(()->Unit)?=null) {
    val content:@Composable ()->Unit={
        Column(Modifier.fillMaxWidth().padding(20.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
            Row(verticalAlignment=Alignment.CenterVertically){
                Text(label,Modifier.weight(1f),color=SeaGlass,fontWeight=FontWeight.Bold,fontSize=12.sp,letterSpacing=1.sp)
                Icon(if(click==null) Icons.Rounded.DocumentScanner else Icons.AutoMirrored.Rounded.ArrowForward,null,tint=SeaGlass)
            }
            Text(title,fontWeight=FontWeight.Bold,fontSize=23.sp,lineHeight=28.sp)
            Text(body,color=Color(0xffdcf5f0),lineHeight=22.sp)
        }
    }
    if(click==null) Surface(shape=RoundedCornerShape(24.dp),color=DeepTeal,contentColor=Color.White,content=content)
    else Surface(onClick=click,shape=RoundedCornerShape(24.dp),color=DeepTeal,contentColor=Color.White,content=content)
}

@Composable fun StartDemo(vm:Model){
    var loading by remember { mutableStateOf(false) }
    LaunchedEffect(vm){vm.messages.collect {loading=false}}
    Guide("GENHACKS   /   DEMO","What will run out first?",
        "Help Lakshmi spot a refill, check for surplus tablets and review a new prescription.")
    Panel {
        Heading("Try it in airplane mode")
        listOf("Open Medication overview","Scan Updated and review Veluna","Check the carton and explore Insights").forEachIndexed {i,text->
            Row(verticalAlignment=Alignment.CenterVertically) {
                Surface(shape=RoundedCornerShape(11.dp),color=MaterialTheme.colorScheme.primaryContainer) {
                    Box(Modifier.size(34.dp),contentAlignment=Alignment.Center){Text((i+1).toString(),fontWeight=FontWeight.Bold)}
                }
                Text(text,Modifier.padding(start=12.dp))
            }
        }
    }
    Hint("Fictional data only. Starting the demo creates local reminders. Use a test device.")
    Action(if(loading)"Preparing records…" else "Start family demo",!loading){loading=true;vm.populate()}
}

@Composable fun Notice(message:String){
    Surface(shape=RoundedCornerShape(16.dp),color=Color(0xffffedcf),contentColor=Color(0xff683800)){
        Row(Modifier.fillMaxWidth().padding(16.dp),verticalAlignment=Alignment.CenterVertically){
            Icon(Icons.Rounded.Warning,null)
            Text(tr(message),Modifier.padding(start=12.dp),fontWeight=FontWeight.Bold)
        }
    }
}

@Composable fun Comparison(previous:List<String>,current:List<String>){
    Panel {
        Heading("Plan comparison")
        for(i in fields.indices){
            if(differences(previous,previous.toMutableList().apply{set(i,current[i])}).isEmpty())continue
            Text(tr(fields[i]),fontWeight=FontWeight.Bold)
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                listOf("Saved" to previous[i],"Proposed" to current[i]).forEachIndexed{index,(label,value)->
                    if(index==1)Icon(Icons.AutoMirrored.Rounded.ArrowForward,null,Modifier.padding(horizontal=5.dp))
                    Surface(Modifier.weight(1f),shape=RoundedCornerShape(12.dp),
                        color=if(index==0)MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.primaryContainer){
                        Column(Modifier.padding(12.dp)){Hint(label);Heading(value.ifBlank{"Missing"})}
                    }
                }
            }
        }
        Hint("Check every difference against the original. If unsure, defer and ask your pharmacist or doctor.")
    }
}
