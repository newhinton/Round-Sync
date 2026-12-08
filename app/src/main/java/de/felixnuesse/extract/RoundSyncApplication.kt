package de.felixnuesse.extract

import android.app.Application
import de.felixnuesse.extract.applock.AppLock

class RoundSyncApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        AppLock.install(this)
    }
}
