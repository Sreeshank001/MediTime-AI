package dev.meditime.scan
import android.graphics.Bitmap
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.*
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.meditime.family.*
import dev.meditime.ui.components.*

@Composable fun Capture(cancel:()->Unit,accept:(Bitmap)->Unit){
    val c=LocalContext.current
    val owner=LocalLifecycleOwner.current
    val view=remember{PreviewView(c)}
    val capture=remember{ImageCapture.Builder().build()}
    val executor=ContextCompat.getMainExecutor(c)
    var ready by remember{mutableStateOf(false)}
    DisposableEffect(owner){
        var active=true
        val future=ProcessCameraProvider.getInstance(c)
        future.addListener({
            if(active)runCatching {
                val preview=androidx.camera.core.Preview.Builder().build()
                preview.setSurfaceProvider(view.surfaceProvider)
                future.get().bindToLifecycle(owner,CameraSelector.DEFAULT_BACK_CAMERA,preview,capture)
                ready=true
            }.onFailure{c.say("Camera unavailable. Import a photo instead.")}
        },executor)
        onDispose{active=false;if(future.isDone)runCatching{future.get().unbindAll()}}
    }
    Page {
        AndroidView({view},Modifier.fillMaxWidth().height(380.dp))
        Action("Capture page",ready){
            ready=false
            val f=outgoing(c,".jpg")
            capture.takePicture(ImageCapture.OutputFileOptions.Builder(f).build(),executor,object:ImageCapture.OnImageSavedCallback{
                override fun onImageSaved(result:ImageCapture.OutputFileResults){
                    try{accept(bitmap(f.readBytes()))}catch(e:Exception){ready=true;c.say("Retake photo")}finally{f.delete()}
                }
                override fun onError(exception:ImageCaptureException){f.delete();ready=true;c.say("Retake photo")}
            })
        }
        Link("Cancel"){cancel()}
    }
}
