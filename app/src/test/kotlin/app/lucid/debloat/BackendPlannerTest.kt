package app.lucid.debloat

import app.lucid.debloat.data.Act
import app.lucid.debloat.data.Backend
import app.lucid.debloat.data.BackendPlanner
import app.lucid.debloat.data.BackendPlanner.Need
import org.junit.Assert.assertEquals
import org.junit.Test

class BackendPlannerTest {
    private fun plan(act: Act, installed: List<Boolean>, adb: Boolean, assist: Boolean) =
        BackendPlanner.plan(act, installed, adb, assist)

    @Test fun adbHandlesEverything() {
        for (act in Act.values()) {
            assertEquals(Backend.ADB, plan(act, listOf(true, false), adb = true, assist = false).backend)
            assertEquals(Backend.ADB, plan(act, listOf(true, false), adb = true, assist = true).backend)
        }
    }

    @Test fun disableWorksWithoutAdbWhenAssistIsOn() {
        val p = plan(Act.DISABLE, listOf(true, true), adb = false, assist = true)
        assertEquals(Backend.ASSIST, p.backend)
        assertEquals(Need.NONE, p.need)
    }

    @Test fun disableAsksForAssistWhenOff() {
        val p = plan(Act.DISABLE, listOf(true), adb = false, assist = false)
        assertEquals(null, p.backend)
        assertEquals(Need.ASSIST, p.need)
    }

    @Test fun removeNeedsAdbEvenWithAssist() {
        val p = plan(Act.REMOVE, listOf(true), adb = false, assist = true)
        assertEquals(null, p.backend)
        assertEquals(Need.ADB, p.need)
    }

    @Test fun restoreOfDisabledAppsWorksWithAssist() {
        // installed = true means present for the user, i.e. merely disabled: enabling is enough
        assertEquals(Backend.ASSIST, plan(Act.RESTORE, listOf(true, true), adb = false, assist = true).backend)
    }

    @Test fun restoreOfRemovedAppsNeedsAdb() {
        // installed = false means removed for the user: only install-existing can bring it back
        val p = plan(Act.RESTORE, listOf(true, false), adb = false, assist = true)
        assertEquals(Need.ADB, p.need)
    }

    @Test fun itemActionPicksTheRightCommand() {
        assertEquals(Act.RESTORE, BackendPlanner.itemAction(Act.RESTORE, installed = false))
        assertEquals(Act.ENABLE, BackendPlanner.itemAction(Act.RESTORE, installed = true))
        assertEquals(Act.DISABLE, BackendPlanner.itemAction(Act.DISABLE, installed = true))
    }
}
