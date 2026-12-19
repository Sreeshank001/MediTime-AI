package dev.meditime.scan

import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.meditime.BuildConfig
import dev.meditime.data.entities.*
import dev.meditime.domain.usecases.*
import dev.meditime.family.*
import dev.meditime.ui.Model
import dev.meditime.ui.State
import dev.meditime.ui.components.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.time.*
import java.io.ByteArrayOutputStream

@Composable fun Review(vm:Model,s:State,go:(String)->Unit){
    val c=LocalContext.current
    val scope=rememberCoroutineScope()
    var image by remember {mutableStateOf<Bitmap?>(null)}
    var result by remember {mutableStateOf<ExtractionResult?>(null)}
    var line by remember {mutableStateOf<SourceRegion?>(null)}
    var values by remember {mutableStateOf(List(7){""})}
    var pack by remember {mutableStateOf(false)}
    var busy by remember {mutableStateOf(false)}
    var camera by remember {mutableStateOf(false)}
    var confirm by remember {mutableStateOf(false)}
    var selected by remember {mutableLongStateOf(0L)}
    val meds=s.data.meds.filter {it.active && !it.deleted}
    fun load(block:()->Bitmap){
        if(busy)return
        busy=true
        line=null;result=null;selected=0
        scope.launch {
            runCatching {withContext(Dispatchers.IO){val b=block();b to recognize(b)}}
                .onSuccess {image=it.first;result=it.second}
                .onFailure {c.say("Unable to scan. Use a clear printed image or PDF.")}
            busy=false
        }
    }
    val pick=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null)load{render(c,c.contentResolver.openInputStream(uri)!!.use {it.limited(20000000)},0).first}
    }
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){if(it)camera=true else c.say("Camera unavailable. Import an image instead.")}
    if(camera){Capture({camera=false}){b->camera=false;load{b}};return}
    val b=image
    val r=result
    val src=line
    val exact=meds.filter{keyName(it.name)==keyName(values[0])}
    val old=exact.singleOrNull()
    val plans=s.data.schedules.filter{it.medicineId==old?.id}
    val prior=old?.let {listOf(it.name,it.strength,it.dosage,plans.size.toString(),plans.joinToString(","){a->a.time.hm()},it.end?.let{end->(end-it.start+1).toString()}?:"Continuous",it.instructions)}
    val changes=prior?.let{differences(it,values)}.orEmpty()
    val similar=meds.filter{it!=old && values[0].isNotBlank() && distance(keyName(it.name),keyName(values[0]))<=2}
    val day=s.now.date(s.prefs.basis).toEpochDay()
    androidx.activity.compose.BackHandler(enabled=!busy && r!=null) {
        if(src!=null) line=null else {image=null;result=null}
    }
    key(src,r,busy) { Page {
        Title(if(src!=null) if(pack)"Check the carton" else "Review prescription" else "Scan & compare")
        Hint(s.owner.name+"  ·  On-device OCR  ·  Printed English")
        if(busy){LinearProgressIndicator();Hint(if(src==null)"Reading document…" else "Saving reviewed plan…");return@Page}
        if(src==null){
            Choices(listOf("Prescription","Packaging"),if(pack)"Packaging" else "Prescription"){pack=it=="Packaging";result=null;image=null}
            if(BuildConfig.JUDGE && r==null) Panel {
                Heading(if(pack)"Check the sample carton" else "Explore the sample documents")
                Hint(if(pack)"Choose Package, select the printed Veluna line and compare it with the saved entry." else "Start with Updated. Look for a difference in the strength of Veluna.")
                for(file in if(pack)listOf("Package") else listOf("Updated","Previous")) Link(file){load{bitmap(c.assets.open("$file.png").use{it.readBytes()})}}
            }
            if(r==null){
                Action("Take photo"){permission.launch(android.Manifest.permission.CAMERA)}
                Link("Import image or PDF · first page"){pick.launch(arrayOf("image/*","application/pdf"))}
            } else Link("Choose another document"){image=null;result=null}
        }
        if(b!=null && r!=null){
            val shown=remember(b,src){
                if(src?.box==null)b else b.copy(Bitmap.Config.ARGB_8888,true).also {copy->
                    android.graphics.Canvas(copy).drawRect(src.box,android.graphics.Paint().apply {
                        color=0xffff9800.toInt();style=android.graphics.Paint.Style.STROKE;strokeWidth=6f
                    })
                }
            }
            Image(shown.asImageBitmap(),"Source document",Modifier.fillMaxWidth().aspectRatio(b.width.toFloat()/b.height))
            Hint(r.quality)
            if(src==null){
                Link("Rotate 90°"){load{Bitmap.createBitmap(b,0,0,b.width,b.height,Matrix().apply{postRotate(90f)},true)}}
                Link("Crop edges 5%"){load{Bitmap.createBitmap(b,b.width/20,b.height/20,b.width*9/10,b.height*9/10)}}
                Heading("Recognized lines")
                Hint("Select one complete printed medicine row. Check every value against the original. Do not guess handwriting.")
                val grouped=r.lines.partition{extract(it.text)[1].isNotEmpty()}
                grouped.first.forEach {row->
                    Panel {
                        val parsed=extract(row.text)
                        Hint(if(pack)"Printed strength" else if(valid(parsed))"Ready to review" else "Missing or unclear fields")
                        Link(row.text){selected=0;line=row;values=parsed}
                    }
                }
                if(grouped.second.isNotEmpty()){
                    var show by remember{mutableStateOf(grouped.first.isEmpty())}
                    Link(if(show)"Hide other text" else "Show other text"){show=!show}
                    if(show)grouped.second.forEach{row->Link(row.text){selected=0;line=row;values=extract(row.text)}}
                }
                if(!pack){
                    val absent=meds.filter {m->r.lines.none {keyName(it.text).contains(keyName(m.name))}}
                    if(absent.isNotEmpty())Hint("Not found on this page · "+absent.joinToString {it.name}+". Keep existing plans until clarified.")
                }
            } else {
                Text(src.text)
                Link("Back to recognized lines"){line=null}
                if(pack){
                    Heading("Compare with saved medicine")
                    val labels=r.lines.map{it.text}
                    val exp=printedExpiry(labels)
                    Notice(when {exp==null->"Expiry unclear · verify manually";exp<day->"Printed expiry has passed";else->"Printed expiry · "+LocalDate.ofEpochDay(exp)})
                    labels.filter {it.startsWith("Batch",true)||it.startsWith("Manufacturer",true)}.forEach{Text(it)}
                    meds.forEach {m->Link(m.name+" · "+m.strength){selected=m.id}}
                    if(meds.isEmpty())Hint("Add a medicine before comparing a carton.")
                    meds.find{it.id==selected}?.let {
                        val verdict=packageResult(src.text,it.name,it.strength)
                        if(verdict.startsWith("Printed"))Heading(verdict) else Notice(verdict)
                    }
                    Hint("A text match cannot establish safety. Check expiry and identity with a pharmacist.")
                } else {
                    Heading("Verify every field")
                    Hint("Daily schedules only. Correct errors or defer uncertain rows. No values are approved automatically.")
                    fields.forEachIndexed {i,k->Field(k,values[i]){v->values=values.toMutableList().apply{set(i,v)}}}

                    val issues=when {
                        exact.size>1->"Possible duplicate. Review the existing records."
                        similar.isNotEmpty()->"Uncertain match · "+similar.joinToString {it.name}
                        old==null->"Newly listed"
                        changes.isEmpty()->"Unchanged"
                        else->changes.joinToString("\n")
                    }
                    if(prior!=null && changes.isNotEmpty() && similar.isEmpty()) Comparison(prior,values)
                    else Panel {Heading("Plan comparison");Text(issues)}
                    if(!valid(values))Hint("Enter strength with unit, dose with unit, matching daily times, duration and instructions.")
                    val inventoryReview=old?.tracking==true && old.dosage!=values[2]
                    if(inventoryReview)Hint("Dose changed. Review inventory consumption in the full medicine editor before replacing.")
                    val supported=!inventoryReview && plans.all{it.frequency in listOf("Once daily","Twice daily","Three daily","Custom")}
                    if(!supported && !inventoryReview)Hint("Review complex schedules manually in Medicines.")
                    Action(if(old==null)"Review new plan" else "Review replacement",valid(values)&&supported&&similar.isEmpty()&&exact.size<2&&(old==null||changes.isNotEmpty())){confirm=true}
                    Link("Defer and keep current schedule"){line=null}
                    var report by remember(values){mutableStateOf<ByteArray?>(null)}
                    Link("Doctor clarification PDF"){report=reportPdf("Questions for review",listOf(src.text,issues,"Please clarify any unresolved differences."))}
                    report?.let {PdfPreview(it)}
                    if(confirm)Confirm("Confirm verified daily schedule?",values.joinToString(" · ")+"\nStarts "+LocalDate.ofEpochDay(day)+". Only future times will ring. "+(if(old==null)"Adds a new plan." else "Replaces the existing daily plan.")+"\n"+issues,{confirm=false}){
                        val v=values
                        val end=day+v[5].toLong()-1
                        val m=(old?:Medicine(0,v[0],"","","Other","","","",0,0,0,false,day,end,profileId=s.owner.id)).copy(
                            name=v[0],strength=v[1],dosage=v[2],instructions=v[6],start=day,end=end)
                        val schedules=times(v).map {MedicineSchedule(medicineId=m.id,time=it,frequency="Custom",weekdays=0,interval=1,anchor=wall(day,it,s.prefs.basis))}
                        if(schedules.none{wall(end,it.time,s.prefs.basis)>System.currentTimeMillis()})c.say("No future reminder. Check dates.")
                        else {
                            busy=true
                            vm.performChecked({ok->busy=false;line=null;result=null;image=null;c.say(if(ok)"Saved · review in Medicines" else "Saved · check alarms");go("meds")}){
                                val token=storeFile(c,ByteArrayOutputStream().apply{b.compress(Bitmap.CompressFormat.PNG,100,this)}.toByteArray())
                                try {atomic {
                                    check(dao.medicines().first().none{it.profileId==m.profileId && !it.deleted && it.id!=m.id && keyName(it.name)==keyName(m.name)})
                                    val id=save(m,schedules,old?.stock)
                                    put(Entry(profileId=m.profileId,kind="Document",title="Reviewed · "+m.name,day=day)
                                        .with("Category","Prescription").with("Files",token).with("Medicine IDs",id.toString())
                                        .with("Notes",src.text+"\n"+issues+"\nVerified · "+v.joinToString(" · ")))
                                }}catch(e:Exception){vaultFile(c,token).delete();throw e}
                            }
                        }
                    }
                }
            }
        }
        Link("Privacy & AI transparency"){go("privacyAI")}
    }}
    LaunchedEffect(vm){vm.messages.collect{busy=false}}
}

