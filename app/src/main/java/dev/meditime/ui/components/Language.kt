package dev.meditime.ui.components

import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import dev.meditime.R
import dev.meditime.ui.theme.LocalOptions

private val dictionaries=java.util.concurrent.ConcurrentHashMap<String,Map<String,String>>()
@Composable fun tr(value:String):String {
    val language=LocalOptions.current.get("Interface","English")
    return translate(LocalContext.current,language,value)
}
fun translate(c:android.content.Context,language:String,value:String):String {
    val resources=c.resources
    if(language=="English") return value
    val dict=dictionaries.getOrPut(language) {
        val ids=if(language=="Hindi")R.array.phrases_hi else R.array.phrases_te
        resources.getStringArray(R.array.phrases_en).zip(resources.getStringArray(ids)).toMap()
    }
    return dict[value] ?: value
}