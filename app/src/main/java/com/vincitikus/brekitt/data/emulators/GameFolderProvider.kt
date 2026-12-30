package com.vincitikus.brekitt.data.emulators

import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.DocumentsProvider
import android.webkit.MimeTypeMap
import com.vincitikus.brekitt.data.download.RomStorage
import com.vincitikus.brekitt.data.extras.ExtraFolders
import com.vincitikus.brekitt.data.extras.ExtraKind
import com.vincitikus.brekitt.data.systems.FileNameTags
import java.io.File
import java.io.FileNotFoundException

/**
 * Lets an emulator read a game together with the files beside it, such as the tracks a cue sheet
 * names, which the address of a single file cannot lead to.
 *
 * An emulator only gets the one folder it was given leave for in [share], and only to read. A
 * document's ID is its path, because emulators put "/name" behind one to reach its neighbour. It
 * has no roots, so it does not show up in Android's file picker.
 *
 * Eden and its relatives take the updates and DLC that lie straight beside the game. RomM's layout
 * has them one level down, in "update" and "dlc", so the list of a game's folder names those files
 * too. A game of a single file is shown inside the folder of its name, where its extras are.
 */
class GameFolderProvider : DocumentsProvider() {
    override fun onCreate() = true

    override fun queryRoots(projection: Array<out String>?): Cursor = MatrixCursor(projection ?: arrayOf(DocumentsContract.Root.COLUMN_ROOT_ID))

    override fun queryDocument(documentId: String, projection: Array<out String>?): Cursor =
        MatrixCursor(projection ?: Columns).also { it.add(existing(documentId), documentId) }

    override fun queryChildDocuments(parentDocumentId: String, projection: Array<out String>?, sortOrder: String?): Cursor =
        MatrixCursor(projection ?: Columns).also { rows ->
            val folder = existing(parentDocumentId)
            (folder.listFiles().orEmpty().sortedBy { it.name } + extras(folder)).forEach { rows.add(it, it.path) }
        }

    /** The packed updates and DLC in the game's folder [folder]. An unpacked one is no use as single files. */
    private fun extras(folder: File): List<File> = ExtraFolders.of(folder).flatMap { kind ->
        kind.walkTopDown().maxDepth(3).onEnter { !ExtraKind.isUnpacked(listOf(it.name)) }
            .filter { it.isFile && !it.name.startsWith(".") && !RomStorage.isPartial(it.name) }.sortedBy { it.path }.toList()
    }

    override fun openDocument(documentId: String, mode: String, signal: CancellationSignal?): ParcelFileDescriptor {
        if (mode != "r") throw FileNotFoundException("Games are shared for reading only")
        return ParcelFileDescriptor.open(existing(documentId), ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun getDocumentType(documentId: String): String = type(existing(documentId))

    /** Android asks this before every access, so a path that climbs out of the shared folder is refused here. */
    override fun isChildDocument(parentDocumentId: String, documentId: String): Boolean = pathBetween(parentDocumentId, documentId) != null

    override fun findDocumentPath(parentDocumentId: String?, childDocumentId: String): DocumentsContract.Path =
        DocumentsContract.Path(null, pathBetween(parentDocumentId ?: childDocumentId, childDocumentId) ?: throw FileNotFoundException(childDocumentId))

    /** The IDs from [parent] down to [child], both included. Null when [child] is not inside [parent]. */
    private fun pathBetween(parent: String, child: String): List<String>? {
        val top = File(parent).canonicalFile
        val steps = generateSequence(File(child).canonicalFile) { it.parentFile }.takeWhile { it != top }.toList()
        if (steps.lastOrNull()?.let { it.parentFile != top } == true) return null
        return listOf(parent) + steps.asReversed().map { parent + it.path.removePrefix(top.path) }
    }

    private fun existing(documentId: String): File = File(documentId).takeIf { it.exists() } ?: besideItsFolder(File(documentId)) ?: throw FileNotFoundException(documentId)

    /** "Game/Game.nsp" stands for "Game.nsp" when the folder has only the game's updates and DLC. No other file can be reached this way. */
    private fun besideItsFolder(file: File): File? {
        val folder = file.parentFile?.takeIf { it.name == FileNameTags.stripExtension(file.name) } ?: return null
        return File(folder.parentFile, file.name).takeIf { it.isFile && ExtraFolders.of(folder).isNotEmpty() }
    }

    private fun type(file: File): String = if (file.isDirectory) Document.MIME_TYPE_DIR else
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase()) ?: "application/octet-stream"

    private fun MatrixCursor.add(file: File, documentId: String) {
        val row = newRow()
        for (column in columnNames) row.add(
            column,
            when (column) {
                Document.COLUMN_DOCUMENT_ID -> documentId
                Document.COLUMN_DISPLAY_NAME -> file.name
                Document.COLUMN_MIME_TYPE -> type(file)
                Document.COLUMN_SIZE -> file.length()
                Document.COLUMN_LAST_MODIFIED -> file.lastModified()
                Document.COLUMN_FLAGS -> 0
                else -> null
            },
        )
    }

    companion object {
        private val Columns = arrayOf(
            Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE,
            Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED, Document.COLUMN_FLAGS,
        )

        /** The address of [file] for [packageName], which may from now on read the folder it is in. */
        fun share(context: Context, packageName: String, file: File): Uri {
            val folder = DocumentsContract.buildTreeDocumentUri(context.packageName + ".games", file.parent)
            runCatching {
                context.grantUriPermission(packageName, folder, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION)
            }
            return DocumentsContract.buildDocumentUriUsingTree(folder, file.path)
        }
    }
}
