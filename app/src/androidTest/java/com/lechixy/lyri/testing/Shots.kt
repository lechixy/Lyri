package com.lechixy.lyri.testing

import android.graphics.Bitmap
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File

/** Saves what is on the screen as [name].png in the app's external files, to look at after a run. */
fun shoot(name: String) {
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    val shot = instrumentation.uiAutomation.takeScreenshot() ?: return
    File(instrumentation.targetContext.getExternalFilesDir(null), "$name.png").outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
}
