package dev.meditime.ui

import androidx.lifecycle.*
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.meditime.alarms.AlarmRecoveryManager
import dev.meditime.data.repository.*
import dev.meditime.data.entities.*
import dev.meditime.settings.*
import javax.inject.Inject
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

data class State(val data: Snapshot, val prefs: Options, val now: Long) {
    val owner get()=data.profiles.find { !it.archived && it.id==prefs.get("Owner").toLongOrNull() } ?: data.profiles.first { it.id==1L }
    fun scoped():State {
        val own=data.owned(owner.id)
        val shared=data.entries.filter {it.profileId!=owner.id && it.kind=="Batch" && it["Sharing"]=="Household" && data.profiles.any {p->p.id==it.profileId && !p.archived}}
        return copy(data=own.copy(entries=own.entries+shared))
    }
}
@HiltViewModel class Model @Inject constructor(
    val repo: Medicines, val store: PreferencesStore, val alarms: AlarmRecoveryManager
): ViewModel() {
    val messages = MutableSharedFlow<String>()
    init {viewModelScope.launch {repo.duplicate.collect {messages.emit("This dose was already recorded at "+java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault()).toLocalTime().withNano(0))}}}
    val state = combine(repo.flow, store.flow, flow {
        while(true) { emit(System.currentTimeMillis()); delay(5000) }
    }, ::State).catch { messages.emit("Unable to read local records. Reopen MediTime.") }
        .filter { it.data.profiles.any { p->p.id==1L } }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    fun perform(done: () -> Unit = {}, change: suspend Medicines.() -> Unit = {}) {
        performChecked({done()},change)
    }
    fun performChecked(done: (Boolean) -> Unit, change: suspend Medicines.() -> Unit = {}) {
        viewModelScope.launch {
            try {
                val scheduled=withContext(NonCancellable) { alarms.sync(change=change) }
                done(scheduled)
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { messages.emit("Could not finish. Check your records and repair alarms in Settings.") }
        }
    }
    fun set(key: String, value: Any) = perform { store.set(key,value.toString()) }
    fun erase() = perform { atomic {dao.wipe();dao.clearFamily();ensureMe()}; store.clear(); alarms.clear() }
}
