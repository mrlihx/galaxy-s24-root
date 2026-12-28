package com.roottimer.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RootTargetsTest {
    private val ezk5Release = "6.1.162-android14-11-3610365-abS9210ZCU6EZK5"
    private val ezl2Release = "6.1.162-android14-11-3610365-abS9210ZCS6EZL2"

    @Test
    fun ezl2S9210PassesAsVerifiedAndReusesEzk5Payloads() {
        val gate = RootTargets.evaluate("e1q", "SM-S9210", ezl2Release, "S9210ZCS6EZL2")
        assertTrue(gate.ok)
        assertEquals("EZL2", gate.target)
        assertEquals("6.1.162-android14-11-3610365", gate.profile!!.kernelBase)
        assertEquals("libtimer_std_ezk5.so", gate.profile!!.stdPayload)
        assertEquals("libtimer_lspd_ezk5.so", gate.profile!!.lspdPayload)
        assertEquals(TargetVerification.VERIFIED, gate.binding!!.verification)
        assertNull(gate.warning)
    }

    @Test
    fun ezl2S9210WorksWhenIncrementalEmpty() {
        val gate = RootTargets.evaluate("e1q", "SM-S9210", ezl2Release, "")
        assertTrue(gate.ok)
        assertEquals("EZL2", gate.target)
    }

    @Test
    fun ezl2S9260AndS9280PassAsCalibrated() {
        for ((model, device) in listOf("SM-S9260" to "e2q", "SM-S9280" to "e3q")) {
            val token = model.removePrefix("SM-")
            val release = "6.1.162-android14-11-3610365-ab${token}ZCS6EZL2"
            val gate = RootTargets.evaluate(device, model, release, "${token}ZCS6EZL2")
            assertTrue("$model EZL2 should pass", gate.ok)
            assertEquals("EZL2", gate.target)
            assertEquals(TargetVerification.CALIBRATED, gate.binding!!.verification)
            assertNotNull(gate.warning)
            assertTrue(gate.warning!!.contains("待真机"))
        }
    }

    @Test
    fun ezl2RejectsUnknownModel() {
        val gate = RootTargets.evaluate(
            "e1q", "SM-S9290",
            "6.1.162-android14-11-3610365-abS9290ZCS6EZL2", "S9290ZCS6EZL2",
        )
        assertFalse(gate.ok)
        assertTrue(gate.reason.isNotBlank())
    }

    @Test
    fun ezl2RejectsEzk5KernelWithEzl2Incremental() {
        val gate = RootTargets.evaluate("e1q", "SM-S9210", ezk5Release, "S9210ZCS6EZL2")
        assertFalse(gate.ok)
        assertTrue(gate.reason.contains("内核与系统固件不匹配"))
    }

    @Test
    fun ezl2RejectsUnknownBuildCode() {
        val gate = RootTargets.evaluate(
            "e1q", "SM-S9210",
            "6.1.162-android14-11-3610365-abS9210ZCS6EZL3", "S9210ZCS6EZL3",
        )
        assertFalse(gate.ok)
        assertTrue(gate.reason.contains("固件未定标：EZL3"))
    }

    @Test
    fun ezl2RejectsOtherKernelBaseline() {
        val gate = RootTargets.evaluate(
            "e1q", "SM-S9210",
            "6.1.145-android14-11-3254743-abS9210ZCS6EZL2", "S9210ZCS6EZL2",
        )
        assertFalse(gate.ok)
        assertTrue(gate.reason.contains("内核未适配"))
    }

    @Test
    fun ezk5StillPassesAfterAddingEzl2() {
        val gate = RootTargets.evaluate("e1q", "SM-S9210", ezk5Release, "S9210ZCU6EZK5")
        assertTrue(gate.ok)
        assertEquals("EZK5", gate.target)
        assertEquals(TargetVerification.VERIFIED, gate.binding!!.verification)
    }
}
