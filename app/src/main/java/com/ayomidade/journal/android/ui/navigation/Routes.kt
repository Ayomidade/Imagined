package com.ayomidade.journal.android.ui.navigation

import kotlinx.serialization.Serializable

@Serializable
data object HomeRoute

@Serializable
data class DetailRoute(val entryId: Long)

@Serializable
data class EditorRoute(val entryId: Long? = null)

@Serializable
data object SettingsRoute

@Serializable
data object ChangePinRoute
