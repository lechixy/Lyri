package com.lechixy.lyri.screens.welcome

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow

/** Whether someone who has seen the tour asked for it again. Not stored: the next start opens the app as usual. */
@Singleton
class Tour @Inject constructor() {
    val again = MutableStateFlow(false)
}
