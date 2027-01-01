package org.fossify.phone.filedialog

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RippleConfiguration
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import java.io.File
import org.fossify.commons.extensions.baseConfig
import org.fossify.commons.helpers.MyContextWrapper
import org.fossify.commons.helpers.isRPlus
import org.fossify.commons.helpers.isTiramisuPlus
import org.fossify.phone.R

/**
 * The one file dialog, in a see-through activity of its own: the screen that asked stays in sight around it, and its answer
 * arrives there as an activity result, also when that screen was rebuilt meanwhile (the phone folded, say). This activity
 * itself is never rebuilt for a change of the screen — see its configChanges —, so what was typed and marked stays.
 *
 * Without the access to all files it asks for that first, with a word why. Where it is refused — here, or on the system's
 * page — Android's picker comes instead, now and from then on, until the access is given on the UI page.
 *
 * Opened only by the contracts in FileDialogContracts.kt.
 */
class FileDialogActivity : ComponentActivity() {
    private lateinit var mode: SkFileMode
    private var kind: SkFileKind? = null
    private var start: Uri? = null
    private var name = ""

    private var asking by mutableStateOf(false)
    private var choosing by mutableStateOf(false)
    private var onAccessPage = false
    private var leftForAccessPage = false

    private val systemPicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val at = result.data?.data
        if (result.resultCode == RESULT_OK && at != null) answer(at) else finish()
    }

    override fun attachBaseContext(newBase: Context) {
        // as BaseSimpleActivity does for every other screen
        val english = newBase.baseConfig.useEnglish && !isTiramisuPlus()
        super.attachBaseContext(if (english) MyContextWrapper(newBase).wrap(newBase, "en") else newBase)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        SkUi.load(this)

        mode = SkFileMode.valueOf(intent.getStringExtra(EXTRA_MODE)!!)
        kind = intent.getStringExtra(EXTRA_KIND)?.let(SkFileKind::valueOf)
        start = intent.getStringExtra(EXTRA_START)?.let(Uri::parse)
        name = intent.getStringExtra(EXTRA_NAME).orEmpty()
        asking = !SkFiles.allowed && savedInstanceState == null
        choosing = SkFiles.allowed
        setContent { Themed { if (asking) AskForAccess() else if (choosing) Choose() } }
    }

    override fun onStop() {
        super.onStop()
        if (onAccessPage) leftForAccessPage = true
    }

    // The system's page says nothing by itself: what was done there is seen once the app is in front again.
    override fun onStart() {
        super.onStart()
        if (!leftForAccessPage) return
        onAccessPage = false
        leftForAccessPage = false
        if (SkFiles.allowed) choosing = true else refuse()
    }

    // The colours the dialog does not name itself: the press of a finger, and words without a colour of their own.
    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun Themed(content: @Composable () -> Unit) {
        val accent = SkUi.color(SkRole.ACCENT)
        MaterialTheme(darkColorScheme(primary = accent, surface = SkUi.color(SkRole.DIALOG_GROUND), onSurface = SkUi.color(SkRole.DIALOG_TEXT))) {
            CompositionLocalProvider(
                LocalTextSelectionColors provides TextSelectionColors(accent, SkUi.color(SkRole.SELECTED_GROUND)),
                LocalRippleConfiguration provides RippleConfiguration(accent),
                LocalContentColor provides SkUi.color(SkRole.DIALOG_TEXT),
                content = content,
            )
        }
    }

    @Composable
    private fun Choose() = SkFileDialog(
        mode, SkFiles.directory(start), what = getString(intent.getIntExtra(EXTRA_WHAT, 0)), kind = kind, name = name,
        writes = { listOf(kind?.named(it) ?: it) },
        onDismiss = ::finish,
    ) { directory, names, _ ->
        val file = names.firstOrNull()?.let { if (mode == SkFileMode.SAVE) kind?.named(it) ?: it else it }
        answer(Uri.fromFile(if (file == null) directory else File(directory, file)))
    }

    @Composable
    private fun AskForAccess() = SkDialog(
        onDismiss = ::finish, wide = true,
        title = stringResource(R.string.sk_files_access), icon = Icons.Rounded.Folder, iconTint = SkUi.color(SkRole.FILE_DIRECTORY),
        buttons = {
            SkPill(stringResource(R.string.sk_files_access_no)) { refuse() }
            SkPill(stringResource(R.string.sk_files_access_yes), main = true, opens = true) {
                asking = false
                onAccessPage = true
                if (!openAccessPage()) refuse()
            }
        },
    ) { Text(stringResource(R.string.sk_files_access_why)) }

    private fun openAccessPage(): Boolean = isRPlus() && listOf(
        Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.fromParts("package", packageName, null)),
        // some builds of Android refuse the app's own page: then the list of all apps
        Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION),
    ).any { page -> runCatching { startActivity(page) }.isSuccess }

    private fun refuse() {
        asking = false
        onAccessPage = false
        noteRefused(this)
        runCatching { systemPicker.launch(systemPicker(this, mode, start, kind, name)) }.onFailure { finish() }
    }

    private fun answer(picked: Uri) {
        // as text, not as the intent's data: a "file:" address there is refused by the platform
        setResult(RESULT_OK, Intent().putExtra(EXTRA_PICKED, picked.toString()))
        finish()
    }

    companion object {
        internal const val EXTRA_PICKED = "picked"
        private const val EXTRA_MODE = "mode"
        private const val EXTRA_KIND = "kind"
        private const val EXTRA_WHAT = "what"
        private const val EXTRA_START = "start"
        private const val EXTRA_NAME = "name"
        private const val KEY_REFUSED = "access_refused"

        /** The access was asked for and not given: from now on Android's picker, without another question here. */
        internal fun noteRefused(context: Context) =
            context.getSharedPreferences(SkUi.DIALOG_PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_REFUSED, true).apply()

        /** Whether our dialog is the one to open: it has the access to all files, or may still ask for it. */
        internal fun serves(context: Context): Boolean = SkFiles.allowed || isRPlus() &&
            !context.getSharedPreferences(SkUi.DIALOG_PREFS, Context.MODE_PRIVATE).getBoolean(KEY_REFUSED, false)

        internal fun intent(
            context: Context,
            mode: SkFileMode,
            @StringRes what: Int,
            start: Uri?,
            kind: SkFileKind? = null,
            name: String? = null,
        ): Intent = Intent(context, FileDialogActivity::class.java)
            .putExtra(EXTRA_MODE, mode.name)
            .putExtra(EXTRA_KIND, kind?.name)
            .putExtra(EXTRA_WHAT, what)
            .putExtra(EXTRA_START, start?.toString())
            .putExtra(EXTRA_NAME, name)
    }
}
