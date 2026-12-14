package com.fifokit.shared.roster

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp

@Composable
internal fun Modifier.iosCalendarSwipe(onStep: (Int) -> Unit): Modifier {
    val currentStep by rememberUpdatedState(onStep)
    return pointerInput(Unit) {
        var totalDrag = 0f
        val threshold = 48.dp.toPx()
        detectHorizontalDragGestures(
            onDragStart = { totalDrag = 0f },
            onHorizontalDrag = { change, dragAmount ->
                change.consume()
                totalDrag += dragAmount
            },
            onDragEnd = {
                val step = when {
                    totalDrag <= -threshold -> 1
                    totalDrag >= threshold -> -1
                    else -> 0
                }
                totalDrag = 0f
                // One completed gesture advances exactly one month (or year).
                if (step != 0) currentStep(step)
            },
            onDragCancel = { totalDrag = 0f }
        )
    }
}
