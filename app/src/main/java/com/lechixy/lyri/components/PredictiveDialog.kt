package com.lechixy.lyri.components

import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.State
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException

internal val LocalDialogBackProgress = staticCompositionLocalOf { 0f }

@Composable
internal fun Modifier.predictiveDialogTransform(): Modifier {
    val progress = LocalDialogBackProgress.current
    return graphicsLayer {
        val held = backHeld(progress)
        val released = backReleased(progress)
        scaleX = 1f - .08f * held - .06f * released; scaleY = scaleX
        alpha = 1f - released
    }
}

/** 0 to [BACK_PREVIEW] under the finger, on to 1 once it is let go; [onBack] is called there. */
@Composable
internal fun rememberPredictiveBackProgress(enabled: Boolean = true, onBack: () -> Unit): State<Float> {
    val onCommit by rememberUpdatedState(onBack)
    val progress = remember { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()
    var rest by remember { mutableStateOf<Job?>(null) }
    PredictiveBackHandler(enabled = enabled) { events ->
        try {
            events.follow(onStart = { rest?.cancel() }) { progress.floatValue = it * BACK_PREVIEW }
            animate(progress.floatValue, 1f, animationSpec = tween(200, easing = LinearOutSlowInEasing)) { value, _ -> progress.floatValue = value }
            onCommit()
            // For what stays in the composition and is opened again.
            rest = scope.launch {
                delay(300)
                progress.floatValue = 0f
            }
        } catch (cancelled: CancellationException) {
            rest = scope.launch { animate(progress.floatValue, 0f, animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) { value, _ -> progress.floatValue = value } }
            throw cancelled
        }
    }
    return progress
}

/** The handler belongs to the dialog's ComponentDialog dispatcher, not its underlying Activity. */
@Composable
internal fun PredictiveDialog(
    onDismissRequest: () -> Unit,
    properties: DialogProperties = DialogProperties(),
    transformContent: Boolean = true,
    content: @Composable () -> Unit
) {
    val dismiss by rememberUpdatedState(onDismissRequest)
    // Keep native keyboard/Escape fallback; our later callback owns predictive progress.
    Dialog(onDismissRequest = onDismissRequest, properties = properties) {
        val progress = rememberPredictiveBackProgress(properties.dismissOnBackPress, dismiss)
        CompositionLocalProvider(LocalDialogBackProgress provides progress.value) {
            Box(if (transformContent) Modifier.predictiveDialogTransform() else Modifier) { content() }
        }
    }
}

/** What every dialog stands on. On the pure black theme an outline tells it from the black page behind it. */
@Composable
internal fun DialogSurface(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val color = AlertDialogDefaults.containerColor
    Surface(
        modifier, AlertDialogDefaults.shape, color, tonalElevation = AlertDialogDefaults.TonalElevation,
        border = if (color == Color.Black) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null, content = content,
    )
}

@Composable
internal fun PredictiveAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    title: @Composable () -> Unit,
    text: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    dismissible: Boolean = true,
) {
    PredictiveDialog(onDismissRequest, DialogProperties(dismissible, dismissible, usePlatformDefaultWidth = false)) {
        DialogSurface(Modifier.padding(24.dp).widthIn(min = 280.dp, max = 560.dp).fillMaxWidth()) {
            Column(Modifier.padding(24.dp)) {
                if (icon != null) {
                    Box(Modifier.align(Alignment.CenterHorizontally).padding(bottom = 16.dp)) { icon() }
                }
                Box(Modifier.align(if (icon == null) Alignment.Start else Alignment.CenterHorizontally)) {
                    ProvideTextStyle(MaterialTheme.typography.headlineSmall) { title() }
                }
                Box(Modifier.weight(1f, fill = false).padding(top = 16.dp, bottom = if (icon == null) 20.dp else 24.dp)) {
                    ProvideTextStyle(MaterialTheme.typography.bodyMedium) { text() }
                }
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(if (icon == null) 0.dp else 8.dp, Alignment.End),
                ) {
                    dismissButton?.invoke()
                    confirmButton()
                }
            }
        }
    }
}
