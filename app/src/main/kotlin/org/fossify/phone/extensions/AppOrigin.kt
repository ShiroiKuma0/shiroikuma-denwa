package org.fossify.phone.extensions

import android.content.Context
import android.content.pm.ActivityInfo
import android.graphics.drawable.Drawable
import androidx.annotation.DrawableRes
import org.fossify.phone.R

// Which app a call is in: every call screen and small call panel of the sister apps shows its own
// launcher icon, in its own colours, and its name (白い熊, 2026-12-30).

// The launcher entry that is enabled — the icon can be changed on the Customize colors page.
private fun Context.launcherEntry(): ActivityInfo? = runCatching {
    packageManager.getLaunchIntentForPackage(packageName)?.component?.let { packageManager.getActivityInfo(it, 0) }
}.getOrNull()

fun Context.ownLauncherIcon(): Drawable? =
    launcherEntry()?.loadIcon(packageManager) ?: getDrawable(R.mipmap.ic_launcher)

@DrawableRes
fun Context.ownLauncherIconRes(): Int = launcherEntry()?.iconResource?.takeIf { it != 0 } ?: R.mipmap.ic_launcher
