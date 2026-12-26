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
    /** The screen saver comes over the app, which then leaves the screen after it has started. */
    val stage = MutableStateFlow(false)
    val any: Flow<Boolean> = combine(value, stage) { app, stage -> app || stage }
}
