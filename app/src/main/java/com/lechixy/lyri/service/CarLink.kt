package com.lechixy.lyri.service

import android.content.Context
import androidx.car.app.connection.CarConnection
import androidx.lifecycle.Observer
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn

/** Whether the phone runs Android Auto on the screen of a car. Lyri shows nothing there itself. */
@Singleton
class CarLink @Inject constructor(@ApplicationContext context: Context) {
    val connected: Flow<Boolean> = callbackFlow {
        // Until Android Auto has answered.
        trySend(false)
        val type = CarConnection(context).type
        val observer = Observer<Int> { trySend(it == CarConnection.CONNECTION_TYPE_PROJECTION) }
        type.observeForever(observer)
        awaitClose { type.removeObserver(observer) }
    }.flowOn(Dispatchers.Main.immediate).distinctUntilChanged()
}
