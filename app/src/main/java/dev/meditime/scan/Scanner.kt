package dev.meditime.scan

import android.graphics.*
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.google.android.gms.tasks.Tasks
import dev.meditime.data.entities.*
import dev.meditime.domain.usecases.*
import java.time.*
import java.util.concurrent.TimeUnit

data class SourceRegion(val text:String,val box:Rect?)
data class ExtractionResult(val lines:List<SourceRegion>,val quality:String)
fun recognize(image:Bitmap):ExtractionResult {
    val small=Bitmap.createScaledBitmap(image,300,200,true)
    var edges=0
    var dark=0
    for(y in 0 until 200)for(x in 1 until 300){
        val v=Color.green(small.getPixel(x,y))
        if(v<120) dark++
        if(kotlin.math.abs(v-Color.green(small.getPixel(x-1,y)))>70) edges++
    }
    val client=TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    try {
        val output=Tasks.await(client.process(InputImage.fromBitmap(image,0)),40,TimeUnit.SECONDS)
        val lines=output.textBlocks.flatMap {it.lines}.sortedBy {it.boundingBox?.top}
        return ExtractionResult(lines.map {SourceRegion(it.text,it.boundingBox)},when{
            dark<40 || edges<50 -> "Low detail or glare. Retake if unclear."
            lines.isEmpty()->"No printed text found. Retake."
            else->"Check for missing edges and OCR errors."
        })
    } finally {client.close()}
}
val fields=listOf("Medicine","Strength","Dose with unit","Times per day","Times (HH:mm, comma separated)","Days","Food instructions")
fun extract(text:String):List<String> {
    fun find(pattern:String):MatchResult? {
        val hit=Regex(pattern,RegexOption.IGNORE_CASE).findAll(text).toList().singleOrNull() ?: return null
        val before=text.take(hit.range.first).trimEnd()
        if(before.lastOrNull() in listOf('.',',','/','-','–','—','+','½') || before.endsWith(" to"))return null
        if(text.drop(hit.range.last+1).trimStart().startsWith("/"))return null
        return hit
    }
    val strength=find("""\b\d+(?:\.\d+)?\s*(?:mcg|mg|g|ml)\b""")
    val dose=find("""\b\d+(?:\.\d+)?\s+(?:tablets?|capsules?|puffs?|drops?|units?)\b""")
    val freq=Regex("""\b(once|twice|three times)\s+daily\b""",RegexOption.IGNORE_CASE).findAll(text).toList().singleOrNull()
    return listOf(strength?.let{text.take(it.range.first).trim().trimEnd('|','-').trim()}.orEmpty(),
        strength?.value.orEmpty(),dose?.value.orEmpty(),
        when(freq?.groupValues?.get(1)?.lowercase()){"once"->"1";"twice"->"2";"three times"->"3";else->""},
        Regex("""\b(?:[01]\d|2[0-3]):[0-5]\d\b""").findAll(text).joinToString(","){it.value},
        find("""\b(\d+)\s+days?\b""")?.groupValues?.get(1).orEmpty(),
        find("""(before|after|with) (food|meals)""")?.value.orEmpty())
}
fun keyName(s:String)=s.lowercase().filter{it.isLetterOrDigit()}
fun distance(a:String,b:String):Int {
    var r=IntArray(b.length+1){it}
    for(i in a.indices){
        val next=IntArray(b.length+1)
        next[0]=i+1
        for(j in b.indices)next[j+1]=minOf(next[j]+1,r[j+1]+1,r[j]+if(a[i]==b[j])0 else 1)
        r=next
    }
    return r.last()
}
fun times(v:List<String>)=v[4].split(",").map { LocalTime.parse(it.trim()).toSecondOfDay()/60 }
fun valid(v:List<String>)=runCatching {
    v[0].isNotBlank() && v[1].matches(Regex("""(?i)\d+(\.\d+)?\s*(mg|mcg|g|ml)""")) &&
    v[1].first {it.isDigit()} in '0'..'9' && Regex("""[\d.]+""").find(v[1])!!.value.toDouble()>0 &&
    v[2].matches(Regex("""\d+(\.\d+)? +[a-zA-Z]+""")) && (units(v[2].substringBefore(" "))?:0)>0 &&
    v[3].toInt() in 1..12 && times(v).distinct().size==v[3].toInt() && times(v).size==v[3].toInt() &&
    v[4].split(",").all{it.trim().length==5} && v[5].toInt() in 1..3650 && v[6].isNotBlank()
}.getOrDefault(false)
fun differences(old:List<String>,updated:List<String>)=fields.indices.filter {
    old[it].lowercase().replace(" ","")!=updated[it].lowercase().replace(" ","")
}.map {fields[it]+" · "+old[it]+" → "+updated[it]}
fun packageResult(text:String,name:String,strength:String):String {
    val raw=extract(text)
    return when{
        raw[0].isBlank() || strength.isBlank()->"Insufficient information"
        keyName(raw[0])!=keyName(name)->"Possible name mismatch"
        raw[1].lowercase().replace(" ","")!=strength.lowercase().replace(" ","")->"Possible strength mismatch"
        else->"Printed name and strength match the record"
    }
}

