package com.vincitikus.brekitt.data.library

import com.vincitikus.brekitt.data.download.RomStorage
import com.vincitikus.brekitt.data.emulators.IisuShortcuts
import com.vincitikus.brekitt.data.extras.ExtraFolders
import com.vincitikus.brekitt.data.settings.AppSettings
import com.vincitikus.brekitt.data.settings.SettingsRepository
import com.vincitikus.brekitt.data.systems.FileNameTags
import com.vincitikus.brekitt.data.systems.GameName
import com.vincitikus.brekitt.data.systems.SystemCatalog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Knows which games are on this device by looking at the ROM folders, so games copied there by
 * hand count as installed too.
 */
class InstalledIndex(private val settings: SettingsRepository, private val scope: CoroutineScope) {

    /** The file names found in each system's folder at one moment. */
    class Snapshot internal constructor(private val folders: Map<String, Names>, private val resolve: (String) -> String) {
        internal class Names(val exact: Set<String>, val bases: Set<String>, games: List<Pair<String, GameName>> = emptyList()) {
            /** The games by what two names of one game share: the title, and the ID. */
            private val byTitle = games.groupBy { it.second.title }
            private val byId = games.filter { it.second.id != null }.groupBy { it.second.id }

            fun like(name: GameName): List<Pair<String, GameName>> =
                (byTitle[name.title].orEmpty() + name.id?.let { byId[it] }.orEmpty()).distinctBy { it.first }
        }

        fun has(system: String, fileName: String): Boolean = find(system, fileName) != null

        /** The name under which the game [fileName] is here, by the rules of [RomStorage.findInstalled]; null when it is not. */
        fun find(system: String, fileName: String, siblings: List<String> = emptyList()): String? {
            val names = folders[resolve(system)] ?: return null
            if (RomStorage.matchName(fileName) in names.exact || RomStorage.matchName(FileNameTags.stripExtension(fileName)) in names.bases) return fileName
            val like = names.like(GameName.of(fileName)).ifEmpty { return null }
            return RomStorage.sameGame(fileName, siblings, like, { it.first }) { it.second }?.first
        }

        companion object {
            val Empty = Snapshot(emptyMap()) { it }
        }
    }

    private val _snapshot = MutableStateFlow(Snapshot.Empty)
    val snapshot: StateFlow<Snapshot> = _snapshot.asStateFlow()
    private val lock = Mutex()

    init {
        scope.launch {
            // Rescan when the ROM folder or a system's folder name changes.
            settings.settings
                .map { Triple(it.prefs.romRoot, it.prefs.systems, it.prefs.suggestedFolders) }
                .distinctUntilChanged()
                .collectLatest { refreshNow() }
        }
    }

    fun refresh() {
        scope.launch { refreshNow() }
    }

    suspend fun refreshNow() = lock.withLock {
        val current = settings.current
        _snapshot.value = withContext(Dispatchers.IO) { scan(current) }
    }

    /** What [dir] holds besides unfinished downloads, the shortcuts made for iiSU, and folders with only updates and DLC. */
    private fun games(dir: File): List<String>? =
        dir.list()?.filterNot { RomStorage.isPartial(it) || IisuShortcuts.isShortcut(File(dir, it)) || ExtraFolders.isWithoutGame(File(dir, it)) }

    private fun scan(current: AppSettings): Snapshot {
        fun names(dir: File, system: String?): Snapshot.Names? {
            val children = games(dir) ?: return null
            return Snapshot.Names(
                exact = children.mapTo(HashSet()) { RomStorage.matchName(it) },
                bases = children.mapNotNullTo(HashSet()) { RomStorage.baseOf(File(dir, it), system) },
                games = children.map { File(dir, it) }.filter { RomStorage.isGame(it, system) }.map { it.name to GameName.of(it.name) },
            )
        }
        val folders = buildMap {
            current.romRoot.listFiles()?.filter(File::isDirectory)?.forEach { dir -> names(dir, SystemCatalog.find(dir.name)?.slug)?.let { put(dir.name.lowercase(), it) } }
        }
        // A console whose games are in a folder of their own is listed under its own name, which no folder can have.
        val own = current.prefs.systems.keys.mapNotNull { system -> RomStorage.ownDir(current, system)?.let { system to it } }.toMap()
        val all = folders + own.mapNotNull { (system, dir) ->
            names(dir, system)?.let { "/$system" to it }
        }
        return Snapshot(all) { system -> if (system in own) "/$system" else RomStorage.safeName(RomStorage.folderName(current, system)).lowercase() }
    }
}
