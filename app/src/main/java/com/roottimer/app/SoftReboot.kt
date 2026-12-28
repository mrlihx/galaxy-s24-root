package com.roottimer.app

import java.io.File
import java.util.concurrent.TimeUnit

internal const val SOFT_REBOOT_LOG_PATH = "/data/local/tmp/samtimer/softreboot.log"

internal data class SoftRebootStep(
    val label: String,
    val command: String,
    val timeoutSec: Long,
    val fatal: Boolean,
)

internal data class CommandResult(
    val code: Int,
    val output: String,
    val timedOut: Boolean = false,
)

internal interface RootCommandExecutor {
    fun run(command: String, timeoutSec: Long, label: String, streamOutput: Boolean): CommandResult
}

/**
 * Pure planning helpers for the module-effective soft reboot.
 *
 * 3.3.1 / 3.3.2 KDP ksud already implements post-fs-data -> services ->
 * restart zygote -> boot-completed. 3.2.5 must not call its own
 * `ksud soft-reboot` because init stop/start can become a real reboot on
 * Samsung KDP, so that version keeps the explicit three-step path.
 */
internal object SoftRebootPlan {
    const val EXIT_OK = 0
    const val EXIT_UNEXPECTED = 1
    const val EXIT_SU_FAILED = 10
    const val EXIT_KSUD_NOT_FOUND = 11
    const val EXIT_RESTART_COMMAND_FAILED = 13
    const val EXIT_ZYGOTE_NOT_RESTARTED = 14
    const val EXIT_KERNEL_REBOOTED = 15
    const val EXIT_ROOT_LOST = 16

    fun usesKsudSoftReboot(driver: String): Boolean =
        driver == RootService.DRIVER_331 || driver == RootService.DRIVER_332

    fun nativeSoftRebootStep(ksud: String): SoftRebootStep = SoftRebootStep(
        label = "ksud soft-reboot",
        command = "$ksud soft-reboot",
        timeoutSec = 90,
        fatal = false,
    )

    fun legacySteps(ksud: String): List<SoftRebootStep> = listOf(
        SoftRebootStep(
            label = "post-fs-data",
            command = "$ksud post-fs-data",
            timeoutSec = 30,
            fatal = false,
        ),
        SoftRebootStep(
            label = "services",
            command = "$ksud services",
            timeoutSec = 25,
            fatal = false,
        ),
        SoftRebootStep(
            label = "restart zygote",
            command = "setprop ctl.restart zygote",
            timeoutSec = 8,
            fatal = true,
        ),
    )

    /**
     * su candidates across KernelSU / Magisk layouts.  `/system/bin/su` is
     * bind-mounted by KernelSU and may be missing in an old app mount
     * namespace right after a soft reboot; `hasSuBinary` lets the UI tell the
     * user to reopen the app instead of failing with an obscure ENOENT.
     */
    fun suCandidates(): List<String> = listOf(
        "/system/bin/su",
        "/system/xbin/su",
        "/data/adb/ksu/bin/su",
        "/debug_ramdisk/su",
        "/sbin/su",
        "/su/bin/su",
    )

    fun hasSuBinary(): Boolean = suCandidates().any { File(it).exists() }

    fun resolveSu(): String =
        suCandidates().firstOrNull { File(it).exists() } ?: "su"
}

/**
 * Runs `su -c` commands with a shell-level timeout when toybox timeout is
 * available, plus a Java-side fallback that forcibly destroys the process.
 * Child output is consumed on a separate thread so a verbose module script
 * cannot block on a full pipe.
 */
internal class RootCommandRunner(
    private val su: String,
    private val logFile: File? = null,
    private val log: (String) -> Unit = {},
) : RootCommandExecutor {

    override fun run(
        command: String,
        timeoutSec: Long,
        label: String,
        streamOutput: Boolean,
    ): CommandResult {
        val timeoutBinary = if (File("/system/bin/timeout").exists()) "/system/bin/timeout" else null
        val wrapped = if (timeoutBinary != null) {
            "$timeoutBinary -k 2 ${timeoutSec}s $command"
        } else {
            command
        }
        debug("run [$label] timeout=${timeoutSec}s: $command")
        val process = try {
            ProcessBuilder(su, "-c", wrapped)
                .redirectErrorStream(true)
                .start()
        } catch (t: Throwable) {
            val message = "无法启动 $su: ${t.message ?: t.javaClass.simpleName}"
            debug("$message")
            return CommandResult(-1, message)
        }

        val output = StringBuffer()
        val reader = Thread({
            try {
                process.inputStream.bufferedReader().useLines { lines ->
                    for (line in lines) {
                        synchronized(output) {
                            output.append(line).append('\n')
                        }
                    }
                }
            } catch (_: Throwable) {
            }
        }, "root-command-output")
        reader.isDaemon = true
        reader.start()

        var timedOut = false
        val finished = try {
            process.waitFor(timeoutSec + 4, TimeUnit.SECONDS)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            false
        }
        val exitCode = if (finished) {
            process.exitValue()
        } else {
            timedOut = true
            terminate(process)
            -1
        }
        if (finished && (exitCode == 124 || exitCode == 137)) {
            // toybox timeout: 124 = TERM deadline, 137 = SIGKILL after -k.
            timedOut = true
        }
        runCatching { reader.join(800) }
        val text = synchronized(output) { output.toString().trimEnd() }

        debug("done [$label] rc=$exitCode timedOut=$timedOut output=${text.take(300).replace('\n', ' ')}")
        if (streamOutput) {
            val lines = text.lines().filter { it.isNotBlank() }
            lines.take(80).forEach { line ->
                runCatching { log("$label: $line") }
            }
            if (lines.size > 80) {
                runCatching { log("$label: … 省略 ${lines.size - 80} 行") }
            }
        }
        return CommandResult(exitCode, text, timedOut)
    }

    private fun terminate(process: Process) {
        runCatching { process.destroy() }
        val exited = runCatching { process.waitFor(1, TimeUnit.SECONDS) }.getOrDefault(false)
        if (!exited) {
            runCatching { process.destroyForcibly() }
            runCatching { process.waitFor(1, TimeUnit.SECONDS) }
        }
    }

    private fun debug(line: String) {
        val file = logFile ?: return
        runCatching {
            file.parentFile?.mkdirs()
            file.appendText("[${System.currentTimeMillis()}] $line\n")
        }
    }
}

/**
 * Module-effective soft reboot with verification.
 *
 * Success is reported only after zygote gets a new PID while the kernel boot_id
 * stays the same and the KernelSU LKM is still live. A command returning 0 is
 * not treated as success on its own.
 */
internal class SoftRebootFlow(
    private val runner: RootCommandExecutor,
    private val log: (String) -> Unit,
    private val waitForZygoteMs: Long = 20_000,
    private val nativeWaitForZygoteMs: Long = 20_000,
    private val pollIntervalMs: Long = 500,
    private val sleep: (Long) -> Unit = { Thread.sleep(it) },
) {

    fun run(driver: String, onComplete: (Int, Boolean) -> Unit): Int {
        fun say(line: String) {
            runCatching { log(line) }
        }

        fun finish(code: Int, restarted: Boolean, line: String): Int {
            say(line)
            runCatching { onComplete(code, restarted) }
            return code
        }

        try {
            say("执行框架软重启（不重启内核）…")
            val identity = runner.run("id -u", 30, "root permission", false)
            val identityUid = identity.output.lineSequence()
                .map { it.trim() }
                .lastOrNull { it.isNotEmpty() }
            if (identity.timedOut || identity.code != 0 || identityUid != "0") {
                val why = when {
                    identity.timedOut -> "su 请求超时（可能仍在等待 KernelSU 授权）"
                    else -> "su 返回 ${identity.code}: ${identity.output.take(160).ifBlank { "无输出" }}"
                }
                return finish(
                    SoftRebootPlan.EXIT_SU_FAILED,
                    false,
                    "error: root 权限检查失败 — $why",
                )
            }
            say("root 权限检查通过（uid=0）")

            var ksud: String? = null
            for (candidate in listOf("/data/adb/ksud", "/data/adb/ksu/bin/ksud")) {
                val probe = runner.run("test -x $candidate", 5, "detect ksud", false)
                if (probe.code == 0 && !probe.timedOut) {
                    ksud = candidate
                    break
                }
            }
            if (ksud == null) {
                return finish(
                    SoftRebootPlan.EXIT_KSUD_NOT_FOUND,
                    false,
                    "error: 未找到可执行的 ksud，无法执行软重启",
                )
            }
            say("使用 ksud：$ksud")

            val beforePids = readZygotePids()
            val beforeBoot = readBootId()
            say("重启前 zygote PID=${beforePids.ifEmpty { "未知" }}，boot_id=${beforeBoot.ifEmpty { "未知" }}")

            var restarted = false
            if (SoftRebootPlan.usesKsudSoftReboot(driver)) {
                val step = SoftRebootPlan.nativeSoftRebootStep(ksud)
                val result = runner.run(step.command, step.timeoutSec, step.label, true)
                if (result.code == 0 && !result.timedOut) {
                    say("ksud soft-reboot 已返回，等待 zygote 变化…")
                    restarted = beforePids.isEmpty() ||
                        awaitZygoteChange(beforePids, nativeWaitForZygoteMs)
                    if (!restarted) {
                        say("warn: ksud soft-reboot 已返回，但 zygote PID 未变化；改用分步流程")
                    }
                } else {
                    val why = if (result.timedOut) "超时" else "返回 ${result.code}"
                    say("warn: ksud soft-reboot 失败（$why）；改用分步流程")
                }
            }

            if (!restarted) {
                val legacy = SoftRebootPlan.legacySteps(ksud)
                for (step in legacy) {
                    val result = runner.run(step.command, step.timeoutSec, step.label, true)
                    val ok = result.code == 0 && !result.timedOut
                    if (ok) {
                        say("${step.label} 完成")
                        continue
                    }
                    val why = if (result.timedOut) "超时" else "返回 ${result.code}"
                    if (step.fatal) {
                        return finish(
                            SoftRebootPlan.EXIT_RESTART_COMMAND_FAILED,
                            false,
                            "error: 重启 zygote 命令失败（$why）",
                        )
                    }
                    say("warn: ${step.label} 失败（$why），继续尝试后续步骤")
                }

                if (beforePids.isNotEmpty()) {
                    say("等待 zygote 重启…")
                    restarted = awaitZygoteChange(beforePids, waitForZygoteMs)
                    if (!restarted) {
                        return finish(
                            SoftRebootPlan.EXIT_ZYGOTE_NOT_RESTARTED,
                            false,
                            "error: 重启命令已返回，但 zygote PID 未变化（未确认重启）",
                        )
                    }
                } else {
                    say("warn: 无法读取重启前 zygote PID，仅按命令返回码判定")
                    restarted = true
                }
            }

            val afterPids = readZygotePids()
            say("重启后 zygote PID=${afterPids.ifEmpty { "未知" }}")
            val afterBoot = readBootId()
            if (beforeBoot.isNotEmpty() && afterBoot.isNotEmpty() && beforeBoot != afterBoot) {
                return finish(
                    SoftRebootPlan.EXIT_KERNEL_REBOOTED,
                    true,
                    "error: 检测到内核 boot_id 变化 — 设备发生了完整重启，临时 Root 已失效",
                )
            }
            if (!moduleLive()) {
                return finish(
                    SoftRebootPlan.EXIT_ROOT_LOST,
                    true,
                    "error: zygote 已重启，但 KernelSU 模块不再 Live，Root 已丢失",
                )
            }
            return finish(
                SoftRebootPlan.EXIT_OK,
                true,
                "软重启成功：zygote 已重启，内核未重启，KernelSU 仍为 Live",
            )
        } catch (t: Throwable) {
            return finish(
                SoftRebootPlan.EXIT_UNEXPECTED,
                false,
                "error: 软重启异常 — ${t.message ?: t.javaClass.simpleName}",
            )
        }
    }

    private fun awaitZygoteChange(before: String, timeoutMs: Long): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (true) {
            val now = readZygotePids()
            if (now.isNotEmpty() && now != before) return true
            if (System.currentTimeMillis() >= deadline) return false
            runCatching { sleep(pollIntervalMs.coerceAtLeast(1)) }
        }
    }

    private fun readZygotePids(): String {
        for (command in listOf("pidof zygote64 zygote", "pidof zygote")) {
            val result = runner.run(command, 4, "zygote pid", false)
            val pids = parsePidList(result.output)
            if (pids.isNotEmpty()) return pids
        }
        val ps = runner.run("ps -A -o PID,NAME", 4, "zygote pid", false)
        return ps.output.lineSequence()
            .mapNotNull { line ->
                Regex("^\\s*(\\d+)\\s+zygote(?:64)?\\s*$").find(line)?.groupValues?.get(1)
            }
            .toList()
            .sortedWith(compareBy { it.toIntOrNull() ?: Int.MAX_VALUE })
            .joinToString(" ")
    }

    private fun parsePidList(raw: String): String =
        raw.split(Regex("\\s+"))
            .mapNotNull { it.toIntOrNull() }
            .sorted()
            .joinToString(" ")

    private fun readBootId(): String =
        runner.run("cat /proc/sys/kernel/random/boot_id", 4, "boot id", false)
            .output.lineSequence().firstOrNull()?.trim().orEmpty()

    private fun moduleLive(): Boolean =
        runner.run("grep -q ^kernelsu /proc/modules", 5, "module live", false)
            .let { it.code == 0 && !it.timedOut }
}

internal object SoftRebootRuntime {
    fun run(
        driver: String,
        logFile: File?,
        log: (String) -> Unit,
        onComplete: (Int, Boolean) -> Unit,
    ) {
        val runner = RootCommandRunner(
            su = SoftRebootPlan.resolveSu(),
            logFile = logFile,
            log = log,
        )
        SoftRebootFlow(runner, log).run(driver, onComplete)
    }
}
