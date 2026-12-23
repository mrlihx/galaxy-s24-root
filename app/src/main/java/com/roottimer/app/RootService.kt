package com.roottimer.app

import android.content.Context
import android.os.Build
import android.os.Process
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Shizuku UserService: runs the CVE-2026-98260 SamTimer chain as the shell user.
 *
 * This is the stable UMH flow:
 *  1. stage uhexec / action / KDP-patched ksud (3.2.5 or 3.3.1) into /data/local/tmp
 *  2. raise tracefs headroom
 *  3. run libtimer.so umhpipe: timer UAF -> pipe read/write -> fake workqueue
 *     -> call_usermodehelper -> uhexec -> ksud late-load
 *  4. leave the exploit parked (it must not be killed while it holds its page)
 */
class RootService(private val context: Context) : IRootService.Stub() {

    private val running = AtomicBoolean(false)
    @Volatile private var lspdMode = false
    @Volatile private var autoSoftReboot = true
    @Volatile private var ksuDriver = DRIVER_325

    companion object {
        private const val WORK_DIR = "/data/local/tmp/w"
        private const val KSUD_STAGE_PATH = "/data/local/tmp/.ksud-stage"
        private const val TRACE_BUF = "/sys/kernel/tracing/buffer_size_kb"
        private const val WAIT_SEC = 300L

        // 偏移量与 payload 按固件构建配对，由 RootTargets 统一校验。
        // UserService 是真正落盘的执行者，所以校验必须在这里再做一遍——
        // 就算有人绕过界面直接调用服务也能拦住。
        private const val ASSET_UHEXEC = "uhexec"
        private const val ASSET_ACTION_325 = "umh_action.sh"
        private const val ASSET_ACTION_331 = "umh_action_331.sh"
        private const val ASSET_KSUD_325 = "ksud-s25u-kdp"
        private const val ASSET_KSUD_331 = "ksud-331-kdp"
        private const val ASSET_KSUD_332 = "ksud-332-kdp"
        const val DRIVER_325 = "32525"
        const val DRIVER_331 = "331"
        const val DRIVER_332 = "332"
    }

    override fun setMode(lspd: Boolean) {
        lspdMode = lspd
    }

    override fun setSoftReboot(enabled: Boolean) {
        autoSoftReboot = enabled
    }

    override fun setKsuVersion(version: String) {
        ksuDriver = when (version) {
            DRIVER_331 -> DRIVER_331
            DRIVER_332 -> DRIVER_332
            else -> DRIVER_325
        }
    }

    override fun softRebootNow() {
        Thread({ softReboot(null) }, "soft-reboot-now").start()
    }

    override fun fixKernelFeatures(callback: IRootCallback?) {
        if (callback == null) return
        Thread({
            var rc = 1
            try {
                log(callback, "重新应用 KernelSU 特性配置（ksud feature load）…")
                val p = ProcessBuilder("su", "-c", "/data/adb/ksud feature load")
                    .redirectErrorStream(true)
                    .start()
                p.inputStream.bufferedReader().useLines { lines ->
                    for (line in lines) log(callback, line)
                }
                rc = p.waitFor()
                log(callback, "ksud feature load 结束，rc=$rc")
            } catch (e: Exception) {
                log(callback, "error: ${e.message}")
            } finally {
                runCatching { callback.onComplete(rc, moduleLive()) }
            }
        }, "fix-kernel-features").start()
    }

    override fun isReady(): Boolean {
        val uid = Process.myUid()
        return uid == 2000 || uid == 0
    }

    override fun isRooted(): Boolean = moduleLive()

    override fun destroy() {}

    private fun moduleLive(): Boolean = try {
        File("/proc/modules").useLines { lines ->
            lines.any { it.startsWith("kernelsu ") }
        }
    } catch (_: Exception) {
        false
    }

    override fun runExploit(callback: IRootCallback?) {
        if (callback == null) return
        if (!running.compareAndSet(false, true)) {
            callback.onLog("error: another run is already in progress")
            callback.onComplete(1, false)
            return
        }
        Thread({
            var ok = false
            var rc = 1
            try {
                rc = runChain(callback)
                ok = rc == 0
            } catch (e: Exception) {
                runCatching { callback.onLog("error: ${e.message}") }
            } finally {
                runCatching { callback.onComplete(rc, ok) }
                running.set(false)
            }
        }, "samtimer-runner").start()
    }

    private fun log(callback: IRootCallback?, line: String) {
        if (callback != null) runCatching { callback.onLog(line) }
    }

    private fun stageAsset(name: String, dest: File): Boolean {
        return try {
            dest.parentFile?.mkdirs()
            if (dest.exists() && !dest.delete()) {
                // root-owned leftovers from an earlier boot are common; retry
                // after the app has root once, otherwise report it.
            }
            context.assets.open(name).use { input ->
                dest.outputStream().use { output -> input.copyTo(output) }
            }
            dest.setReadable(true, false)
            dest.setExecutable(true, false)
            true
        } catch (e: Exception) {
            false
        }
    }

    private fun runRootStep(
        su: String,
        command: String,
        logFile: File,
        timeoutSec: Long,
        label: String,
        callback: IRootCallback?,
    ): Boolean {
        log(callback, "软重启步骤：$label")
        runCatching {
            logFile.appendText("[" + System.currentTimeMillis() + "] step $label: $command\n")
        }
        return try {
            val p = ProcessBuilder(su, "-c", command)
                .redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.appendTo(logFile))
                .start()
            val done = p.waitFor(timeoutSec, TimeUnit.SECONDS)
            if (!done) {
                log(callback, "warn: $label 超时（${timeoutSec}s）")
                false
            } else {
                val rc = p.exitValue()
                if (rc == 0) {
                    log(callback, "$label 完成")
                    true
                } else {
                    log(callback, "warn: $label 返回 $rc")
                    false
                }
            }
        } catch (e: Exception) {
            log(callback, "warn: $label 启动/等待异常: ${e.message}")
            false
        }
    }

    /**
     * Module-effective soft reboot (framework/zygote restart, kernel untouched).
     *
     * KernelSU 3.2.5's `ksud soft-reboot` uses init stop/start, which on some
     * Samsung KDP builds escalates into a full device reboot (kernel uptime
     * resets and the temporary root is lost). Instead re-run the module stages
     * and restart zygote directly:
     *   ksud post-fs-data -> ksud services -> setprop ctl.restart zygote
     * The LKM stays loaded and the current boot_id is unchanged.
     */
    private fun softReboot(callback: IRootCallback?) {
        log(callback, "执行框架软重启（重跑 module stage + 重启 zygote，不重启内核）…")
        val logFile = File("/data/local/tmp/samtimer/softreboot.log")
        fun dbg(line: String) {
            runCatching {
                logFile.parentFile?.mkdirs()
                logFile.appendText("[" + System.currentTimeMillis() + "] " + line + "\n")
            }
        }
        dbg("softReboot requested (module-effective)")
        val su = listOf("/system/bin/su", "/system/xbin/su", "su")
            .firstOrNull { it == "su" || File(it).exists() } ?: "su"
        dbg("su=$su")
        log(callback, "su=$su")

        // Locate ksud through su (the service process may not read /data/adb).
        var ksud: String? = null
        for (candidate in listOf("/data/adb/ksud", "/data/adb/ksu/bin/ksud")) {
            val ok = runRootStep(su, "test -x $candidate", logFile, 4, "detect ${candidate.substringAfterLast('/')}", callback)
            if (ok) {
                ksud = candidate
                break
            }
        }
        if (ksud == null) {
            log(callback, "warn: 未找到可执行的 ksud，无法执行软重启")
            dbg("ksud not found")
            return
        }
        dbg("ksud=$ksud")

        // 1) Re-run module post-fs-data scripts.
        if (!runRootStep(su, "$ksud post-fs-data", logFile, 20, "post-fs-data", callback)) {
            log(callback, "warn: post-fs-data 阶段失败，将继续尝试后续步骤")
        }
        // 2) Re-run module service scripts.
        if (!runRootStep(su, "$ksud services", logFile, 20, "services", callback)) {
            log(callback, "warn: services 阶段失败，将继续尝试重启 zygote")
        }
        // 3) Restart Android framework/zygote only; kernel and LKM stay loaded.
        dbg("restarting zygote via setprop ctl.restart zygote")
        val started = runRootStep(su, "setprop ctl.restart zygote", logFile, 6, "restart zygote", callback)
        if (started) {
            log(callback, "框架重启已触发（zygote）；内核未重启，Root/模块保留")
        } else {
            log(callback, "warn: 框架重启命令失败；请在 KernelSU 管理器里手动软重启")
        }
        dbg("softReboot flow finished started=$started")
    }

    private fun runChain(callback: IRootCallback): Int {
        val uid = Process.myUid()
        if (uid != 2000 && uid != 0) {
            log(callback, "error: not running as shell/root (uid=$uid)")
            return 1
        }
        log(callback, "shell context ok (uid=$uid)")

        // 必须在 stage / 提权之前拦住：每份 payload 的锚点和结构偏移
        // 只对对应构建的内核镜像成立；机型或构建不符时不能降级执行。
        val gate = RootTargets.current()
        val profile = gate.profile
        val binding = gate.binding
        if (!gate.ok || profile == null || binding == null) {
            log(callback, "已阻止执行 —— ${gate.reason}")
            log(callback, "本包只对已定标内核执行，不做跨机型/跨构建降级")
            return 1
        }
        val release = System.getProperty("os.version").orEmpty().trim()
        log(callback, "kernel check ok: $release")
        log(callback, "target=${profile.id} model=${Build.MODEL} device=${Build.DEVICE}")
        log(callback, "verification=${binding.verification.label} (${binding.note})")
        log(callback, "incremental=${Build.VERSION.INCREMENTAL}")
        log(callback, "kernel=${System.getProperty("os.version")}")
        if (binding.verification != TargetVerification.VERIFIED) {
            log(callback, "注意：${gate.warning ?: binding.verification.label}")
        }

        if (moduleLive()) {
            log(callback, "KernelSU module already live")
            return 0
        }

        val nativeDir = File(context.applicationInfo.nativeLibraryDir)
        val lspd = lspdMode
        val driver = ksuDriver
        val timerName = if (lspd) profile.lspdPayload else profile.stdPayload
        val timerBin = File(nativeDir, timerName)
        log(callback, "mode=" + (if (lspd) "LSPosed/module-stage" else "standard") + " bin=" + timerName)
        log(callback, "driver=KernelSU " + when (driver) {
            DRIVER_331 -> "3.3.1 KDP"
            DRIVER_332 -> "3.3.2 KDP"
            else -> "3.2.5"
        })
        if (!timerBin.isFile) {
            log(callback, "error: exploit binary missing: ${timerBin.absolutePath}")
            return 1
        }

        val workDir = File(WORK_DIR)
        if (!(workDir.isDirectory || workDir.mkdirs())) {
            log(callback, "error: cannot create $WORK_DIR")
            return 1
        }
        val uhexec = File(workDir, "uhexec")
        val action = File(workDir, "umh_action.sh")
        val ksud = File("/data/local/tmp/ksud-s25u-kdp")
        val stage = File(KSUD_STAGE_PATH)
        val ksudAsset = when (driver) {
            DRIVER_331 -> ASSET_KSUD_331
            DRIVER_332 -> ASSET_KSUD_332
            else -> ASSET_KSUD_325
        }
        val actionAsset = if (driver != DRIVER_325) ASSET_ACTION_331 else ASSET_ACTION_325

        if (!stageAsset(ASSET_UHEXEC, uhexec) ||
            !stageAsset(actionAsset, action) ||
            !stageAsset(ksudAsset, ksud) ||
            !stageAsset(ksudAsset, stage)
        ) {
            log(callback, "error: failed to stage embedded files ($ksudAsset / $actionAsset)")
            return 1
        }
        log(callback, "staged uhexec=${uhexec.length()} action=$actionAsset(${action.length()}) ksud=$ksudAsset(${ksud.length()})")
        log(callback, "staged $KSUD_STAGE_PATH")

        try {
            File(TRACE_BUF).writeText("65536\n")
            log(callback, "trace buffer set to 65536kB")
        } catch (e: Exception) {
            log(callback, "warn: trace buffer write failed (${e.message})")
        }

        log(callback, "starting exploit (umhpipe)...")
        val proc = ProcessBuilder(timerBin.absolutePath, "umhpipe")
            .directory(workDir)
            .redirectErrorStream(true)
            .start()

        val tail = Thread({
            try {
                proc.inputStream.bufferedReader().useLines { lines ->
                    for (line in lines) log(callback, line)
                }
            } catch (_: Exception) {
            }
        }, "samtimer-tail")
        tail.isDaemon = true
        tail.start()

        val deadline = System.currentTimeMillis() + WAIT_SEC * 1000
        while (System.currentTimeMillis() < deadline) {
            if (moduleLive()) {
                log(callback, "KERNELSU_LIVE")
                log(callback, "success; exploit left parked (do not force-stop)")
                if (lspd && autoSoftReboot) {
                    // LSPosed/Zygisk modules only attach to a fresh zygote.
                    // softReboot() uses the module-effective path
                    // (post-fs-data -> services -> ctl.restart zygote) so the
                    // kernel module (and root) survives while LSPosed activates.
                    Thread({
                        try { Thread.sleep(2000) } catch (_: Exception) {}
                        softReboot(callback)
                    }, "soft-reboot-after-root").start()
                }
                return 0
            }
            try {
                Thread.sleep(1000)
            } catch (_: InterruptedException) {
                break
            }
        }

        // Do not kill the exploit: it may hold the fake work page and its
        // zombie chain. A reboot clears it; a kill can panic the kernel.
        log(callback, "error: KernelSU did not appear within ${WAIT_SEC}s (exploit left parked)")
        return 4
    }
}
