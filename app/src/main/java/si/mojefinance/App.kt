package si.mojefinance

import android.app.Application
import si.mojefinance.data.Store
import si.mojefinance.notif.Notifier

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Store.init(this)
        Notifier.createChannels(this)
    }
}
