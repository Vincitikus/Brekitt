package com.vincitikus.brekitt.ui.library

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.pluralStringResource
import com.vincitikus.brekitt.R
import com.vincitikus.brekitt.ui.components.ConfirmDialog
import com.vincitikus.brekitt.ui.str

/**
 * Asks before [count] games are put in the download queue. With [wholeList] the games are all that
 * the sources have for this list, which can be a lot, so a second popup asks again and only its
 * answer calls [onDownload].
 */
@Composable
fun DownloadAllDialog(count: Int, wholeList: Boolean, onDownload: () -> Unit, onDismiss: () -> Unit) {
    var sure by remember { mutableStateOf(false) }
    if (!sure) ConfirmDialog(
        str(R.string.download_all),
        pluralStringResource(R.plurals.download_all_confirm, count, count),
        str(R.string.action_download),
        onConfirm = { if (wholeList && count > 0) sure = true else onDownload() },
        onDismiss = onDismiss,
    )
    // The press that answered the first popup cannot answer this one.
    else ConfirmDialog(
        str(R.string.reset_sure_title), str(R.string.download_all_sure), str(R.string.action_download),
        onConfirm = onDownload, onDismiss = onDismiss,
    )
}
