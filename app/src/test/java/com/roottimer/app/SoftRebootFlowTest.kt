package com.roottimer.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SoftRebootFlowTest {

    private class FakeRunner : RootCommandExecutor {
        var suOk = true
        var ksudPath = "/data/adb/ksud"
        var beforePids = "100 101"
        var afterPids = "200 201"
        var bootId = "boot-a"
        var afterBootId: String? = null
        var moduleLive = true
        var softRebootRc = 0
        var softRebootChangesPids = true
        var legacyChangesPids = true
        var restartRc = 0
        var failLegacyLabel: String? = null
        var triggered = false
        val commands = mutableListOf<String>()

        override fun run(
            command: String,
            timeoutSec: Long,
            label: String,
            streamOutput: Boolean,
        ): CommandResult {
            commands += command
            return when {
                command == "id -u" ->
                    if (suOk) CommandResult(0, "0") else CommandResult(1, "permission denied")

                command.startsWith("test -x ") ->
                    if (command == "test -x $ksudPath") CommandResult(0, "") else CommandResult(1, "")

                command.startsWith("pidof ") ->
                    if (triggered) CommandResult(0, afterPids) else CommandResult(0, beforePids)

                command == "ps -A -o PID,NAME" -> CommandResult(1, "")

                command == "cat /proc/sys/kernel/random/boot_id" ->
                    CommandResult(0, if (triggered) afterBootId ?: bootId else bootId)

                command == "grep -q ^kernelsu /proc/modules" ->
                    if (moduleLive) CommandResult(0, "") else CommandResult(1, "")

                command.endsWith(" soft-reboot") -> {
                    if (softRebootRc == 0 && softRebootChangesPids) triggered = true
                    CommandResult(softRebootRc, "")
                }

                command.endsWith(" post-fs-data") || command.endsWith(" services") -> {
                    val stage = if (command.endsWith(" post-fs-data")) "post-fs-data" else "services"
                    if (failLegacyLabel == stage) CommandResult(1, "") else CommandResult(0, "")
                }

                command == "setprop ctl.restart zygote" -> {
                    if (restartRc == 0) {
                        if (legacyChangesPids) triggered = true
                        CommandResult(0, "")
                    } else {
                        CommandResult(restartRc, "")
                    }
                }

                else -> CommandResult(1, "unexpected command: $command")
            }
        }
    }

    private fun runFlow(
        driver: String,
        fake: FakeRunner,
    ): Triple<Int, Boolean, List<String>> {
        var completionCode = -1
        var completionRestarted = false
        var calls = 0
        val logs = mutableListOf<String>()
        val flow = SoftRebootFlow(
            runner = fake,
            log = { logs += it },
            waitForZygoteMs = 0,
            nativeWaitForZygoteMs = 0,
            pollIntervalMs = 1,
            sleep = {},
        )
        val code = flow.run(driver) { exitCode, restarted ->
            calls++
            completionCode = exitCode
            completionRestarted = restarted
        }
        assertEquals(code, completionCode)
        assertEquals(1, calls)
        return Triple(code, completionRestarted, logs)
    }

    @Test
    fun `3_3_1 uses patched ksud soft reboot without init stop start`() {
        val fake = FakeRunner()
        val (code, restarted, _) = runFlow(RootService.DRIVER_331, fake)
        assertEquals(SoftRebootPlan.EXIT_OK, code)
        assertTrue(restarted)
        assertTrue(fake.commands.contains("${fake.ksudPath} soft-reboot"))
        assertFalse(fake.commands.contains("setprop ctl.restart zygote"))
        assertFalse(fake.commands.any { it == "stop" || it == "start" })
    }

    @Test
    fun `3_3_2 also uses patched ksud soft reboot`() {
        val fake = FakeRunner()
        val (code, _, _) = runFlow(RootService.DRIVER_332, fake)
        assertEquals(SoftRebootPlan.EXIT_OK, code)
        assertTrue(fake.commands.contains("${fake.ksudPath} soft-reboot"))
    }

    @Test
    fun `3_2_5 keeps the explicit module effective steps`() {
        val fake = FakeRunner()
        val (code, _, _) = runFlow(RootService.DRIVER_325, fake)
        assertEquals(SoftRebootPlan.EXIT_OK, code)
        assertTrue(fake.commands.contains("${fake.ksudPath} post-fs-data"))
        assertTrue(fake.commands.contains("${fake.ksudPath} services"))
        assertTrue(fake.commands.contains("setprop ctl.restart zygote"))
        assertFalse(fake.commands.any { it.endsWith(" soft-reboot") })
        assertFalse(fake.commands.any { it == "stop" || it == "start" })
    }

    @Test
    fun `su failure stops before touching ksud`() {
        val fake = FakeRunner().apply { suOk = false }
        val (code, _, _) = runFlow(RootService.DRIVER_331, fake)
        assertEquals(SoftRebootPlan.EXIT_SU_FAILED, code)
        assertFalse(fake.commands.any { it.contains("ksud") || it.contains("setprop") })
    }

    @Test
    fun `missing ksud is reported explicitly`() {
        val fake = FakeRunner().apply { ksudPath = "/does/not/exist" }
        val (code, _, _) = runFlow(RootService.DRIVER_331, fake)
        assertEquals(SoftRebootPlan.EXIT_KSUD_NOT_FOUND, code)
    }

    @Test
    fun `restart command failure is reported`() {
        val fake = FakeRunner().apply { restartRc = 1 }
        val (code, _, _) = runFlow(RootService.DRIVER_325, fake)
        assertEquals(SoftRebootPlan.EXIT_RESTART_COMMAND_FAILED, code)
    }

    @Test
    fun `setprop return zero without a new zygote pid is a failure`() {
        val fake = FakeRunner().apply { legacyChangesPids = false }
        val (code, _, _) = runFlow(RootService.DRIVER_325, fake)
        assertEquals(SoftRebootPlan.EXIT_ZYGOTE_NOT_RESTARTED, code)
    }

    @Test
    fun `a full kernel reboot is never reported as soft reboot success`() {
        val fake = FakeRunner().apply { afterBootId = "boot-b" }
        val (code, restarted, _) = runFlow(RootService.DRIVER_325, fake)
        assertEquals(SoftRebootPlan.EXIT_KERNEL_REBOOTED, code)
        assertTrue(restarted)
    }

    @Test
    fun `losing KernelSU after zygote restart is reported`() {
        val fake = FakeRunner().apply { moduleLive = false }
        val (code, restarted, _) = runFlow(RootService.DRIVER_325, fake)
        assertEquals(SoftRebootPlan.EXIT_ROOT_LOST, code)
        assertTrue(restarted)
    }

    @Test
    fun `3_3_x falls back to explicit steps when native soft reboot fails`() {
        val fake = FakeRunner().apply {
            softRebootRc = 1
            legacyChangesPids = true
        }
        val (code, _, _) = runFlow(RootService.DRIVER_331, fake)
        assertEquals(SoftRebootPlan.EXIT_OK, code)
        assertTrue(fake.commands.contains("${fake.ksudPath} soft-reboot"))
        assertTrue(fake.commands.contains("setprop ctl.restart zygote"))
    }

    @Test
    fun `3_3_x falls back when native returns zero but zygote did not change`() {
        val fake = FakeRunner().apply {
            softRebootRc = 0
            softRebootChangesPids = false
            legacyChangesPids = true
        }
        val (code, _, _) = runFlow(RootService.DRIVER_332, fake)
        assertEquals(SoftRebootPlan.EXIT_OK, code)
        assertTrue(fake.commands.contains("${fake.ksudPath} soft-reboot"))
        assertTrue(fake.commands.contains("setprop ctl.restart zygote"))
    }

    @Test
    fun `a failed post-fs-data stage still tries the remaining stages`() {
        val fake = FakeRunner().apply { failLegacyLabel = "post-fs-data" }
        val (code, _, logs) = runFlow(RootService.DRIVER_325, fake)
        assertEquals(SoftRebootPlan.EXIT_OK, code)
        assertTrue(fake.commands.contains("${fake.ksudPath} services"))
        assertTrue(fake.commands.contains("setprop ctl.restart zygote"))
        assertTrue(logs.any { it.contains("post-fs-data 失败") })
    }
}
