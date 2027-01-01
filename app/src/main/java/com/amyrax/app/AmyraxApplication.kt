package com.amyrax.app

import android.app.Application
import com.amyrax.app.engine.EngineModeStore
import com.amyrax.app.logging.CrashReportStore
import com.amyrax.app.ui.theme.AppThemeStore
import com.amyrax.app.update.UpdateWatch
import com.amyrax.app.widget.AmyraxHomeWidgetProvider

class AmyraxApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashReportStore.install(this)
        AppThemeStore.get(this)
        EngineModeStore.get(this)
        AmyraxHomeWidgetProvider.bind(this)
        UpdateWatch.get(this).start()
    }
}
