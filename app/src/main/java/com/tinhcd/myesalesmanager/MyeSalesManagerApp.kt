package com.tinhcd.myesalesmanager

import android.app.Application
import androidx.lifecycle.ProcessLifecycleOwner
import com.tinhcd.myesalesmanager.core.security.AppLock
import com.tinhcd.myesalesmanager.push.PushNotifications
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class MyeSalesManagerApp : Application() {

    @Inject
    lateinit var appLock: AppLock

    override fun onCreate() {
        super.onCreate()
        // Before any push can arrive: FCM shows background ones on this channel.
        PushNotifications.createChannel(this)

        // The app lock counts the time away from the app, not from one screen:
        // the process's lifecycle, which a turn of the phone does not stop.
        ProcessLifecycleOwner.get().lifecycle.addObserver(appLock)
    }
}
