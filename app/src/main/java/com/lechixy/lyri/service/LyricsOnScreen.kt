package com.lechixy.lyri.service

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine

/** Whether the app itself shows the lyrics now, so that the overlay need not. */
@Singleton
class LyricsOnScreen @Inject constructor() {
    val value = MutableStateFlow(false)
    /** The screen saver, or the passenger's view. It comes over the app, which then leaves the screen after it has started. */
    val stage = MutableStateFlow(false)
    val any: Flow<Boolean> = combine(value, stage) { app, stage -> app || stage }

    /** Whether any page of the app is open. */
    val app = MutableStateFlow(false)
    /** Whether the floating lyrics are on, which come by themselves with a song. */
    val floating = MutableStateFlow(false)
    /** Whether Lyri fills the screen in any way. */
    val open: Flow<Boolean> = combine(any, app) { shown, app -> shown || app }
    /** Whether the user has the lyrics at hand, so that nobody needs to offer them. */
    val reading: Flow<Boolean> = combine(open, floating) { open, floating -> open || floating }
}
