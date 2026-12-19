package com.mirabelle.keyboard

import android.app.Application
import java.util.concurrent.atomic.AtomicBoolean

/** Installs the process-wide crash recorder (P-7) and clears leftover export cache files on startup (P-2). */
class MirabelleApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        UsageLogger.clearExportCache(applicationContext)
        if (installed.compareAndSet(false, true)) {
            val previous = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, error ->
                UsageLogger.recordCrash(applicationContext, error)
                previous?.uncaughtException(thread, error)
            }
        }
    }

    private companion object {
        val installed = AtomicBoolean(false)
    }
}
