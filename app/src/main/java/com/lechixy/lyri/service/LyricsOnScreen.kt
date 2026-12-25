package com.lechixy.lyri.service

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow

/** Whether the app itself shows the lyrics now, so that the overlay need not. */
@Singleton
class LyricsOnScreen @Inject constructor() {
    val value = MutableStateFlow(false)
}
