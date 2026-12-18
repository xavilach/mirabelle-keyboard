package com.mirabelle.keyboard

import android.app.Application
import java.util.concurrent.atomic.AtomicBoolean

/** Installs the single process-wide crash recorder so both Settings and the IME are covered (P-7). */
class MirabelleApplication : Application() {

    override fun onCreate() {
        super.onCreate()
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
