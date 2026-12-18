package com.ayomidade.journal.android.ui.security

import android.view.inputmethod.EditorInfo
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.LocalTextToolbar
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.compose.ui.platform.TextToolbar
import androidx.compose.ui.platform.TextToolbarStatus
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.window.SecureFlagPolicy

/** Mirrors the user's "Allow screenshots" setting so child dialog/sheet/popup windows stay in sync. */
val LocalAllowScreenshots = staticCompositionLocalOf { false }

@Composable
fun currentSecureFlagPolicy(): SecureFlagPolicy =
    if (LocalAllowScreenshots.current) SecureFlagPolicy.SecureOff else SecureFlagPolicy.SecureOn

@Composable
fun secureDialogProperties(
    dismissOnBackPress: Boolean = true,
    dismissOnClickOutside: Boolean = true,
    usePlatformDefaultWidth: Boolean = true,
): DialogProperties = DialogProperties(
    dismissOnBackPress = dismissOnBackPress,
    dismissOnClickOutside = dismissOnClickOutside,
    securePolicy = currentSecureFlagPolicy(),
    usePlatformDefaultWidth = usePlatformDefaultWidth,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun secureModalBottomSheetProperties(
    shouldDismissOnBackPress: Boolean = true,
): ModalBottomSheetProperties = ModalBottomSheetProperties(
    securePolicy = currentSecureFlagPolicy(),
    shouldDismissOnBackPress = shouldDismissOnBackPress,
)

@Composable
fun securePopupProperties(
    focusable: Boolean = true,
    dismissOnBackPress: Boolean = true,
    dismissOnClickOutside: Boolean = true,
): PopupProperties = PopupProperties(
    focusable = focusable,
    dismissOnBackPress = dismissOnBackPress,
    dismissOnClickOutside = dismissOnClickOutside,
    securePolicy = currentSecureFlagPolicy(),
)

/**
 * Sets IME_FLAG_NO_PERSONALIZED_LEARNING (and disables fullscreen extract UI) on every text input
 * inside [content] so soft keyboards do not learn from private journal words or passphrases.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun DisablePersonalizedLearning(content: @Composable () -> Unit) {
    InterceptPlatformTextInput(
        interceptor = { request, nextHandler ->
            val wrapped = PlatformTextInputMethodRequest { outAttrs ->
                val connection = request.createInputConnection(outAttrs)
                outAttrs.imeOptions = outAttrs.imeOptions or
                    EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING or
                    EditorInfo.IME_FLAG_NO_EXTRACT_UI
                connection
            }
            nextHandler.startInputMethod(wrapped)
        },
        content = content,
    )
}

/** Suppresses the system cut/copy/paste toolbar on sensitive inputs such as backup passphrases. */
@Composable
fun NoClipboardSelection(content: @Composable () -> Unit) {
    val emptyToolbar = remember {
        object : TextToolbar {
            override val status: TextToolbarStatus = TextToolbarStatus.Hidden
            override fun hide() = Unit
            override fun showMenu(
                rect: Rect,
                onCopyRequested: (() -> Unit)?,
                onPasteRequested: (() -> Unit)?,
                onCutRequested: (() -> Unit)?,
                onSelectAllRequested: (() -> Unit)?,
            ) = Unit
        }
    }
    CompositionLocalProvider(LocalTextToolbar provides emptyToolbar, content = content)
}
