package com.mirabelle.keyboard

import android.app.Application
import java.util.concurrent.atomic.AtomicBoolean

/** Installs the process-wide crash recorder (P-7); deletes old cached exports and any legacy usage log (P-2). */
class MirabelleApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        UsageLogger.clearOldExports(applicationContext)
        UsageLogger.deleteLegacyLogs(applicationContext)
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
