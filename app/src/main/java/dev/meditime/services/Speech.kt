package dev.meditime.services

import android.content.Context
import android.speech.tts.TextToSpeech
import android.widget.Toast
import dev.meditime.settings.Options

class Speech(private val c: Context) {
    private var engine: TextToSpeech?=null
    fun stop() { engine?.stop(); engine?.shutdown(); engine=null }
    fun speak(p: Options, details: String="") {
        stop()
        val language=p.get("Language","English")
        val (code,message)=when(language) {
            "Hindi" -> "hi" to "आपकी दवा का समय हो गया है।"
            "Telugu" -> "te" to "మీ మందుల సమయం అయింది."
            else -> "en" to "It is time to take your medicine."
        }
        var created: TextToSpeech?=null
        created=TextToSpeech(c) { status ->
            val t=created
            if(t!=null && engine===t) {
                val voice=if(status==TextToSpeech.SUCCESS) t.voices?.firstOrNull {
                    it.locale.language==code && !it.isNetworkConnectionRequired && "notInstalled" !in it.features.orEmpty()
                } else null
                if(voice==null || t.setVoice(voice)!=TextToSpeech.SUCCESS) {
                    Toast.makeText(c,"Install an offline $language voice. Sound reminders remain available.",Toast.LENGTH_LONG).show()
                } else {
                    t.setSpeechRate(p.get("Speed","1.0").toFloat())
                    t.speak("$message $details",TextToSpeech.QUEUE_FLUSH,null,"medicine")
                }
            }
        }
        engine=created
    }
}
