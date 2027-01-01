package com.amyrax.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.amyrax.app.ui.theme.AmyraxColors

private val SheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)

/** A sheet from below. A wide window has no thumb at its lower edge, so there the same content stands in its middle. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun KitSheet(
    onDismissRequest: () -> Unit,
    sheetState: SheetState,
    containerColor: Color,
    shape: Shape = SheetShape,
    contentColor: Color = AmyraxColors.TextPrimary,
    dragHandle: @Composable () -> Unit = { PowSheetHandle() },
    content: @Composable ColumnScope.() -> Unit,
) {
    if (!LocalFrame.current.wide) {
        ModalBottomSheet(
            onDismissRequest = onDismissRequest, sheetState = sheetState, shape = shape, containerColor = containerColor,
            contentColor = contentColor, dragHandle = dragHandle, content = content,
        )
        return
    }
    // The state of a sheet that was never shown says "hidden", which lets the callers close this one the same way.
    Dialog(onDismissRequest, DialogProperties(usePlatformDefaultWidth = false)) {
        val shown = remember { Animatable(0f) }
        LaunchedEffect(Unit) { shown.animateTo(1f, AmyraxMotion.standard()) }
        Surface(
            Modifier.widthIn(max = 560.dp).fillMaxWidth().heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.88f).dp).graphicsLayer {
                alpha = shown.value
                scaleX = 0.96f + 0.04f * shown.value
                scaleY = scaleX
            },
            shape = RoundedCornerShape(28.dp), color = containerColor, contentColor = contentColor, border = BorderStroke(1.dp, AmyraxColors.CardBorder),
        ) {
            Column {
                Spacer(Modifier.height(18.dp))
                content()
            }
        }
    }
}
