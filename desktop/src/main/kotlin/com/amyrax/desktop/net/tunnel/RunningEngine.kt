package com.amyrax.desktop.net.tunnel

import com.amyrax.app.engine.EngineMode

internal fun healsItself(running: EngineMode, before: NetworkPlace, now: NetworkPlace): Boolean =
    running.isPow && before.network != now.network
