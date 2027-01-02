package com.kaze.app

import android.app.Application
import com.kaze.app.data.Account
import com.kaze.app.data.Keep
import com.kaze.app.data.Settings

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Settings.open(this); Account.open(this)
        com.kaze.app.play.Reels.open(this); Keep.open(this)
        com.kaze.app.play.Saves.open(this)
        com.kaze.app.update.Updates.open(this)
    }
}
