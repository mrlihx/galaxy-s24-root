package com.roottimer.app

import android.content.ComponentName
import android.content.Intent
import android.content.ServiceConnection
import android.content.res.Configuration
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import java.util.Locale
import java.util.Date
import java.text.SimpleDateFormat
import android.provider.MediaStore
import android.os.Environment
import android.content.ContentValues
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import com.roottimer.app.ui.Accent
import com.roottimer.app.ui.Danger
import com.roottimer.app.ui.RootScreen
import com.roottimer.app.ui.RootTimerColors
import com.roottimer.app.ui.TextPrimary
import com.roottimer.app.ui.TextSecondary
import com.roottimer.app.ui.Warn
import com.roottimer.app.ui.applyRootTheme
import rikka.shizuku.Shizuku
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 内核校验入口统一放在 [RootTargets]：每个固件构建只放行已按该内核镜像
 * 定标的 payload（当前 DZK2 / DZJ3 / EZK5 / EZL2）。不按系列名或机型名放行，避免把
 * 另一份内核的静态地址/结构偏移套上去导致 panic。
 */
private fun checkKernel(): TargetGate = RootTargets.current()

class MainActivity : ComponentActivity() {

    private val gate: TargetGate = checkKernel()
    private val deviceTarget: String? = gate.target
    private val deviceSupported: Boolean = gate.ok

    private val main = Handler(Looper.getMainLooper())
    private val running = AtomicBoolean(false)

    // ── Compose state ────────────────────────────────────────────────
    private var rootLabel by mutableStateOf("")
    private var rootDetail by mutableStateOf(" ")
    private var rootDot by mutableStateOf(Color(0xFF8B98A5))
    private var shizukuLabel by mutableStateOf("")
    private var shizukuDot by mutableStateOf(Color(0xFF8B98A5))
    private var runLabel by mutableStateOf("")
    private var runEnabled by mutableStateOf(false)
    private var isRunning by mutableStateOf(false)
    private var isSoftRebooting by mutableStateOf(false)
    private var statusText by mutableStateOf("")
    private var statusColor by mutableStateOf(Color(0xFF8B98A5))
    private var moduleMode by mutableStateOf(false)
    private var autoSoftReboot by mutableStateOf(true)
    private var ksuVersion by mutableStateOf(RootService.DRIVER_325)
    private var showRunConfirm by mutableStateOf(false)
    private var showClearConfirm by mutableStateOf(false)
    private var showManagerDialog by mutableStateOf(false)
    private var showRootPermissionDialog by mutableStateOf(false)
    private var rootPermissionDialogMessage by mutableStateOf("")
    private val logs = mutableStateListOf<String>()
    private val logFileLock = Any()
    private var logFile: File? = null

    private var appVersionName by mutableStateOf("")
    private var updateState by mutableStateOf<UpdateUiState>(UpdateUiState.Idle)
    private val updateExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "update-check").apply { isDaemon = true }
    }

    private var boundService: IRootService? = null
    private var serviceBinder: IBinder? = null
    private var boundArgs: Shizuku.UserServiceArgs? = null
    private var binding = false
    private var bindingStartedAt = 0L
    private var lastBindAttemptAt = 0L
    private var bindFailureLogged = false
    private var runRequested = false
    private var lastPermissionRequestAt = 0L
    private var autoSoftRebootPending = false
    private var pendingSoftRebootChecked = false

    private val permissionResultListener =
        Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode != REQ_PERM) return@OnRequestPermissionResultListener
            main.post {
                if (grantResult == PackageManager.PERMISSION_GRANTED) {
                    appendLog(getString(R.string.log_granted))
                    refreshShizukuState()
                    ensureBound()
                } else {
                    appendLog(getString(R.string.log_permission_denied))
                    refreshShizukuState()
                    setStatus(getString(R.string.status_permission_denied), Danger)
                    rootLabel = getString(R.string.root_unknown)
                    rootDetail = getString(R.string.root_unknown_need_permission)
                    rootDot = Warn
                }
            }
        }

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        main.post { refreshShizukuState(requestPermission = true) }
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        main.post {
            boundService = null
            serviceBinder = null
            binding = false
            refreshShizukuState()
        }
    }

    private val conn = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            if (binder == null || !binder.pingBinder()) {
                main.post {
                    binding = false
                    appendLog("warn: Shizuku 服务回调无效，准备重试绑定…")
                    if (runRequested) onBindFailed() else scheduleRebind()
                }
                return
            }
            val service = IRootService.Stub.asInterface(binder)
            val ready = runCatching { service.isReady() }.getOrDefault(false)
            if (!ready) {
                main.post {
                    binding = false
                    serviceBinder = null
                    appendLog("warn: Shizuku UserService 未就绪，准备重试绑定…")
                    if (runRequested) onBindFailed() else scheduleRebind()
                }
                return
            }
            serviceBinder = binder
            boundService = service
            binding = false
            bindFailureLogged = false
            main.removeCallbacks(bindTimeout)
            if (runRequested) {
                runRequested = false
                main.post { launch(service) }
            } else {
                main.post { updateRootBadge() }
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            serviceBinder = null
            boundService = null
            binding = false
            main.post {
                main.removeCallbacks(bindTimeout)
                if (running.get()) {
                    abortRun("Shizuku 服务已断开（执行中断）")
                } else {
                    appendLog("warn: Shizuku UserService 已断开，稍后重试绑定")
                    refreshShizukuState()
                }
            }
        }
    }

    private fun isShizukuAlive(): Boolean =
        runCatching { Shizuku.pingBinder() }.getOrDefault(false)

    private fun shizukuPermissionGranted(): Boolean =
        runCatching { Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED }
            .getOrDefault(false)

    /** A bound handle is only trusted while its binder and remote service still answer. */
    private fun isServiceUsable(service: IRootService? = boundService): Boolean {
        val svc = service ?: return false
        val binder = serviceBinder ?: return false
        return try {
            binder.isBinderAlive && binder.pingBinder() && svc.isReady()
        } catch (_: Throwable) {
            false
        }
    }

    private val bindTimeout = Runnable {
        if (!running.get()) return@Runnable
        if (boundService != null && isServiceUsable()) return@Runnable
        abortRun(getString(R.string.status_shizuku_bind_failed))
    }

    private fun scheduleRebind() {
        bindTimeout.let { main.removeCallbacks(it) }
        main.postDelayed({
            if (!running.get() && isShizukuAlive() && shizukuPermissionGranted()) {
                ensureBound(force = true)
            }
        }, 600L)
    }

    private fun onBindFailed() {
        binding = false
        main.removeCallbacks(bindTimeout)
        if (runRequested) {
            abortRun(getString(R.string.status_shizuku_bind_failed))
        } else {
            updateRootBadge()
        }
    }

    private fun abortRun(message: String) {
        runRequested = false
        main.removeCallbacks(bindTimeout)
        binding = false
        running.set(false)
        isRunning = false
        runLabel = getString(R.string.run_root)
        refreshRunEnabled()
        appendLog("error: $message")
        setStatus(message, Danger)
        updateRootBadge()
    }

    private fun maybeRequestShizukuPermission() {
        if (runCatching { checkPermission() }.getOrDefault(false)) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastPermissionRequestAt < 2500L) return
        lastPermissionRequestAt = now
        runCatching { Shizuku.requestPermission(REQ_PERM) }
            .onFailure { appendLog("error: 请求 Shizuku 权限失败: ${it.message}") }
    }

    /**
     * Single source of truth for the Shizuku status row. Always derives the
     * label/dot from the live binder + permission state, so a stale "disconnected"
     * banner can never coexist with a "connected" row after a binder restart.
     */
    private fun refreshShizukuState(requestPermission: Boolean = false) {
        if (!isShizukuAlive()) {
            shizukuLabel = getString(R.string.shizuku_disconnected)
            shizukuDot = Danger
            boundService = null
            serviceBinder = null
            binding = false
            if (!running.get()) runEnabled = false
            setStatus(getString(R.string.status_shizuku_dead), Danger)
            if (runRequested) abortRun(getString(R.string.status_shizuku_dead))
            updateRootBadge()
            return
        }
        val permitted = shizukuPermissionGranted()
        if (permitted) {
            shizukuLabel = getString(R.string.shizuku_connected_authorized)
            shizukuDot = Accent
            if (deviceSupported && !running.get() && !isSoftRebooting) runEnabled = true
            clearStaleShizukuStatus()
            ensureBound()
        } else {
            shizukuLabel = getString(R.string.shizuku_connected_unauthorized)
            shizukuDot = Warn
            if (deviceSupported && !running.get() && !isSoftRebooting) runEnabled = true
            if (requestPermission) maybeRequestShizukuPermission()
        }
        updateRootBadge()
    }

    private fun clearStaleShizukuStatus() {
        val stale = setOf(
            getString(R.string.status_shizuku_start),
            getString(R.string.status_shizuku_dead),
            getString(R.string.status_requesting),
            getString(R.string.status_permission_denied),
            getString(R.string.status_shizuku_bind_failed),
        )
        if (statusText in stale) {
            val warning = gate.warning
            if (warning != null) setStatus(warning, Warn) else setStatus("", TextSecondary)
        }
    }

    /**
     * Bind the UserService for status queries (and reuse it for runs).
     *
     * Robust against the two states that used to leave the UI stuck on
     * "正在连接 Shizuku 服务…":
     *  - a stale/dead [boundService] left over from a previous Shizuku session;
     *  - a bind callback that never arrives (watchdog in [updateRootBadge] /
     *    [bindTimeout] retries, then reports a visible failure instead of hanging).
     */
    private fun ensureBound(force: Boolean = false) {
        if (!isShizukuAlive() || !shizukuPermissionGranted()) return
        if (boundService != null) {
            if (isServiceUsable()) return
            // Never tear down the UserService while an exploit may be parked in it.
            if (running.get()) return
            boundService = null
            serviceBinder = null
        }
        val now = SystemClock.elapsedRealtime()
        if (!force) {
            if (binding && now - bindingStartedAt < BIND_TIMEOUT_MS) return
            if (now - lastBindAttemptAt < BIND_RETRY_COOLDOWN_MS) return
        } else if (binding && now - bindingStartedAt < BIND_FORCE_SETTLE_MS) {
            return
        }
        binding = false
        // Detach a previous, never-completed bind attempt (keep the process).
        boundArgs?.let { old -> runCatching { Shizuku.unbindUserService(old, conn, false) } }
        lastBindAttemptAt = now
        binding = true
        bindingStartedAt = now
        val args = Shizuku.UserServiceArgs(
            ComponentName(packageName, RootService::class.java.name)
        )
            // The UserService owns the parked exploit. It must outlive the
            // Activity (rotation, theme change, Back, or process reclaim).
            .daemon(true)
            .processNameSuffix("roottimer")
            .debuggable(false)
            // MUST be bumped whenever RootTargets/RootService behavior changes
            // (e.g. adding a firmware profile): Shizuku reuses an already
            // running UserService with the same version, so its stale classes
            // would keep rejecting new builds. v7: EZL2 support.
            .version(7)
        boundArgs = args
        val result = runCatching { Shizuku.bindUserService(args, conn) }
        if (result.isFailure) {
            binding = false
            val message = result.exceptionOrNull()?.message ?: "unknown"
            if (!bindFailureLogged) {
                appendLog("error: 绑定 Shizuku 服务失败: $message")
                bindFailureLogged = true
            }
            onBindFailed()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val nightMask = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        applyRootTheme(nightMask == Configuration.UI_MODE_NIGHT_YES)
        enableEdgeToEdge()
        cleanupRemovedAutoRootArtifacts()
        logFile = File(filesDir, "root_logs.txt")
        restoreLogs()
        moduleMode = getSharedPreferences(Prefs.NAME, MODE_PRIVATE)
            .getBoolean(Prefs.MODE_LSPD, false)
        autoSoftReboot = getSharedPreferences(Prefs.NAME, MODE_PRIVATE)
            .getBoolean(Prefs.AUTO_SOFT_REBOOT, true)
        ksuVersion = getSharedPreferences(Prefs.NAME, MODE_PRIVATE)
            .getString(Prefs.KSU_DRIVER, RootService.DRIVER_325)
            ?.takeIf { it == RootService.DRIVER_331 || it == RootService.DRIVER_332 }
            ?: RootService.DRIVER_325
        appVersionName = runCatching {
            packageManager.getPackageInfo(packageName, 0).versionName
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: "?"

        if (!deviceSupported) {
            rootLabel = getString(R.string.root_unsupported)
            rootDetail = gate.reason
            rootDot = Danger
            runEnabled = false
            runLabel = getString(R.string.run_blocked)
            setStatus(gate.reason, Danger)
            appendLog("已阻止执行 —— " + gate.reason)
        } else {
            rootLabel = getString(R.string.root_checking)
            appendLog(gate.reason)
            appendLog("目标固件：$deviceTarget（${Build.VERSION.INCREMENTAL}）")
            gate.warning?.let {
                appendLog("注意：$it")
                setStatus(it, Warn)
            }
        }
        shizukuLabel = getString(R.string.shizuku_checking)
        if (runLabel.isEmpty()) runLabel = getString(R.string.run_root)

        Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
        Shizuku.addBinderDeadListener(binderDeadListener)
        Shizuku.addRequestPermissionResultListener(permissionResultListener)

        if (isShizukuAlive()) {
            refreshShizukuState(requestPermission = true)
        } else {
            shizukuLabel = getString(R.string.shizuku_waiting)
            shizukuDot = Warn
            setStatus(getString(R.string.status_shizuku_start), Warn)
            updateRootBadge()
        }

        setContent {
            MaterialTheme(colorScheme = RootTimerColors) {
                RootScreen(
                    rootLabel = rootLabel,
                    rootDetail = rootDetail,
                    rootDot = rootDot,
                    shizukuLabel = shizukuLabel,
                    shizukuDot = shizukuDot,
                    statusText = statusText,
                    statusColor = statusColor,
                    runLabel = runLabel,
                    runEnabled = runEnabled,
                    isRunning = isRunning,
                    isSoftRebooting = isSoftRebooting,
                    moduleMode = moduleMode,
                    targetLabel = deviceTarget ?: "不支持",
                    autoSoftReboot = autoSoftReboot,
                    ksuVersion = ksuVersion,
                    appVersion = appVersionName,
                    updateState = updateState,
                    logs = logs,
                    onRun = { showRunConfirm = true },
                    onModuleToggle = { checked ->
                        moduleMode = checked
                        getSharedPreferences(Prefs.NAME, MODE_PRIVATE)
                            .edit().putBoolean(Prefs.MODE_LSPD, checked).apply()
                        appendLog(
                            if (checked) "已切换：LSPosed/模块模式（跑 module stage，需框架软重启激活）"
                            else "已切换：标准模式（最快最稳，不加载模块）"
                        )
                    },
                    onAutoSoftRebootToggle = { checked ->
                        autoSoftReboot = checked
                        getSharedPreferences(Prefs.NAME, MODE_PRIVATE)
                            .edit().putBoolean(Prefs.AUTO_SOFT_REBOOT, checked).apply()
                        appendLog(if (checked) "已开启：Root 后自动重启框架（zygote）激活模块，不重启内核" else "已关闭：Root 后不自动软重启")
                    },
                    onKsuVersionChange = { version ->
                        if (version != ksuVersion && !isRunning) {
                            ksuVersion = version
                            getSharedPreferences(Prefs.NAME, MODE_PRIVATE)
                                .edit().putString(Prefs.KSU_DRIVER, version).apply()
                            appendLog(
                                when (version) {
                                    RootService.DRIVER_331 -> "已切换驱动：KernelSU 3.3.1 KDP（需配官方 v3.3.1 管理器；late-load 跑 module stage）"
                                    RootService.DRIVER_332 -> "已切换驱动：KernelSU 3.3.2 KDP（需配官方 v3.3.2 管理器；late-load 跑 module stage）"
                                    else -> "已切换驱动：KernelSU 3.2.5（需配 3.2.5 管理器；--ephemeral）"
                                }
                            )
                        }
                    },
                    onSoftRebootNow = { softRebootNow() },
                    onFixKernelFeatures = { fixKernelFeatures() },
                    onExportLogs = { exportLogs() },
                    onClearLogs = { showClearConfirm = true },
                    onOpenManager = { openManagerApp() },
                    onOpenLsposed = { openLsposed() },
                    onOpenRepo = { openRepo() },
                    onOpenManager325 = { openUrl(getString(R.string.manager_url)) },
                    onOpenManager331 = { openUrl(getString(R.string.manager_url_331)) },
                    onOpenManager332 = { openUrl(getString(R.string.manager_url_332)) },
                    onCheckUpdate = { checkForUpdates() },
                    onOpenUpdate = { openUpdateDownload() },
                )

                if (showRunConfirm) {
                    val alreadyRooted = rootDot == Accent
                    AlertDialog(
                        onDismissRequest = { showRunConfirm = false },
                        title = {
                            Text(
                                stringResource(
                                    if (alreadyRooted) R.string.dialog_rerun_title
                                    else R.string.dialog_run_title
                                ),
                                fontWeight = FontWeight.Bold
                            )
                        },
                        text = {
                            Text(
                                stringResource(
                                    if (alreadyRooted) R.string.dialog_rerun_msg
                                    else R.string.dialog_run_msg
                                )
                            )
                        },
                        confirmButton = {
                            TextButton(onClick = {
                                showRunConfirm = false
                                startRun()
                            }) { Text(stringResource(R.string.dialog_confirm_run), fontWeight = FontWeight.Bold) }
                        },
                        dismissButton = {
                            TextButton(onClick = { showRunConfirm = false }) { Text(stringResource(R.string.dialog_cancel)) }
                        },
                    )
                }

                if (showManagerDialog) {
                    AlertDialog(
                        onDismissRequest = { showManagerDialog = false },
                        title = { Text(stringResource(R.string.manager_dialog_title), fontWeight = FontWeight.Bold) },
                        text = {
                            Text(
                                stringResource(
                                    when (ksuVersion) {
                                        RootService.DRIVER_331 -> R.string.manager_dialog_msg_331
                                        RootService.DRIVER_332 -> R.string.manager_dialog_msg_332
                                        else -> R.string.manager_dialog_msg
                                    }
                                )
                            )
                        },
                        confirmButton = {
                            TextButton(onClick = {
                                showManagerDialog = false
                                openManagerApp()
                            }) { Text(stringResource(R.string.manager_dialog_open), fontWeight = FontWeight.Bold) }
                        },
                        dismissButton = {
                            TextButton(onClick = { showManagerDialog = false }) {
                                Text(stringResource(R.string.manager_dialog_later))
                            }
                        },
                    )
                }

                if (showRootPermissionDialog) {
                    val canRequestRoot = SoftRebootPlan.hasSuBinary()
                    AlertDialog(
                        onDismissRequest = { showRootPermissionDialog = false },
                        title = { Text(stringResource(R.string.root_permission_dialog_title), fontWeight = FontWeight.Bold) },
                        text = { Text(rootPermissionDialogMessage) },
                        confirmButton = {
                            TextButton(onClick = {
                                showRootPermissionDialog = false
                                if (canRequestRoot) softRebootNow() else openManagerApp()
                            }) {
                                Text(
                                    stringResource(
                                        if (canRequestRoot) R.string.root_permission_dialog_request
                                        else R.string.root_permission_dialog_open_manager
                                    ),
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { showRootPermissionDialog = false }) {
                                Text(stringResource(R.string.dialog_cancel))
                            }
                        },
                    )
                }

                if (showClearConfirm) {
                    AlertDialog(
                        onDismissRequest = { showClearConfirm = false },
                        title = { Text("清空运行日志", fontWeight = FontWeight.Bold) },
                        text = { Text("将清空当前显示的日志，并删除本地保存的日志文件，操作不可恢复。") },
                        confirmButton = {
                            TextButton(onClick = {
                                showClearConfirm = false
                                clearLogs()
                            }) { Text("清空", fontWeight = FontWeight.Bold) }
                        },
                        dismissButton = {
                            TextButton(onClick = { showClearConfirm = false }) {
                                Text(stringResource(R.string.dialog_cancel))
                            }
                        },
                    )
                }
            }
        }
    }

    private fun clearLogs() {
        synchronized(logFileLock) {
            logs.clear()
            val f = logFile
            if (f != null) {
                runCatching { if (f.exists()) f.writeText("") }
            }
        }
        setStatus("日志已清空", Accent)
    }

    /** Remove preferences / WorkManager database left by the removed auto-root feature. */
    private fun cleanupRemovedAutoRootArtifacts() {
        runCatching {
            getSharedPreferences(Prefs.NAME, MODE_PRIVATE).edit()
                .remove("auto_root")
                .apply()
        }
        runCatching {
            val dir = noBackupFilesDir
            listOf(
                "androidx.work.workdb",
                "androidx.work.workdb-wal",
                "androidx.work.workdb-shm",
                "androidx.work.workdb-journal",
            ).forEach { name -> File(dir, name).delete() }
        }
    }

    /** Current kernel boot identity; unchanged across soft reboot, changes on real reboot. */
    private fun readBootKey(): String? {
        runCatching {
            File("/proc/sys/kernel/random/boot_id").readText().trim()
        }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { return "boot_id:$it" }
        return runCatching {
            File("/proc/stat").useLines { lines ->
                lines.firstOrNull { it.startsWith("btime ") }
                    ?.trim()?.split(Regex("\\s+"))?.getOrNull(1)
            }
        }.getOrNull()?.takeIf { !it.isNullOrBlank() }?.let { "btime:$it" }
    }

    private fun markRootedSession() {
        val key = readBootKey() ?: return
        runCatching {
            getSharedPreferences(Prefs.NAME, MODE_PRIVATE).edit()
                .putString(Prefs.ROOTED_BOOT_ID, key)
                .commit()
        }
    }

    private fun clearRootedSession() {
        runCatching {
            getSharedPreferences(Prefs.NAME, MODE_PRIVATE).edit()
                .remove(Prefs.ROOTED_BOOT_ID)
                .commit()
        }
    }

    /** true=rooted this boot, false=previous session invalidated by reboot, null=no record. */
    private fun sessionRootState(): Boolean? {
        val stored = getSharedPreferences(Prefs.NAME, MODE_PRIVATE)
            .getString(Prefs.ROOTED_BOOT_ID, null) ?: return null
        val current = readBootKey() ?: return null
        if (stored == current) return true
        clearRootedSession()
        return false
    }

    private fun encodeLogLine(line: String): String =
        line.replace("\\", "\\\\").replace("\r", "").replace("\n", "\\n")

    private fun decodeLogLine(line: String): String {
        if (!line.contains('\\')) return line
        val sb = StringBuilder(line.length)
        var i = 0
        while (i < line.length) {
            val c = line[i]
            if (c == '\\' && i + 1 < line.length) {
                when (line[i + 1]) {
                    'n' -> { sb.append('\n'); i += 2 }
                    '\\' -> { sb.append('\\'); i += 2 }
                    else -> { sb.append(c); i++ }
                }
            } else {
                sb.append(c); i++
            }
        }
        return sb.toString()
    }

    private fun restoreLogs() {
        val f = logFile ?: return
        if (!f.isFile) return
        val loaded = runCatching { f.readLines() }.getOrDefault(emptyList())
        val tail = if (loaded.size > MAX_LOGS) loaded.takeLast(MAX_LOGS) else loaded
        logs.clear()
        tail.forEach { logs.add(decodeLogLine(it)) }
        if (loaded.size > MAX_LOGS) rewriteLogFile()
    }

    private fun rewriteLogFile() {
        val f = logFile ?: return
        runCatching {
            f.writeText(logs.joinToString("\n") { encodeLogLine(it) } + if (logs.isEmpty()) "" else "\n")
        }
    }

    private var autoUpdateCheckStarted = false

    override fun onResume() {
        super.onResume()
        if (!autoUpdateCheckStarted) {
            autoUpdateCheckStarted = true
            checkForUpdates()
        }
        main.post {
            refreshShizukuState()
            if (!pendingSoftRebootChecked) {
                pendingSoftRebootChecked = true
                consumePendingSoftRebootOnLaunch()
            }
        }
        main.post(badgePoller)
    }

    private fun checkForUpdates() {
        if (isFinishing || isDestroyed) return
        if (updateState is UpdateUiState.Checking) return
        val currentVersion = appVersionName
        if (currentVersion.isBlank()) return
        updateState = UpdateUiState.Checking
        updateExecutor.execute {
            val result = runCatching { UpdateChecker.check(currentVersion) }
                .getOrElse { UpdateCheckResult.Failed(UpdateErrorKind.UNKNOWN, it.message) }
            if (isFinishing || isDestroyed) return@execute
            main.post {
                if (!isFinishing && !isDestroyed) {
                    updateState = when (result) {
                        is UpdateCheckResult.UpToDate -> UpdateUiState.UpToDate(
                            currentVersion = result.currentVersion,
                            latestVersion = result.latestVersion,
                        )
                        is UpdateCheckResult.Available -> UpdateUiState.Available(result.info)
                        is UpdateCheckResult.Failed -> UpdateUiState.Error(
                            updateErrorMessage(result)
                        )
                    }
                }
            }
        }
    }

    private fun updateErrorMessage(failed: UpdateCheckResult.Failed): String = when (failed.kind) {
        UpdateErrorKind.NETWORK -> getString(R.string.update_error_network)
        UpdateErrorKind.RATE_LIMIT -> getString(R.string.update_error_rate_limit)
        UpdateErrorKind.HTTP -> getString(R.string.update_error_http, failed.detail ?: "")
        UpdateErrorKind.PARSE -> getString(R.string.update_error_parse)
        UpdateErrorKind.UNSUPPORTED_VERSION -> getString(R.string.update_error_version)
        UpdateErrorKind.UNKNOWN -> getString(R.string.update_error_unknown)
    }

    private fun openUpdateDownload() {
        val info = (updateState as? UpdateUiState.Available)?.info ?: return
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(info.releaseUrl))) }
            .onFailure {
                updateState = UpdateUiState.Error(getString(R.string.update_error_open_browser))
            }
    }

    override fun onPause() {
        super.onPause()
        main.removeCallbacks(badgePoller)
    }

    override fun onDestroy() {
        super.onDestroy()
        updateExecutor.shutdownNow()
        main.removeCallbacks(bindTimeout)
        main.removeCallbacks(autoSoftRebootRunnable)
        autoSoftRebootPending = false
        runCatching { Shizuku.removeBinderReceivedListener(binderReceivedListener) }
        runCatching { Shizuku.removeBinderDeadListener(binderDeadListener) }
        runCatching { Shizuku.removeRequestPermissionResultListener(permissionResultListener) }
        // Never remove the UserService from here: it owns the parked exploit.
        // The service is daemon-bound, so it survives Activity/process death.
        boundArgs?.let { runCatching { Shizuku.unbindUserService(it, conn, false) } }
    }

    private val badgePoller = object : Runnable {
        override fun run() {
            updateRootBadge()
            main.postDelayed(this, 1500)
        }
    }

    private fun updateRootBadge() {
        if (running.get()) return
        // 内核/机型不符合时必须一直停在红字上：既不再轮询 /proc/modules，
        // 也不要把按钮重新点亮（否则用户点下去就是拿错地址踩内存）。
        if (!deviceSupported) {
            rootLabel = getString(R.string.root_unsupported)
            rootDetail = gate.reason
            rootDot = Danger
            runEnabled = false
            runLabel = getString(R.string.run_blocked)
            return
        }
        val direct = try {
            File("/proc/modules").useLines { lines ->
                lines.any { it.startsWith("kernelsu ") }
            }
        } catch (_: Exception) {
            null
        }
        val svcUsable = isServiceUsable()
        if (boundService != null && !svcUsable && !running.get()) {
            // Stale handle from a dead/restarted Shizuku session: drop and rebind.
            boundService = null
            serviceBinder = null
        }
        val viaService = if (direct == null && svcUsable) {
            try {
                boundService?.isRooted()
            } catch (_: Exception) {
                null
            }
        } else null
        val rooted: Boolean? = direct ?: viaService ?: when (sessionRootState()) {
            true -> true
            false -> false
            null -> null
        }
        if (rooted == null) {
            rootLabel = getString(R.string.root_unknown)
            val connected = isShizukuAlive()
            val permitted = connected && shizukuPermissionGranted()
            val now = SystemClock.elapsedRealtime()
            if (permitted && binding && now - bindingStartedAt >= BIND_TIMEOUT_MS) {
                binding = false
                appendLog("warn: Shizuku 服务绑定超时，正在重试…")
                if (runRequested) {
                    abortRun(getString(R.string.status_shizuku_bind_failed))
                }
            }
            val waitingBind = if (binding) {
                true
            } else {
                lastBindAttemptAt > 0 && now - lastBindAttemptAt < BIND_RETRY_COOLDOWN_MS
            }
            rootDetail = when {
                !connected -> getString(R.string.root_unknown_no_shizuku)
                !permitted -> getString(R.string.root_unknown_need_permission)
                boundService != null -> getString(R.string.root_unknown_detail)
                waitingBind -> getString(R.string.root_unknown_binding)
                else -> getString(R.string.root_unknown_bind_failed)
            }
            rootDot = Warn
            if (permitted && boundService == null && !binding && now - lastBindAttemptAt >= BIND_RETRY_COOLDOWN_MS) {
                ensureBound(force = runRequested)
            }
            return
        }
        if (rooted) {
            markRootedSession()
            rootLabel = getString(R.string.root_rooted)
            rootDetail = getString(R.string.root_rooted_detail)
            rootDot = Accent
            runLabel = getString(R.string.run_reroot)
        } else {
            clearRootedSession()
            rootLabel = getString(R.string.root_not_rooted)
            rootDetail = getString(R.string.root_not_detail)
            rootDot = TextSecondary
            runLabel = getString(R.string.run_root)
        }
    }

    private fun startRun() {
        if (!deviceSupported) {
            appendLog("已阻止执行 —— " + gate.reason)
            setStatus(gate.reason, Danger)
            runEnabled = false
            return
        }
        if (isSoftRebooting) {
            appendLog("软重启进行中，暂不能执行 Root")
            return
        }
        if (!isShizukuAlive()) {
            appendLog("error: Shizuku 未连接，请先启动 Shizuku")
            refreshShizukuState()
            return
        }
        if (!running.compareAndSet(false, true)) return
        isRunning = true
        runEnabled = false
        runLabel = getString(R.string.run_running)
        val ts = SimpleDateFormat("MM-dd HH:mm:ss", Locale.US).format(Date())
        appendLog("—— 开始执行 · $ts ——")
        appendLog(getString(R.string.log_run_started))
        runRequested = true
        if (Shizuku.getVersion() >= 11 && !shizukuPermissionGranted()) {
            setStatus(getString(R.string.status_requesting), Warn)
            lastPermissionRequestAt = SystemClock.elapsedRealtime()
            runCatching { Shizuku.requestPermission(REQ_PERM) }
                .onFailure {
                    runRequested = false
                    running.set(false)
                    isRunning = false
                    refreshRunEnabled()
                    appendLog("error: ${it.message}")
                    setStatus(getString(R.string.status_request_failed), Danger)
                }
            return
        }
        val svc = boundService
        if (svc != null && isServiceUsable(svc)) {
            runRequested = false
            launch(svc)
        } else {
            if (svc != null) {
                boundService = null
                serviceBinder = null
            }
            main.removeCallbacks(bindTimeout)
            main.postDelayed(bindTimeout, BIND_TIMEOUT_MS)
            ensureBound(force = true) // onServiceConnected launches it
            if (!binding && !runRequested) return // synchronous failure already aborted
        }
    }

    private fun checkPermission(): Boolean = shizukuPermissionGranted()

    private fun launch(service: IRootService) {
        setStatus(getString(R.string.status_running), Warn)
        val cb = object : IRootCallback.Stub() {
            override fun onLog(line: String) {
                main.post { appendLog(line) }
            }

            override fun onComplete(exitCode: Int, ksuLoaded: Boolean) {
                main.post {
                    appendLog(getString(R.string.log_exit_fmt, exitCode, ksuLoaded))
                    if (ksuLoaded) {
                        markRootedSession()
                        appendLog(getString(R.string.log_root_ok))
                        setStatus(getString(R.string.status_root_ok), Accent)
                        if (moduleMode && autoSoftReboot) {
                            scheduleAutoSoftReboot()
                        }
                        // The "install KernelSU manager" dialog is only
                        // useful once; never nag on every successful run.
                        val mp = getSharedPreferences(Prefs.NAME, MODE_PRIVATE)
                        val dialogKey = Prefs.MANAGER_DIALOG_SHOWN + "_" + ksuVersion
                        if (!mp.getBoolean(dialogKey, false)) {
                            showManagerDialog = true
                            mp.edit().putBoolean(dialogKey, true).apply()
                        }
                    } else if (exitCode == 0) {
                        appendLog(getString(R.string.log_unverified))
                        setStatus(getString(R.string.status_done_unverified), Warn)
                    } else {
                        appendLog(getString(R.string.log_failed))
                        setStatus(getString(R.string.status_failed_fmt, exitCode), Danger)
                    }
                    running.set(false)
                    isRunning = false
                    refreshRunEnabled()
                    updateRootBadge()
                }
            }
        }
        runCatching { service.setMode(moduleMode) }
        runCatching { service.setKsuVersion(ksuVersion) }
        runCatching { service.runExploit(cb) }
            .onFailure {
                main.post {
                    main.removeCallbacks(bindTimeout)
                    appendLog("error: ${it.message}")
                    setStatus(getString(R.string.status_error), Danger)
                    running.set(false)
                    isRunning = false
                    refreshRunEnabled()
                    runLabel = getString(R.string.run_root)
                }
            }
    }

    private fun exportLogs() {
        Thread({
            val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val logTag = deviceTarget ?: "unsupported"
            val name = "GalaxyS24-$logTag-log-$ts.txt"
            val sb = StringBuilder()
            sb.appendLine("Galaxy S24 临时 Root（CVE-2026-98260）诊断日志")
            sb.appendLine("time=$ts")
            sb.appendLine("app=" + runCatching {
                packageManager.getPackageInfo(packageName, 0).versionName
            }.getOrDefault("?"))
            sb.appendLine("target=${deviceTarget ?: "UNSUPPORTED"}")
            sb.appendLine("gate=${if (deviceSupported) "pass" else gate.reason}")
            sb.appendLine("verification=${gate.binding?.verification?.label ?: "-"}")
            sb.appendLine("payload=${gate.profile?.let { "${it.stdPayload} / ${it.lspdPayload}" } ?: "-"}")
            sb.appendLine("model=${Build.MODEL} device=${Build.DEVICE} brand=${Build.BRAND}")
            sb.appendLine("incremental=${Build.VERSION.INCREMENTAL}")
            sb.appendLine("fingerprint=${Build.FINGERPRINT}")
            sb.appendLine("kernel=${System.getProperty("os.version")}")
            sb.appendLine("mode=${if (moduleMode) "LSPosed" else "standard"} autoSoftReboot=$autoSoftReboot")
            sb.appendLine(
                "driver=KernelSU " + when (ksuVersion) {
                    RootService.DRIVER_331 -> "3.3.1 KDP"
                    RootService.DRIVER_332 -> "3.3.2 KDP"
                    else -> "3.2.5"
                }
            )
            sb.appendLine("shizuku=${shizukuLabel} root=${rootLabel}")
            sb.appendLine("--- logs ---")
            logs.forEach { sb.appendLine(it) }
            val text = sb.toString()
            var saved = false
            runCatching {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, name)
                    put(MediaStore.Downloads.MIME_TYPE, "text/plain")
                    put(
                        MediaStore.Downloads.RELATIVE_PATH,
                        Environment.DIRECTORY_DOWNLOADS + "/GalaxyS24-$logTag"
                    )
                }
                val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) }
                    saved = true
                }
            }
            val where = if (saved) {
                "下载/GalaxyS24-$logTag/$name"
            } else {
                runCatching {
                    val f = java.io.File(getExternalFilesDir(null), name)
                    f.writeText(text)
                    f.absolutePath
                }.getOrElse { "保存失败：${it.message}" }
            }
            main.post {
                appendLog("日志已导出：$where")
                setStatus("日志已导出：$where", Accent)
            }
        }, "export-logs").start()
    }

    private fun appendLog(line: String) {
        synchronized(logFileLock) {
            while (logs.size >= MAX_LOGS) logs.removeAt(0)
            logs.add(line)
            val f = logFile ?: return
            runCatching { f.appendText(encodeLogLine(line) + "\n") }
            if (f.length() > MAX_LOG_FILE_BYTES) rewriteLogFile()
        }
    }

    private fun fixKernelFeatures() {
        if (isRunning || isSoftRebooting) {
            appendLog("Root 执行或软重启进行中，暂不能修复特性")
            return
        }
        val svc = boundService
        if (svc != null && isServiceUsable(svc)) {
            appendLog("正在重新应用 KernelSU 特性配置…")
            val cb = object : IRootCallback.Stub() {
                override fun onLog(line: String) {
                    main.post { appendLog(line) }
                }

                override fun onComplete(exitCode: Int, ksuLoaded: Boolean) {
                    main.post {
                        appendLog("特性配置 rc=$exitCode")
                        if (exitCode == 0) setStatus("KernelSU 特性已重新应用（含 SELinux Hide）", Accent)
                        else setStatus("特性配置失败 rc=$exitCode（需要已 root）", Danger)
                        updateRootBadge()
                    }
                }
            }
            runCatching { svc.fixKernelFeatures(cb) }
                .onFailure { appendLog("修复特性请求失败: ${it.message}") }
            return
        }
        if (svc != null) {
            boundService = null
            serviceBinder = null
        }
        if (!hasRootedSession()) {
            appendLog("请先完成 Root，或连接并授权 Shizuku 后再修复特性")
            ensureBound()
            return
        }

        appendLog("Shizuku 服务不可用，改用 App 的 root 权限执行 feature load…")
        Thread({
            val runner = RootCommandRunner(
                su = SoftRebootPlan.resolveSu(),
                logFile = File(filesDir, "fix-kernel-features.log"),
                log = { line -> main.post { appendLog(line) } },
            )
            val result = runner.run(
                command = "/data/adb/ksud feature load",
                timeoutSec = 30,
                label = "feature load",
                streamOutput = true,
            )
            main.post {
                appendLog("特性配置 rc=${result.code}" + if (result.timedOut) "（超时）" else "")
                if (result.code == 0 && !result.timedOut) {
                    setStatus("KernelSU 特性已重新应用（含 SELinux Hide）", Accent)
                } else {
                    setStatus("特性配置失败 rc=${result.code}（需要已 root）", Danger)
                }
                updateRootBadge()
            }
        }, "fix-kernel-features-direct").start()
    }

    private fun hasRootedSession(): Boolean =
        rootDot == Accent || sessionRootState() == true

    private fun refreshRunEnabled() {
        runEnabled = deviceSupported && !isRunning && !isSoftRebooting &&
            isShizukuAlive() && shizukuPermissionGranted()
    }

    private val autoSoftRebootRunnable = Runnable {
        if (!autoSoftRebootPending) return@Runnable
        autoSoftRebootPending = false
        softRebootNow(automatic = true)
    }

    private fun scheduleAutoSoftReboot() {
        if (autoSoftRebootPending || isSoftRebooting) return
        autoSoftRebootPending = true
        isSoftRebooting = true
        setStatus("Root 成功，2 秒后自动软重启…", Warn)
        appendLog("2 秒后自动软重启（zygote 重启期间 App 可能退出）")
        main.removeCallbacks(autoSoftRebootRunnable)
        main.postDelayed(autoSoftRebootRunnable, 2000)
    }

    private fun softRebootNow(automatic: Boolean = false) {
        if (isRunning) {
            if (automatic) {
                autoSoftRebootPending = false
                isSoftRebooting = false
            }
            appendLog("Root 执行中，暂不能软重启")
            return
        }
        if (automatic) {
            appendLog("自动软重启开始…")
        } else {
            if (isSoftRebooting) {
                appendLog("软重启正在执行，请勿重复点击")
                return
            }
            if (!hasRootedSession()) {
                // No root yet: ask KernelSU for su (shows its superuser
                // prompt) instead of silently refusing the soft reboot.
                isSoftRebooting = true
                appendLog("尚未获得 Root 权限，申请 Root 权限…")
                requestRootPermissionForSoftReboot()
                return
            }
            isSoftRebooting = true
            setStatus("正在准备软重启…", Warn)
            appendLog("手动触发软重启…")
        }
        if (!SOFT_REBOOT_GATE.compareAndSet(false, true)) {
            autoSoftRebootPending = false
            isSoftRebooting = false
            appendLog("软重启正在执行，请勿重复点击")
            return
        }
        autoSoftRebootPending = false
        val driver = ksuVersion
        val svc = boundService
        if (svc != null && isServiceUsable(svc)) {
            appendLog("通过 Shizuku UserService 执行软重启（driver=$driver）")
            markSoftRebootPending()
            val cb = object : ISoftRebootCallback.Stub() {
                override fun onLog(line: String) {
                    main.post { appendLog(line) }
                }

                override fun onComplete(exitCode: Int, restarted: Boolean) {
                    main.post { finishSoftReboot(exitCode, restarted) }
                }
            }
            runCatching { svc.softRebootNow(driver, cb) }
                .onFailure {
                    appendLog("Shizuku 软重启请求失败: ${it.message}；改用直接 root")
                    boundService = null
                    serviceBinder = null
                    startDirectRootSoftReboot(driver)
                }
            return
        }
        if (svc != null) {
            boundService = null
            serviceBinder = null
        }
        appendLog("Shizuku 服务不可用，改用 App 的 root 权限（KernelSU 可能弹窗）…")
        startDirectRootSoftReboot(driver)
    }

    /**
     * Ask for Root permission (KernelSU superuser prompt) before a manual
     * soft reboot. Runs `su -c id -u`; on grant we continue into the normal
     * soft-reboot path, on denial/timeout an in-app dialog lets the user retry.
     */
    private fun requestRootPermissionForSoftReboot() {
        if (!SoftRebootPlan.hasSuBinary()) {
            isSoftRebooting = false
            appendLog("未检测到 su，无法申请 Root 权限")
            refreshRunEnabled()
            updateRootBadge()
            showRootPermissionRequest(getString(R.string.root_permission_no_su_detail))
            return
        }
        setStatus(getString(R.string.status_requesting_root), Warn)
        appendLog(getString(R.string.root_permission_requesting))
        Thread({
            val runner = RootCommandRunner(
                su = SoftRebootPlan.resolveSu(),
                logFile = File(filesDir, "softreboot.log"),
                log = { line -> main.post { appendLog(line) } },
            )
            val result = runner.run("id -u", 60, "root permission", false)
            main.post {
                val uid = result.output.lineSequence()
                    .map { it.trim() }
                    .lastOrNull { it.isNotEmpty() }
                if (!result.timedOut && result.code == 0 && uid == "0") {
                    appendLog(getString(R.string.root_permission_granted))
                    markRootedSession()
                    rootDot = Accent
                    rootLabel = getString(R.string.root_rooted)
                    rootDetail = getString(R.string.root_rooted_detail)
                    isSoftRebooting = false
                    softRebootNow()
                } else {
                    val why = when {
                        result.timedOut -> "等待 KernelSU 授权超时"
                        else -> "su 返回 ${result.code}: ${result.output.take(160).ifBlank { "无输出" }}"
                    }
                    appendLog("Root 权限申请失败：$why")
                    isSoftRebooting = false
                    setStatus(getString(R.string.status_root_permission_denied), Danger)
                    refreshRunEnabled()
                    updateRootBadge()
                    showRootPermissionRequest(why)
                }
            }
        }, "root-permission-request").start()
    }

    private fun showRootPermissionRequest(detail: String? = null) {
        val base = getString(R.string.root_permission_dialog_msg)
        rootPermissionDialogMessage = if (detail.isNullOrBlank() || base.contains(detail.trim())) {
            base
        } else {
            "$base\n$detail"
        }
        showRootPermissionDialog = true
    }

    private fun startDirectRootSoftReboot(driver: String) {
        markSoftRebootPending()
        appendLog("直接 root 通道：driver=$driver")
        Thread({
            SoftRebootRuntime.run(
                driver = driver,
                logFile = File(filesDir, "softreboot.log"),
                log = { line -> main.post { appendLog(line) } },
                onComplete = { code, restarted ->
                    main.post { finishSoftReboot(code, restarted) }
                },
            )
        }, "soft-reboot-direct").start()
    }

    private fun finishSoftReboot(code: Int, restarted: Boolean) {
        SOFT_REBOOT_GATE.set(false)
        isSoftRebooting = false
        autoSoftRebootPending = false
        clearSoftRebootPending()
        if (code == SoftRebootPlan.EXIT_OK && restarted) {
            appendLog("软重启成功：zygote 已重启，内核未重启，KernelSU 仍为 Live")
            setStatus("软重启成功（内核未重启）", Accent)
        } else {
            val reason = softRebootFailureMessage(code)
            appendLog("软重启失败（$code）：$reason")
            setStatus("软重启失败：$reason", Danger)
            if (code == SoftRebootPlan.EXIT_SU_FAILED) {
                showRootPermissionRequest(reason)
            }
        }
        refreshRunEnabled()
        updateRootBadge()
    }

    private fun softRebootFailureMessage(code: Int): String = when (code) {
        SoftRebootPlan.EXIT_SU_FAILED -> "root权限不可用或KernelSU授权失败"
        SoftRebootPlan.EXIT_KSUD_NOT_FOUND -> "未找到可执行的 ksud"
        SoftRebootPlan.EXIT_RESTART_COMMAND_FAILED -> "重启 zygote 命令失败"
        SoftRebootPlan.EXIT_ZYGOTE_NOT_RESTARTED -> "zygote PID 未变化，未确认重启"
        SoftRebootPlan.EXIT_KERNEL_REBOOTED -> "检测到内核已完整重启，临时 Root 已失效"
        SoftRebootPlan.EXIT_ROOT_LOST -> "zygote 已重启但 KernelSU 不再 Live"
        SoftRebootPlan.EXIT_UNEXPECTED -> "执行冲突或发生异常"
        else -> "未知错误"
    }

    private fun markSoftRebootPending(): Boolean {
        val key = readBootKey() ?: return false
        return runCatching {
            getSharedPreferences(Prefs.NAME, MODE_PRIVATE).edit()
                .putString(
                    Prefs.SOFT_REBOOT_PENDING,
                    "$key|${System.currentTimeMillis()}|$PROCESS_TOKEN",
                )
                .commit()
        }.getOrDefault(false)
    }

    private fun clearSoftRebootPending() {
        runCatching {
            getSharedPreferences(Prefs.NAME, MODE_PRIVATE).edit()
                .remove(Prefs.SOFT_REBOOT_PENDING)
                .apply()
        }
    }

    private fun consumePendingSoftRebootOnLaunch() {
        val pref = getSharedPreferences(Prefs.NAME, MODE_PRIVATE)
        val raw = pref.getString(Prefs.SOFT_REBOOT_PENDING, null) ?: return
        val parts = raw.split('|')
        if (parts.size >= 3 && parts[2] == PROCESS_TOKEN) {
            // Same app process: this is an Activity recreation while the
            // request is still running, not proof that a soft reboot happened.
            return
        }
        clearSoftRebootPending()
        val storedKey = parts.firstOrNull().orEmpty()
        val timestamp = parts.getOrNull(1)?.toLongOrNull()
        val currentKey = readBootKey()
        if (currentKey != null && storedKey.isNotEmpty() && storedKey != currentKey) {
            appendLog("上次软重启请求后检测到完整重启（boot_id 已变化），临时 Root 已失效")
            setStatus("上次软重启请求后设备已重启，临时 Root 已失效", Warn)
            return
        }
        val age = timestamp?.let { System.currentTimeMillis() - it }
        if (storedKey.isNotEmpty() && currentKey != null && storedKey == currentKey &&
            age != null && age in 0..120_000
        ) {
            appendLog("上次软重启请求后 App 已重新启动，内核 boot_id 未变；临时 Root 应仍有效")
            setStatus("上次软重启已执行（内核未重启）", Accent)
        } else {
            appendLog("发现过期的软重启待确认记录，已清理")
        }
    }

    private fun openManagerApp() {
        val url = getString(
            when (ksuVersion) {
                RootService.DRIVER_331 -> R.string.manager_url_331
                RootService.DRIVER_332 -> R.string.manager_url_332
                else -> R.string.manager_url
            }
        )
        openAppOrUrl("me.weishu.kernelsu", url)
    }

    private fun openLsposed() {
        openAppOrUrl("org.lsposed.manager", null)
    }

    private fun openRepo() {
        openUrl(getString(R.string.repo_url))
    }

    private fun openUrl(url: String) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            .onFailure { appendLog("打开链接失败: ${it.message}") }
    }

    private fun openAppOrUrl(pkg: String, url: String?) {
        val launch = packageManager.getLaunchIntentForPackage(pkg)
        if (launch != null) {
            runCatching { startActivity(launch) }
                .onFailure { appendLog("打开 $pkg 失败: ${it.message}") }
            return
        }
        if (url != null) {
            runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                .onFailure { appendLog("打开链接失败: ${it.message}") }
        } else {
            appendLog("未安装 $pkg")
        }
    }

    private fun setStatus(text: String, color: Color) {
        statusText = text
        statusColor = color
    }

    companion object {
        private val PROCESS_TOKEN = java.util.UUID.randomUUID().toString()
        private val SOFT_REBOOT_GATE = AtomicBoolean(false)
        private const val REQ_PERM = 101
        private const val BIND_TIMEOUT_MS = 6000L
        private const val BIND_FORCE_SETTLE_MS = 1000L
        private const val BIND_RETRY_COOLDOWN_MS = 1500L
        private const val MAX_LOGS = 2000
        private const val MAX_LOG_FILE_BYTES = 512 * 1024L
    }
}
