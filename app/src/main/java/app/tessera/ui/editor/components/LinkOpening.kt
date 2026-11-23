package app.tessera.ui.editor.components

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import app.tessera.R

/**
 * Opens a web address of a note (link spec §4.3): `ACTION_VIEW` in a `try/catch`, no `resolveActivity` (that needs a `<queries>` in the manifest).
 * The editor has no snackbar and the global one is not touched: a failure is a [Toast].
 */
internal fun openWebLink(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, R.string.link_open_failed, Toast.LENGTH_LONG).show()
    }
}
