package io.github.sukantcodes.hachiandroid

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TermuxResultTest {
    @Test fun nonZeroExitIsFailureAndReportShowsStderr() {
        val r = TermuxResult("", "ModuleNotFoundError: hachi_android", 1, -1, null)
        assertTrue(r.failed())
        assertTrue(r.summary().contains("exit=1"))
        assertTrue(r.summary().contains("ModuleNotFoundError"))
    }

    @Test fun errmsgFromTermuxIsFailureEvenWithZeroExit() {
        assertTrue(TermuxResult(null, null, 0, 1, "permission denied").failed())
    }

    @Test fun cleanExitIsNotFailure() {
        assertFalse(TermuxResult("ok", "", 0, -1, null).failed())
    }

    @Test fun longOutputKeepsTheTail() {
        val r = TermuxResult(null, "A".repeat(5000) + "THE-REAL-ERROR", 2, null, null)
        val s = r.summary(100)
        assertTrue(s.contains("THE-REAL-ERROR"))
        assertTrue(s.length < 300)
    }

    @Test fun unknownExitCodeRendersQuestionMark() {
        assertEquals("exit=?", TermuxResult(null, null, null, null, null).summary())
    }
}
