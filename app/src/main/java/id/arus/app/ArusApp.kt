package id.arus.app

import android.app.Application
import dagger.hilt.android.HiltAndroidApp
import id.arus.app.core.push.createPushChannel

@HiltAndroidApp
class ArusApp : Application() {
    override fun onCreate() {
        super.onCreate()
        createPushChannel(this)
    }
}
