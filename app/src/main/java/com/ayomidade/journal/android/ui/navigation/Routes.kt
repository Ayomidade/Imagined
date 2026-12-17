package com.ayomidade.journal.android.ui.navigation

import kotlinx.serialization.Serializable

@Serializable
data object HomeRoute

@Serializable
data object CalendarRoute

@Serializable
data object SearchRoute

@Serializable
data object TagsRoute

@Serializable
data class DetailRoute(val entryId: Long)

@Serializable
data class EditorRoute(
    val entryId: Long? = null,
    val initialDateIso: String? = null,
)

@Serializable
data object SettingsRoute

@Serializable
data object ChangePinRoute
