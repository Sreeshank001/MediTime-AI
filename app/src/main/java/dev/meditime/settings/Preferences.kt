package dev.meditime.settings

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.*
import kotlinx.coroutines.flow.*

private val Context.store by preferencesDataStore("options")
data class Options(val values: Map<String,String> = emptyMap()) {
    fun get(key: String, default: String = "") = values[key] ?: default
    fun flag(key: String, default: Boolean = false) = get(key, default.toString()).toBoolean()
    fun number(key: String, default: Int) = get(key).toIntOrNull() ?: default
    val basis get()=get("Fixed zone").takeIf {it.isNotBlank()}?.let(java.time.ZoneId::of) ?: java.time.ZoneId.systemDefault()
    val grace get() = number("Grace", 60)
    val duration get() = number("Duration", 60)
    val interval get() = number("Repeat", 5)
    val repeats get() = number("Count", 2)
    val large get() = flag("Elderly")
    val privacy get() = flag("Private", true)
}
@Singleton class PreferencesStore @Inject constructor(@ApplicationContext c: Context) {
    private val store = c.store
    val flow = store.data.map { p -> Options(p.asMap().entries.associate { it.key.name to it.value.toString() }) }
    suspend fun set(key: String, value: String) { store.edit { it[stringPreferencesKey(key)] = value } }
    suspend fun replace(values:Map<String,String>) {
        store.edit {p->p.clear();values.forEach { (key,value)->p[stringPreferencesKey(key)]=value }}
    }
    suspend fun clear() { store.edit { it.clear() } }
}
