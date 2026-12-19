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

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import androidx.compose.ui.graphics.asImageBitmap
import com.google.zxing.*
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.*
import java.util.UUID

const val PREFIX="meditime:v2:"
fun medicineToken(text:String):String? {
    if(!text.startsWith(PREFIX) || text.length!=PREFIX.length+36)return null
    val raw=text.removePrefix(PREFIX)
    return runCatching {UUID.fromString(raw).takeIf { it.version()==4 && it.toString()==raw }?.toString()}.getOrNull()
}
fun qr(raw:String):Bitmap {
    val matrix=QRCodeWriter().encode(raw,BarcodeFormat.QR_CODE,640,640,
        mapOf(EncodeHintType.MARGIN to 4,EncodeHintType.CHARACTER_SET to "UTF-8"))
    return Bitmap.createBitmap(IntArray(640*640){if(matrix[it%640,it/640]) 0xff000000.toInt() else -1},640,640,Bitmap.Config.ARGB_8888)
}
fun decode(image:Bitmap):String {
    val pixels=IntArray(image.width*image.height)
    image.getPixels(pixels,0,image.width,0,0,image.width,image.height)
    return QRCodeReader().decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(image.width,image.height,pixels)))).text
}
fun labelSheet(raw:String,width:Int,height:Int):ByteArray {
    require(width in 20..190 && height in 20..275)
    val w=width*72f/25.4f;val h=height*72f/25.4f
    val matrix=QRCodeWriter().encode(raw,BarcodeFormat.QR_CODE,1,1,mapOf(EncodeHintType.MARGIN to 4))
    val ink=Paint()
    val unit=minOf(w,h)/matrix.width
    val out=java.io.ByteArrayOutputStream()
    val pdf=PdfDocument()
    try {
        val page=pdf.startPage(PdfDocument.PageInfo.Builder(595,842,1).create())
        repeat((555/w).toInt()){ x-> repeat((802/h).toInt()){ y->
            val left=20+x*w+(w-unit*matrix.width)/2
            val top=20+y*h+(h-unit*matrix.height)/2
            for(i in 0 until matrix.width) for(j in 0 until matrix.height) if(matrix[i,j])
                page.canvas.drawRect(left+i*unit,top+j*unit,left+(i+1)*unit,top+(j+1)*unit,ink)
        }}
        pdf.finishPage(page);pdf.writeTo(out)
    } finally {pdf.close()}
    return out.toByteArray()
}
@Composable fun Labels(vm:Model,s:State,id:Long) {
    val medicine=s.data.meds.find {it.id==id && !it.deleted} ?: return
    LaunchedEffect(id) {
        if(medicine.token.isBlank())vm.perform {atomic {
            val m=checkNotNull(dao.medicine(id))
            if(m.token.isEmpty())dao.update(m.copy(token=UUID.randomUUID().toString()))
        }}
    }
    if(medicine.token.isBlank())return
    val raw=PREFIX+medicine.token
    var w by rememberSaveable {mutableStateOf("25")}
    var h by rememberSaveable {mutableStateOf("25")}
    var pdf by remember(w,h){mutableStateOf<ByteArray?>(null)}
    val scope=rememberCoroutineScope()
    Page {
        Title("Medicine label")
        Text(medicine.name)
        Image(remember(raw){qr(raw).asImageBitmap()},"Private medicine identifier",Modifier.size(220.dp))
        Hint("Contains a random identifier only. Print A4 at 100% without scaling.")
        Choices(listOf("25×25","40×25","50×30"),"$w×$h"){w=it.substringBefore("×");h=it.substringAfter("×")}
        Field("Width in mm",w){w=it};Field("Height in mm",h){h=it}
        Action("Preview A4 sheet",w.toIntOrNull() in 20..190 && h.toIntOrNull() in 20..275) {
            scope.launch {pdf=withContext(Dispatchers.Default){labelSheet(raw,w.toInt(),h.toInt())}}
        }
        pdf?.let {PdfPreview(it)}
    }
}
@Composable fun Scan(s:State,go:Open) {
    val c=LocalContext.current;val scope=rememberCoroutineScope()
    var file by rememberSaveable {mutableStateOf("")}
    fun scan(uri:Uri) {
        scope.launch {
            val token=runCatching {withContext(Dispatchers.IO) {
                medicineToken(decode(bitmap(c.contentResolver.openInputStream(uri)!!.use {it.limited(20000000)})))
            }}.getOrNull()
            val found=s.data.meds.find {it.token==token && !it.deleted}
            if(found==null)c.say("No matching label for this profile") else go("detail/"+found.id)
        }
    }
    val read=rememberLauncherForActivityResult(ActivityResultContracts.GetContent()){ it?.let(::scan) }
    val camera=rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()){if(it)scan(fileUri(c,java.io.File(file)))}
    Page {
        Title("Scan medicine")
        Hint("Take a clear photo of the whole QR label. Only labels matching this profile open.")
        Action("Photograph label"){runCatching {val f=outgoing(c,".jpg");file=f.absolutePath;camera.launch(fileUri(c,f))}.onFailure {c.say("No camera available")}}
        Link("Choose QR image"){read.launch("image/*")}
    }
}
@Composable fun Contacts(profile:Profile) {
    val c=LocalContext.current
    val contacts=profile["Emergency contacts"].split(",").map {it.trim()}.filter {it.isNotBlank()}
    if(contacts.isEmpty()) Hint("Add emergency numbers in profile details.")
    contacts.forEachIndexed {i,n->
        Link(if(i==0)"Primary · $n" else n,Icons.Rounded.Call){
            runCatching {c.startActivity(Intent(Intent.ACTION_DIAL,Uri.fromParts("tel",n,null)))}.onFailure {c.say("Dialer unavailable")}
        }
    }
}
@Composable fun Emergency(s:State,go:Open) {
    val p=s.owner
    val options=linkedMapOf("Name" to p.name,"Blood group" to p["Blood group"],"Allergies" to p["Allergies"],
        "Medical conditions" to p["Medical conditions"],"Emergency contacts" to p["Emergency contacts"],"Preferred hospital" to p["Preferred hospital"],
        "Medicines" to s.data.meds.filter {it.active && (it.end ?: Long.MAX_VALUE)>=s.today}.joinToString {it.name+" "+it.strength+" "+it.dosage},
        "Updated" to s.today.iso()).filterValues {it.isNotBlank()}
    var selected by remember {mutableStateOf(emptyList<String>())}
    val raw=options.filterKeys {it in selected}.map {it.key+" "+it.value}.joinToString("\n")
    var confirm by remember(raw){mutableStateOf(false)}
    var allowed by remember(raw){mutableStateOf(false)}
    var photo by remember {mutableStateOf(false)}
    Page {
        Title("Emergency card")
        Contacts(p)
        Link("Edit profile and contacts"){go("person/"+p.id)}
        Heading("Choose what to display")
        options.forEach { (k,_) -> FilterChip(k in selected,{selected=if(k in selected)selected-k else selected+k},{Text(k)}) }
        if(p["Photo"].isNotEmpty()) FilterChip(photo,{photo=!photo},{Text("Show photo on screen")})
        Panel {
            if(photo) Photo(p["Photo"],true)
            Text(raw.ifBlank {"No fields selected"})
        }
        if(raw.isNotBlank()) {
            val tooLong=raw.toByteArray().size>650
            if(tooLong) Hint("Select fewer fields for a readable QR code.")
            Action("Create emergency QR",!tooLong){confirm=true}
            if(confirm) Confirm("Include selected details?","Anyone scanning the printed QR can read this information offline.",{confirm=false}){allowed=true}
            if(allowed)Image(remember(raw){qr(raw).asImageBitmap()},"Emergency QR",Modifier.fillMaxWidth().aspectRatio(1f))
            Heading("Wallet PDF · selected text")
            PdfPreview(remember(raw){reportPdf("Emergency",raw.lines(),243,153)})
        }
    }
}