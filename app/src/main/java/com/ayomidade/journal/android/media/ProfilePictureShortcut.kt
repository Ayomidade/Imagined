package com.ayomidade.journal.android.media

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.ayomidade.journal.android.MainActivity

sealed interface ShortcutPinResult {
    data object Requested : ShortcutPinResult
    data object Unsupported : ShortcutPinResult
}

/**
 * Pins a home screen shortcut using the user's personal picture as a circular icon.
 * Android does not allow apps to replace their own launcher icon in the app drawer, so this
 * adds an optional shortcut labeled VELORA that opens the app.
 */
object ProfilePictureShortcut {
    const val SHORTCUT_ID = "velora_personal_picture_shortcut"
    const val SHORTCUT_LABEL = "VELORA"

    fun buildLaunchIntent(context: Context): Intent {
        return Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_MAIN
            addCategory(Intent.CATEGORY_LAUNCHER)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
    }

    fun buildShortcutInfo(
        context: Context,
        sourceBitmap: Bitmap,
        label: String = SHORTCUT_LABEL,
    ): ShortcutInfoCompat {
        val circular = ProfilePictureProcessor.createCircularBitmap(
            source = sourceBitmap,
            targetSizePx = ProfilePictureProcessor.OUTPUT_SIZE_PX,
        )
        return ShortcutInfoCompat.Builder(context, SHORTCUT_ID)
            .setShortLabel(label)
            .setLongLabel(label)
            .setIcon(IconCompat.createWithBitmap(circular))
            .setIntent(buildLaunchIntent(context))
            .build()
    }

    fun requestPin(
        context: Context,
        sourceBitmap: Bitmap,
        label: String = SHORTCUT_LABEL,
        isSupportedOverride: Boolean? = null,
        requestPinAction: ((ShortcutInfoCompat) -> Boolean)? = null,
    ): ShortcutPinResult {
        val supported = isSupportedOverride ?: ShortcutManagerCompat.isRequestPinShortcutSupported(context)
        if (!supported) return ShortcutPinResult.Unsupported

        val info = buildShortcutInfo(context, sourceBitmap, label)
        val ok = requestPinAction?.invoke(info)
            ?: ShortcutManagerCompat.requestPinShortcut(context, info, null)
        return if (ok) ShortcutPinResult.Requested else ShortcutPinResult.Unsupported
    }
}
