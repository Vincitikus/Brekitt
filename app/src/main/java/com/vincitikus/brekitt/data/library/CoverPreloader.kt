package com.vincitikus.brekitt.data.library

import com.vincitikus.brekitt.data.art.ArtStore
import com.vincitikus.brekitt.data.art.ArtStore.Kept
import com.vincitikus.brekitt.data.util.AppLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger

/** A picture that should be on the device. [fetch] puts it there, wherever it has to look for it; [id] tells it from others. */
class Wanted(val id: String, val fetch: suspend (ArtStore) -> Kept = { it.keep(id) })

data class CoverProgress(val running: Boolean = false, val done: Int = 0, val failed: Int = 0, val total: Int = 0)

/**
 * Puts the art of every game on the device, so all of it shows at once and without a connection. What is already there is passed over.
 * [between] runs now and then while it goes on, and at the end. [rest] runs before each picture and may hold it back.
 */
class CoverPreloader(
    private val wanted: suspend () -> List<Wanted>, private val art: () -> ArtStore, private val scope: CoroutineScope,
    private val rest: suspend () -> Unit = {}, private val between: suspend () -> Unit = {},
) {
    private val _progress = MutableStateFlow(CoverProgress())
    val progress: StateFlow<CoverProgress> = _progress.asStateFlow()
    private val lock = Mutex()
    @Volatile private var job: Job? = null

    fun start() {
        scope.launch { fill() }
    }

    /** Returns when all are there, the room for pictures is used up, the server is gone, or someone cancelled. */
    suspend fun fill() {
        if (!lock.tryLock()) return
        try {
            _progress.value = CoverProgress(running = true)
            coroutineScope { job = launch { fetchAll() } }
            between()
        } finally {
            job = null
            _progress.update { it.copy(running = false) }
            lock.unlock()
        }
    }

    fun cancel() {
        job?.cancel()
    }

    private suspend fun fetchAll() {
        val seen = HashSet<String>()
        val failuresInARow = AtomicInteger()
        val count = AtomicInteger()
        while (true) {
            // Asked again after each round: a sync may have brought in more games meanwhile.
            val queue = ConcurrentLinkedQueue(wanted().filter { seen.add(it.id) })
            if (queue.isEmpty()) return
            _progress.update { it.copy(total = it.total + queue.size) }
            coroutineScope {
                repeat(Parallel) {
                    launch {
                        while (failuresInARow.get() < GiveUpAfter && art().hasRoom) {
                            rest()
                            val kept = (queue.poll() ?: break).fetch(art())
                            if (kept == Kept.Failed) failuresInARow.incrementAndGet() else failuresInARow.set(0)
                            if (count.incrementAndGet() % 100 == 0) between()
                            _progress.update { if (kept == Kept.Saved) it.copy(done = it.done + 1) else it.copy(failed = it.failed + 1) }
                        }
                    }
                }
            }
            if (queue.isNotEmpty()) {
                AppLog.info("Art", "Stopped fetching art with ${queue.size} to go: " + if (art().hasRoom) "the server does not answer" else "the room for pictures is used up")
                return
            }
        }
    }

    private companion object {
        /** Few enough that games download and the server answers as usual. */
        const val Parallel = 4
        const val GiveUpAfter = 20
    }
}
