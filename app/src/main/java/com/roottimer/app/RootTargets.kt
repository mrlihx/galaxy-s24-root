package com.roottimer.app

import android.os.Build

/**
 * Verification level of one (device, model, firmware build) binding inside a
 * target profile. The exploit payload writes kernel pointers/struct offsets,
 * so "same series" is never enough: only a calibrated kernel image may run.
 */
enum class TargetVerification(val label: String) {
    VERIFIED("已真机验证"),
    CALIBRATED("已定标，待真机复验"),
    REUSED("同平台同构建复用，待真机验证"),
}

/** One device/model alias covered by a target profile. */
data class ModelSupport(
    val model: String,
    val verification: TargetVerification,
    val note: String,
)

/**
 * A calibrated payload target. Every profile is tied to ONE kernel build
 * (`kernelBase` + `buildCode`) and to the exact model/device pairs whose kernel
 * image it was calibrated against. New firmware builds must be added as new
 * profiles (with their own payload binaries); do not widen an existing one.
 */
data class TargetProfile(
    val id: String,
    val kernelBase: String,
    val buildCode: String,
    val deviceModels: Map<String, List<ModelSupport>>,
    val stdPayload: String,
    val lspdPayload: String,
) {
    fun binding(device: String, model: String): ModelSupport? =
        deviceModels[device]?.firstOrNull { it.model == model }
}

enum class S24Platform {
    /** Snapdragon 8 Gen 3 / SM8650, Samsung codename e1q/e2q/e3q ("pineapple"). */
    PINEAPPLE,
    /** Exynos 2400, codename e1s/e2s. */
    EXYNOS_2400,
    /** Galaxy S24 FE, Exynos 2400e, codename r12s/essi. */
    EXYNOS_2400E_FE,
    NOT_S24,
}

data class S24Variant(
    val platform: S24Platform,
    val isS24Family: Boolean,
)

object RootTargets {
    const val KERNEL_BUILD = "6.1.145-android14-11-3254743"

    const val KERNEL_BUILD_EZK5 = "6.1.162-android14-11-3610365"

    const val PAYLOAD_STD_DZK2 = "libtimer_std.so"
    const val PAYLOAD_LSPD_DZK2 = "libtimer_lspd.so"
    const val PAYLOAD_STD_DZJ3 = "libtimer_std_dzj3.so"
    const val PAYLOAD_LSPD_DZJ3 = "libtimer_lspd_dzj3.so"
    const val PAYLOAD_STD_EZK5 = "libtimer_std_ezk5.so"
    const val PAYLOAD_LSPD_EZK5 = "libtimer_lspd_ezk5.so"

    private fun models(device: String, vararg rows: Pair<String, Pair<TargetVerification, String>>) =
        device to rows.map { (model, meta) -> ModelSupport(model, meta.first, meta.second) }

    /**
     * DZK2: calibrated on S9210ZCS6DZK2 (SM-S9210 / e1q, device-tested).
     * S9280ZCS6DZK2 has the same offsets (only 7 unused .rodata symbols differ
     * by 0x3b); S9260ZCS6DZK2 shares the pineapple platform/build but has no
     * device log yet.
     */
    val DZK2 = TargetProfile(
        id = "DZK2",
        kernelBase = KERNEL_BUILD,
        buildCode = "DZK2",
        deviceModels = mapOf(
            models("e1q", "SM-S9210" to (TargetVerification.VERIFIED to "S9210ZCS6DZK2 真机实测通过")),
            models("e2q", "SM-S9260" to (TargetVerification.REUSED to "S9260ZCS6DZK2 同平台同构建，尚无真机验证记录")),
            models("e3q", "SM-S9280" to (TargetVerification.CALIBRATED to "S9280ZCS6DZK2 静态定标一致，待真机复验")),
        ),
        stdPayload = PAYLOAD_STD_DZK2,
        lspdPayload = PAYLOAD_LSPD_DZK2,
    )

    /**
     * DZJ3: calibrated on S9280ZCS6DZJ3 (SM-S9280 / e3q, device-tested) and
     * S9210ZCS6DZJ3 (SM-S9210 / e1q, same kernel image, v3.1-e1q). S9260 shares
     * the same platform/kernel build but has no direct verification yet.
     */
    val DZJ3 = TargetProfile(
        id = "DZJ3",
        kernelBase = KERNEL_BUILD,
        buildCode = "DZJ3",
        deviceModels = mapOf(
            models("e1q", "SM-S9210" to (TargetVerification.VERIFIED to "S9210ZCS6DZJ3 与 S9280ZCS6DZJ3 共用内核镜像")),
            models("e2q", "SM-S9260" to (TargetVerification.REUSED to "S9260ZCS6DZJ3 同平台同构建，尚无真机验证记录")),
            models("e3q", "SM-S9280" to (TargetVerification.VERIFIED to "S9280ZCS6DZJ3 真机实测通过")),
        ),
        stdPayload = PAYLOAD_STD_DZJ3,
        lspdPayload = PAYLOAD_LSPD_DZJ3,
    )

    /**
     * EZK5: One UI 9 / Android 17, calibrated from S9210ZCU6EZK5 boot.img
     * (6.1.162-android14-11-3610365). CVE-2026-98260 is still present but the
     * kernel offsets differ from DZK2/DZJ3 (own payloads). S9210ZCU6EZK5 is
     * device-tested with all three KernelSU drivers (3.2.5 / 3.3.1 / 3.3.2).
     * S9260ZCU6EZK5 / S9280ZCU6EZK5 boot.img were cross-checked: same
     * symbol addresses, BTF layouts and exploit call sites (only a few
     * unused .rodata strings shift), so the same payload covers them.
     */
    val EZK5 = TargetProfile(
        id = "EZK5",
        kernelBase = KERNEL_BUILD_EZK5,
        buildCode = "EZK5",
        deviceModels = mapOf(
            models("e1q", "SM-S9210" to (TargetVerification.VERIFIED to "S9210ZCU6EZK5 真机实测通过（KSU 3.2.5 / 3.3.1 / 3.3.2）")),
            models("e2q", "SM-S9260" to (TargetVerification.CALIBRATED to "S9260ZCU6EZK5 静态定标与 S9210 一致（仅 7 个未使用 .rodata 符号位移），待真机复验")),
            models("e3q", "SM-S9280" to (TargetVerification.CALIBRATED to "S9280ZCU6EZK5 静态定标与 S9210 一致（仅 4 个未使用 .rodata 符号位移），待真机复验")),
        ),
        stdPayload = PAYLOAD_STD_EZK5,
        lspdPayload = PAYLOAD_LSPD_EZK5,
    )

    /**
     * EZL2: December 2026 security update on top of One UI 9 / Android 17.
     * Kernel is still 6.1.162-android14-11-3610365; static diff of
     * S9210ZCS6EZL2 vs S9210ZCU6EZK5 shows changes only in the networking
     * stack (skb GRO/segment/coalesce, ip_append_page, esp/esp6 input).
     * Every exploit constant (static symbols, kmem_cache_alloc return sites,
     * BTF layouts, selinux_state/anon_pipe_buf_ops data) is unchanged, and
     * CVE-2026-98260 is still unfixed (begin_new_exec order identical), so
     * the EZK5 payloads are reused. S9210ZCS6EZL2 boot.img was derived from
     * the official EZK5->EZL2 incremental OTA (boot.img.p); S9260ZCS6EZL2 /
     * S9280ZCS6EZL2 boot.img were extracted from their official AP packages.
     * All three share the same symbol addresses, BTF layouts and exploit
     * call sites; S9260/S9280 differ only in 7 unused .rodata strings
     * (exactly like the EZK5 trio). S9210ZCS6EZL2 is device-tested (KSU
     * 3.3.2 KDP, 3.513 s, no panic); e2q/e3q device test pending.
     */
    val EZL2 = TargetProfile(
        id = "EZL2",
        kernelBase = KERNEL_BUILD_EZK5,
        buildCode = "EZL2",
        deviceModels = mapOf(
            models("e1q", "SM-S9210" to (TargetVerification.VERIFIED to "S9210ZCS6EZL2 真机实测通过（KSU 3.3.2 KDP，3.513s 到 KSU_LOADED，无 panic）")),
            models("e2q", "SM-S9260" to (TargetVerification.CALIBRATED to "S9260ZCS6EZL2 静态定标与 S9210 一致（仅 7 个未使用 .rodata 符号位移），复用 ezk5 载荷，待真机复验")),
            models("e3q", "SM-S9280" to (TargetVerification.CALIBRATED to "S9280ZCS6EZL2 静态定标与 S9210 一致（仅 7 个未使用 .rodata 符号位移），复用 ezk5 载荷，待真机复验")),
        ),
        stdPayload = PAYLOAD_STD_EZK5,
        lspdPayload = PAYLOAD_LSPD_EZK5,
    )

    val PROFILES: List<TargetProfile> = listOf(DZK2, DZJ3, EZK5, EZL2)

    private val PINEAPPLE_DEVICES = setOf("e1q", "e2q", "e3q")
    private val EXYNOS_2400_DEVICES = setOf("e1s", "e2s")
    private val S24FE_DEVICES = setOf("r12s", "essi")

    fun normalizeModel(raw: String): String =
        raw.trim().uppercase().replace(" ", "").substringBefore("/")

    fun normalizeDevice(raw: String): String = raw.trim().lowercase()

    /**
     * Classify Galaxy S24 family variants for support diagnostics. Device
     * codename is authoritative; model number is only a fallback so unknown
     * codenames still get a useful "not calibrated" message instead of a
     * generic mismatch.
     */
    fun classify(rawDevice: String, rawModel: String): S24Variant {
        val device = normalizeDevice(rawDevice)
        val model = normalizeModel(rawModel)
        val byModel = classifyModel(model)

        val platform = when {
            device in PINEAPPLE_DEVICES -> S24Platform.PINEAPPLE
            device in EXYNOS_2400_DEVICES -> S24Platform.EXYNOS_2400
            device in S24FE_DEVICES -> S24Platform.EXYNOS_2400E_FE
            byModel.isS24Family -> byModel.platform
            else -> S24Platform.NOT_S24
        }
        val isFamily = platform != S24Platform.NOT_S24 || byModel.isS24Family
        return S24Variant(if (isFamily) platform else S24Platform.NOT_S24, isFamily)
    }

    private data class ModelHint(val isS24Family: Boolean, val platform: S24Platform)

    private fun classifyModel(model: String): ModelHint {
        // Exynos 2400 variants (S24/S24+ global + Korea).
        if (model == "SM-S921B" || model == "SM-S921N" ||
            model == "SM-S926B" || model == "SM-S926N"
        ) return ModelHint(true, S24Platform.EXYNOS_2400)
        if (model.startsWith("SM-S721")) return ModelHint(true, S24Platform.EXYNOS_2400E_FE)
        if (model.startsWith("SM-S921") || model.startsWith("SM-S926") ||
            model.startsWith("SM-S928") || model == "SC-51E" || model == "SCG25" ||
            model == "SC-52E" || model == "SCG26"
        ) return ModelHint(true, S24Platform.PINEAPPLE)
        return ModelHint(false, S24Platform.NOT_S24)
    }

    /**
     * Strict firmware gate. Returns a pass only when:
     *  - device/model belongs to a calibrated Galaxy S24 target;
     *  - uname -r starts with the exact calibrated kernel base;
     *  - uname -r equals "<kernelBase>-ab<Build.VERSION.INCREMENTAL>"
     *    (prevents running an old payload after a partial/mismatched update);
     *  - the firmware build code (last 4 chars) has a profile whose device
     *    table contains this exact model.
     */
    fun evaluate(
        rawDevice: String,
        rawModel: String,
        rawKernelRelease: String,
        rawIncremental: String,
    ): TargetGate {
        val device = normalizeDevice(rawDevice)
        val model = normalizeModel(rawModel)
        val release = rawKernelRelease.trim()
        val incremental = rawIncremental.trim()
        val variant = classify(device, model)
        val label = if (model.isBlank()) device else "$device / $model"

        if (!variant.isS24Family) {
            return TargetGate.block("机型不支持：$label，本工具仅适配 Galaxy S24 系列")
        }
        when (variant.platform) {
            S24Platform.EXYNOS_2400 -> return TargetGate.block(
                "平台不支持：$label 为 Exynos 2400 版本，内核镜像/符号与骁龙 8 Gen 3（pineapple）" +
                    "不同，当前载荷未对该平台定标"
            )
            S24Platform.EXYNOS_2400E_FE -> return TargetGate.block(
                "平台不支持：$label 为 Galaxy S24 FE（Exynos 2400e / r12s），使用独立内核镜像，" +
                    "当前载荷未对该机型定标"
            )
            S24Platform.NOT_S24 -> return TargetGate.block("机型不支持：$label，本工具仅适配 Galaxy S24 系列")
            S24Platform.PINEAPPLE -> Unit
        }

        if (release.isBlank()) {
            return TargetGate.block("无法读取内核版本（uname -r 为空）")
        }
        val buildCode = (if (incremental.isNotEmpty()) incremental else release).takeLast(4)
        val profileByCode = PROFILES.firstOrNull { it.buildCode == buildCode }
        // Resolve the calibrated kernel baseline from the profile matched by
        // build code, or (when the build code is unknown) from the uname
        // prefix so mismatched uname/incremental pairs still report the
        // uname-vs-incremental mismatch instead of a generic block.
        val kernelBase = profileByCode?.kernelBase
            ?: PROFILES.firstOrNull { release.startsWith("${it.kernelBase}-ab") }?.kernelBase
            ?: return TargetGate.block(
                "内核未适配：$release\n当前载荷仅定标于 ${
                    PROFILES.map { it.kernelBase }.distinct().joinToString(" / ")
                } 系列；其他内核版本需重新定标"
            )
        if (!release.startsWith("$kernelBase-ab")) {
            return TargetGate.block(
                "内核未适配：$release\n当前载荷仅定标于 $kernelBase 系列；其他内核版本需重新定标"
            )
        }
        if (incremental.isNotEmpty()) {
            val expected = "$kernelBase-ab$incremental"
            if (release != expected) {
                return TargetGate.block(
                    "内核与系统固件不匹配：uname=$release，系统版本=$incremental；已阻止执行"
                )
            }
            val modelToken = model.removePrefix("SM-")
            if (modelToken.isNotEmpty() && !incremental.startsWith(modelToken)) {
                return TargetGate.block(
                    "机型标识与系统版本不一致：model=$model，系统版本=$incremental；已阻止执行"
                )
            }
        }

        val profile = profileByCode
            ?: return TargetGate.block(
                "固件未定标：$buildCode（当前已定标构建：${PROFILES.joinToString(" / ") { it.buildCode }}）\n" +
                    "请勿套用其他构建的载荷，需针对该内核镜像重新定标"
            )
        val binding = profile.binding(device, model)
            ?: return TargetGate.block(
                "该机型版本未定标：$label 不在 ${profile.id} 载荷支持的设备/型号表内" +
                    "（已覆盖：${profile.deviceModels.entries.joinToString("、") { (d, list) ->
                        "$d=${list.joinToString("/") { it.model }}"
                    }}）"
            )
        val warning = if (binding.verification == TargetVerification.VERIFIED) null else
            "${profile.id} @ $model：${binding.verification.label}（${binding.note}）"
        return TargetGate(
            ok = true,
            profile = profile,
            binding = binding,
            target = profile.id,
            reason = "内核校验通过：$release（${binding.verification.label}）",
            warning = warning,
        )
    }

    fun current(): TargetGate = evaluate(
        rawDevice = Build.DEVICE,
        rawModel = Build.MODEL,
        rawKernelRelease = System.getProperty("os.version").orEmpty(),
        rawIncremental = Build.VERSION.INCREMENTAL.orEmpty(),
    )
}

data class TargetGate(
    val ok: Boolean,
    val profile: TargetProfile? = null,
    val binding: ModelSupport? = null,
    val target: String? = null,
    val reason: String = "",
    val warning: String? = null,
) {
    companion object {
        fun block(reason: String) = TargetGate(ok = false, reason = reason)
    }
}
