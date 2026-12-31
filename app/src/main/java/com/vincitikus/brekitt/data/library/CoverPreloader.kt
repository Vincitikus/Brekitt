package com.vincitikus.brekitt.data.library

import com.vincitikus.brekitt.data.art.ArtStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

data class CoverProgress(val running: Boolean = false, val done: Int = 0, val failed: Int = 0, val total: Int = 0)

/** Puts every game's cover on the device, so all of them show at once and without a connection. Those already there are passed over. */
class CoverPreloader(private val library: LibraryRepository, private val art: () -> ArtStore, private val scope: CoroutineScope) {
    private val _progress = MutableStateFlow(CoverProgress())
    val progress: StateFlow<CoverProgress> = _progress.asStateFlow()
    private var job: Job? = null

    fun start() {
        if (job?.isActive == true) return
        val urls = library.library.value?.games?.mapNotNull { it.coverUrl }?.distinct().orEmpty()
        _progress.value = CoverProgress(running = true, total = urls.size)
        job = scope.launch {
            val gate = Semaphore(6)
            urls.map { url ->
                launch {
                    gate.withPermit {
                        val ok = art().keep(url)
                        _progress.update { if (ok) it.copy(done = it.done + 1) else it.copy(failed = it.failed + 1) }
                    }
                }
            }.forEach { it.join() }
            _progress.update { it.copy(running = false) }
        }
    }

    fun cancel() {
        job?.cancel()
        _progress.update { it.copy(running = false) }
    }
}
