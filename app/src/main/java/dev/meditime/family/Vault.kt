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
import android.graphics.*
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.security.keystore.*
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.gestures.*
import androidx.core.content.FileProvider
import java.io.File
import java.security.KeyStore
import javax.crypto.*
import javax.crypto.spec.GCMParameterSpec
import java.util.UUID

@Synchronized fun privateKey(alias:String):SecretKey {
    val ks=KeyStore.getInstance("AndroidKeyStore").apply {load(null)}
    (ks.getKey(alias,null) as? SecretKey)?.let {return it}
    return KeyGenerator.getInstance("AES","AndroidKeyStore").run {
        init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        generateKey()
    }
}
fun seal(key:SecretKey,bytes:ByteArray):ByteArray=Cipher.getInstance("AES/GCM/NoPadding").run {
    init(Cipher.ENCRYPT_MODE,key)
    iv+doFinal(bytes)
}
fun unseal(key:SecretKey,bytes:ByteArray):ByteArray=Cipher.getInstance("AES/GCM/NoPadding").run {
    require(bytes.size>=28)
    init(Cipher.DECRYPT_MODE,key,GCMParameterSpec(128,bytes,0,12))
    doFinal(bytes,12,bytes.size-12)
}
fun vaultFile(c:Context,id:String):File {
    require(id.matches(Regex("[a-f0-9-]{36}")))
    return File(c.filesDir,"vault-$id")
}
fun storeFile(c:Context,bytes:ByteArray):String {
    require(bytes.size in 1..20000000)
    val id=UUID.randomUUID().toString()
    vaultFile(c,id).writeBytes(seal(privateKey("documents"),bytes))
    return id
}
fun readFile(c:Context,id:String)=unseal(privateKey("documents"),vaultFile(c,id).readBytes())
fun outgoing(c:Context,suffix:String)=File.createTempFile("meditime-",suffix,File(c.cacheDir,"out").apply {mkdirs()})
fun fileUri(c:Context,file:File)=FileProvider.getUriForFile(c,c.packageName+".files",file)
fun share(c:Context,file:File,mime:String) {
    val send=Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM,fileUri(c,file))
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    c.startActivity(Intent.createChooser(send,"Share a copy"))
}
fun Context.say(s:String)=Toast.makeText(this,s,Toast.LENGTH_LONG).show()
fun ByteArray.pdf()=size>5 && copyOfRange(0,5).decodeToString()=="%PDF-"
fun bitmap(bytes:ByteArray):Bitmap {
    val opts=BitmapFactory.Options().apply {inJustDecodeBounds=true}
    BitmapFactory.decodeByteArray(bytes,0,bytes.size,opts)
    require(opts.outWidth>0 && opts.outHeight>0)
    opts.inJustDecodeBounds=false
    opts.inSampleSize=1
    while(maxOf(opts.outWidth,opts.outHeight)/opts.inSampleSize>2048) opts.inSampleSize*=2
    return requireNotNull(BitmapFactory.decodeByteArray(bytes,0,bytes.size,opts))
}
fun render(c:Context,bytes:ByteArray,page:Int):Pair<Bitmap,Int> {
    if(!bytes.pdf()) return bitmap(bytes) to 1
    val temp=File.createTempFile("render",".pdf",c.cacheDir)
    try {
        temp.writeBytes(bytes)
        PdfRenderer(ParcelFileDescriptor.open(temp,ParcelFileDescriptor.MODE_READ_ONLY)).use { pdf ->
            pdf.openPage(page).use { p ->
                val scale=1700f/maxOf(p.width,p.height)
                val image=Bitmap.createBitmap((p.width*scale).toInt(),(p.height*scale).toInt(),Bitmap.Config.ARGB_8888)
                image.eraseColor(android.graphics.Color.WHITE)
                p.render(image,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                return image to pdf.pageCount
            }
        }
    } finally {temp.delete()}
}
@Composable fun Attachments(files:String,update:(String)->Unit) {
    val c=LocalContext.current
    val scope=rememberCoroutineScope()
    var busy by remember {mutableStateOf(false)}
    var path by rememberSaveable {mutableStateOf("")}
    fun add(uri:Uri,file:File?=null) {
        busy=true
        scope.launch {
            runCatching {withContext(Dispatchers.IO) {
                val bytes=c.contentResolver.openInputStream(uri)!!.use {it.limited(20000000)}
                render(c,bytes,0).first.recycle()
                storeFile(c,bytes)
            }}.onSuccess {update(listOf(files,it).filter(String::isNotBlank).joinToString(","))}
                .onFailure {c.say("Cannot open image or PDF. Limit 20 MB per file.")}
            file?.delete()
            busy=false
        }
    }
    val importer=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){it?.let {u->add(u)}}
    val camera=rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()){ok->
        if(path.isNotEmpty()) File(path).let { if(ok) add(fileUri(c,it),it) else it.delete() }
    }
    if(busy) LinearProgressIndicator() else {
        Link("Import image or PDF",Icons.Rounded.AttachFile){importer.launch(arrayOf("image/*","application/pdf"))}
        Link("Photograph page",Icons.Rounded.PhotoCamera){
            runCatching {
                val file=outgoing(c,".jpg")
                path=file.absolutePath
                camera.launch(fileUri(c,file))
            }.onFailure {c.say("Camera unavailable")}
        }
        val ids=files.split(",").filter {it.isNotBlank()}
        ids.forEachIndexed { i,id ->
            var show by remember(id) {mutableStateOf(false)}
            Link("Page or file "+(i+1)){show=!show}
            if(show) {
                DocumentImage(id){replacement->update(ids.map {if(it==id)replacement else it}.joinToString(","))}
                TextButton({update((ids-id).joinToString(","))}){Text("Detach")}
            }
        }
    }
}
@Composable fun DocumentImage(id:String,edit:((String)->Unit)?=null) {
    val c=LocalContext.current
    var bytes by remember(id){mutableStateOf<ByteArray?>(null)}
    LaunchedEffect(id){runCatching {withContext(Dispatchers.IO){readFile(c,id)}}.onSuccess {bytes=it}.onFailure {c.say("File unavailable")}}
    bytes?.let { ContentViewer(it,edit) }
}
@Composable fun ContentViewer(bytes:ByteArray,edit:((String)->Unit)?=null) {
    val c=LocalContext.current
    val scope=rememberCoroutineScope()
    var page by remember(bytes){mutableIntStateOf(0)}
    var image by remember(bytes,page){mutableStateOf<Pair<Bitmap,Int>?>(null)}
    var full by remember {mutableStateOf(false)}
    LaunchedEffect(bytes,page) {
        runCatching {withContext(Dispatchers.IO){render(c,bytes,page)}}.onSuccess {image=it}.onFailure {c.say("Unable to render page")}
    }
    val mime=if(bytes.pdf()) "application/pdf" else "image/*"
    val extension=if(bytes.pdf()) ".pdf" else if(bytes.getOrNull(0)==137.toByte()) ".png" else ".jpg"
    val save=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(if(bytes.pdf())mime else "application/octet-stream")){uri->
        if(uri!=null)scope.launch {runCatching {withContext(Dispatchers.IO){c.contentResolver.openOutputStream(uri,"wt")!!.use {it.write(bytes)}}}
            .onFailure {c.say("Export failed")}}
    }
    image?.let { (img,count) ->
        Image(img.asImageBitmap(),"Page "+(page+1),Modifier.fillMaxWidth().height(300.dp).clickable {full=true})
        if(full) androidx.compose.ui.window.Dialog({full=false},properties=androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth=false,securePolicy=androidx.compose.ui.window.SecureFlagPolicy.SecureOn)){
            var zoom by remember {mutableFloatStateOf(1f)}
            var offset by remember {mutableStateOf(Offset.Zero)}
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                Image(img.asImageBitmap(),"Full page",Modifier.fillMaxSize().graphicsLayer(scaleX=zoom,scaleY=zoom,translationX=offset.x,translationY=offset.y)
                    .transformable(rememberTransformableState {z,p,_ -> zoom=(zoom*z).coerceIn(1f,8f);offset+=p}))
                Button({full=false}){Text("Close")}
            }
        }
        if(count>1) Row {
            TextButton({page--},enabled=page>0){Text("Previous")}
            Text((page+1).toString()+" / $count")
            TextButton({page++},enabled=page+1<count){Text("Next")}
        }
        if(edit!=null && !bytes.pdf()) {
            fun adjust(rotate:Boolean) { scope.launch {
                runCatching {withContext(Dispatchers.IO) {
                    val w=img.width;val h=img.height
                    val edited=if(rotate)Bitmap.createBitmap(img,0,0,w,h,Matrix().apply {postRotate(90f)},true)
                        else Bitmap.createBitmap(img,w/20,h/20,w-2*(w/20),h-2*(h/20))
                    storeFile(c,java.io.ByteArrayOutputStream().apply {edited.compress(Bitmap.CompressFormat.PNG,100,this)}.toByteArray())
                }}.onSuccess(edit).onFailure {c.say("Edit failed")}
            }}
            Row { TextButton({adjust(true)}){Text("Rotate")};TextButton({adjust(false)}){Text("Crop edges 5%")} }
        }
    }
    Row {
        TextButton({save.launch("MediTime$extension")}){Text("Save copy")}
        TextButton({scope.launch {
            runCatching { val file=withContext(Dispatchers.IO){outgoing(c,extension).apply {writeBytes(bytes)}};share(c,file,mime) }
                .onFailure {c.say("Cannot share")}
        }}){Text("Share")}
    }
}