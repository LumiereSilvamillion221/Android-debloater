package app.lucid.debloat.data

enum class Backend { ADB, ASSIST }

/**
 * Decides how a batch can be carried out.
 *  - ADB can do everything (remove, disable, enable, restore).
 *  - ASSIST (Accessibility tapping through Settings) can only disable and enable.
 */
object BackendPlanner {
    enum class Need { NONE, ADB, ASSIST }

    data class Plan(val backend: Backend?, val need: Need)

    /** Restore/Enable pick the right command per app: removed apps need install-existing, disabled ones just need enabling. */
    fun itemAction(act: Act, installed: Boolean): Act = when (act) {
        Act.RESTORE, Act.ENABLE -> if (!installed) Act.RESTORE else Act.ENABLE
        else -> act
    }

    fun plan(act: Act, installedFlags: List<Boolean>, adbConnected: Boolean, assistConnected: Boolean): Plan {
        if (adbConnected) return Plan(Backend.ADB, Need.NONE)
        val acts = installedFlags.map { itemAction(act, it) }.toSet()
        val assistable = acts.all { it == Act.DISABLE || it == Act.ENABLE }
        return when {
            !assistable -> Plan(null, Need.ADB)
            assistConnected -> Plan(Backend.ASSIST, Need.NONE)
            else -> Plan(null, Need.ASSIST)
        }
    }
}
