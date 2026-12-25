package com.roottimer.app

import android.content.Context
import android.os.Build
import android.os.Process
import java.io.File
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
    private val softRebootRunning = AtomicBoolean(false)
    private val featureRunning = AtomicBoolean(false)
    @Volatile private var lspdMode = false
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

    override fun setKsuVersion(version: String) {
        ksuDriver = when (version) {
            DRIVER_331 -> DRIVER_331
            DRIVER_332 -> DRIVER_332
            else -> DRIVER_325
        }
    }

    override fun softRebootNow(driver: String, callback: ISoftRebootCallback?) {
        if (callback == null) return
        if (running.get() || featureRunning.get()) {
            runCatching { callback.onLog("error: Root 执行中，暂不能软重启") }
            runCatching { callback.onComplete(SoftRebootPlan.EXIT_UNEXPECTED, false) }
            return
        }
        if (!softRebootRunning.compareAndSet(false, true)) {
            runCatching { callback.onLog("warn: 软重启已在执行，请勿重复点击") }
            runCatching { callback.onComplete(SoftRebootPlan.EXIT_UNEXPECTED, false) }
            return
        }
        Thread({
            try {
                SoftRebootRuntime.run(
                    driver = driver,
                    logFile = File(SOFT_REBOOT_LOG_PATH),
                    log = { line -> runCatching { callback.onLog(line) } },
                    onComplete = { code, restarted ->
                        runCatching { callback.onComplete(code, restarted) }
                    },
                )
            } catch (t: Throwable) {
                runCatching { callback.onLog("error: 软重启异常 — ${t.message}") }
                runCatching { callback.onComplete(SoftRebootPlan.EXIT_UNEXPECTED, false) }
            } finally {
                softRebootRunning.set(false)
            }
        }, "soft-reboot-now").start()
    }

    override fun fixKernelFeatures(callback: IRootCallback?) {
        if (callback == null) return
        if (running.get() || softRebootRunning.get() || !featureRunning.compareAndSet(false, true)) {
            runCatching { callback.onLog("error: Root 执行或软重启进行中，暂不能修复特性") }
            runCatching { callback.onComplete(4, moduleLive()) }
            return
        }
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
                featureRunning.set(false)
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
        if (softRebootRunning.get() || featureRunning.get()) {
            runCatching { callback.onLog("error: 软重启进行中，暂不能执行 Root") }
            runCatching { callback.onComplete(4, false) }
            return
        }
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
