package com.ayomidade.journal.android.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import com.ayomidade.journal.android.R

/**
 * Single source of truth for the bundled default VELORA vector brand mark.
 * Used as the fallback whenever no personal profile picture is set.
 */
object DefaultAvatar {
    @DrawableRes
    val ICON_DRAWABLE_RES: Int = R.drawable.ic_velora_mark

    /**
     * Renders [ICON_DRAWABLE_RES] (a vector drawable) onto a square ARGB_8888 bitmap.
     * Vector drawables cannot be decoded via BitmapFactory.decodeResource.
     */
    fun renderDefaultMarkBitmap(context: Context, sizePx: Int): Bitmap? {
        if (sizePx <= 0) return null
        val drawable = ContextCompat.getDrawable(context, ICON_DRAWABLE_RES)?.mutate() ?: return null
        return try {
            val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            drawable.setBounds(0, 0, sizePx, sizePx)
            drawable.draw(canvas)
            bitmap
        } catch (_: Throwable) {
            null
        }
    }
}
