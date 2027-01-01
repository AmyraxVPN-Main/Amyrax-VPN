// SPDX-License-Identifier: AGPL-3.0-only

package com.amyrax.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.amyrax.app.engine.EngineMode
import com.amyrax.app.engine.EngineModeStore

/** The engine of the route in use, for the details that differ between them. */
@Composable
internal fun rememberDisplayedEngineMode(): EngineMode {
    val context = LocalContext.current
    val engineStore = remember(context) { EngineModeStore.get(context) }
    val engine by engineStore.mode.collectAsStateWithLifecycle()
    return engine
}
