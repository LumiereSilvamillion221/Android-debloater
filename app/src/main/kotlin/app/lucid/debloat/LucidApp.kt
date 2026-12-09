package app.lucid.debloat

import android.app.Application
import app.lucid.debloat.adb.AdbController

class LucidApp : Application() {
    val adb: AdbController by lazy { AdbController(this) }
}
