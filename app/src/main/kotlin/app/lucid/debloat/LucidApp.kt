package app.lucid.debloat

import android.app.Activity
import android.app.Application
import android.os.Bundle
import app.lucid.debloat.adb.AdbController
import app.lucid.debloat.automation.AutomationHub

class LucidApp : Application() {
    val adb: AdbController by lazy { AdbController(this) }

    override fun onCreate() {
        super.onCreate()
        // The accessibility helper needs to know when Lucid is on screen (Android 10 limits which apps may open screens).
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityResumed(activity: Activity) = AutomationHub.lucidResumed()
            override fun onActivityPaused(activity: Activity) = AutomationHub.lucidPaused()
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityStarted(activity: Activity) {}
            override fun onActivityStopped(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
    }
}
