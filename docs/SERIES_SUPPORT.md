# Galaxy S24 系列支持范围验证与适配记录

> 结论先行：**“S24 系列系统固件均具备相应支持”不成立。**
> 当前 exploit（CVE-2026-98260，SamTimer 链路）的可用性不取决于“是不是 S24”，
> 而取决于三件事同时匹配：**SoC 平台（内核镜像布局）+ 内核构建（uname -r / Image）+
> 为这份镜像定标并编译出的 payload**。相同系列下不同机型、地区、运营商、固件构建
> 可能是完全不同的内核二进制，套用旧载荷轻则失败，重则内核 panic。

## 1. 原项目适配逻辑验证（改动前）

| 环节 | 原实现 | 实际含义 / 限制 |
|---|---|---|
| 设备识别 | `MainActivity.kt` / `RootService.kt`：`SUPPORTED_KERNELS = mapOf("e1q" to setOf("6.1.145-android14-11-3254743-abS9210ZCS6DZK2"))` | **只认 `Build.DEVICE == "e1q"` 且内核整串等于 S9210 DZK2**；`e2q`（S24+）、`e3q`（S24 Ultra）以及任何其他代号在提权前直接拒绝 |
| 固件匹配 | `release.startsWith(KERNEL_BUILD)` + `release in allowed`（整串集合） | 只放行 S9210ZCS6DZK2；同系列其它构建码（DZJ3、DZF2、EZIF、EZJ1…）或同构建码重编内核均拒绝 |
| 适配逻辑 | `native/offsets.h` 仅一套 DZK2 常量（4 个 KASLR 锚点、3 个 `kmem_cache_alloc` 返回地址、全部静态符号地址、结构体偏移、物理加载基址）；`jniLibs` 仅有 `libtimer_std.so` / `libtimer_lspd.so` 一份 payload | 地址和偏移是**逐内核镜像定标**的；即使界面放行，错误内核上运行会把指针写到错误地址，直接触发 panic |
| 内嵌 ksud | `assets/ksud-s25u-kdp` 来自 `ksud-e3q-S9280ZCS6DZF2-kdp`，内嵌 `kernelsu.ko` vermagic 为 `6.1.145-android14-11-3254743-abS9260ZCS6DZF2` | 内核 `same_magic()` 在模块带 `__versions` 时只比较尾部 ` SMP preempt mod_unload modversions aarch64`，因此同 KMI（`android14-6.1`）且符号齐全时可跨机型 late-load；但这**只解决模块 vermagic 兼容，不代表 exploit 偏移通用** |

补充证据：

- `docs/DZK2_CALIBRATION.md`：DZJ3 与 DZK2 同 LTS/同 changelist 但镜像不同，`.text` 新增
  0xBC 字节导致 4 个代码锚点迁移（`0x193464→0x193520`、`0xe509c→0xe5158`、
  `0xac204→0xac27c`、`0xd39cc→0xd3a88`）；说明**即使同一平台相邻构建也必须重新定标**。
- `docs/DZJ3_CALIBRATION.md`：DZJ3 的常量表与偏移记录；S9280/S9210 DZJ3 共用同一份内核镜像。
- S24 系列同时存在 Snapdragon 8 Gen 3（`pineapple`，代号 `e1q/e2q/e3q`）与
  Exynos 2400（`e1s/e2s`）、S24 FE Exynos 2400e（`r12s/essi`）两套/多套硬件平台，
  内核镜像、符号地址和结构布局不通用。
- 同源项目 `NanoTurtle1145/root-my-s24` 的交叉资料（issue/port 记录）也表明：
  6.1.162 的 EZIF/EZJ1/EZJB 与 EZK1 虽构建号相同但镜像不同；DZF2/DZE2 等又是另一批构建；
  不同地区（US/Canada/Korea/Europe/HK/TW）的固件 PDA 与内核串不同，且 `kmalloc_caches`、
  `nfnetlink_log` 等关键位置存在差异。

## 2. 逐型号 / 逐变体支持结论（改动后）

状态定义：

- **已真机验证**：有真机成功记录，保留/启用；
- **已定标，待真机复验**：有该内核镜像的静态定标依据（符号/偏移一致），但当前仓库无该组合的完整真机日志；
- **同平台同构建复用，待真机验证**：SoC 平台与内核构建号一致，无直接 boot.img 比对/真机日志；
- **不支持**：内核镜像/平台不同，需要独立定标并单独发布 payload。

| 机型 / 变体 | 设备代号 | 固件/内核构建 | 结论 | 依据与限制 |
|---|---|---|---|---|
| Galaxy S24 国行 SM-S9210 | `e1q` | `S9210ZCS6DZK2` / `6.1.145-android14-11-3254743` | ✅ 已真机验证（保留原基础版） | 原 README 实测；payload 未改动（`libtimer_std.so` / `libtimer_lspd.so`） |
| Galaxy S24 国行 SM-S9210 | `e1q` | `S9210ZCS6DZJ3` / 同上 | ✅ 已真机验证（新增/恢复） | v3.1-e1q 基线；S9210ZCS6DZJ3 与 S9280ZCS6DZJ3 共用内核镜像，59 个 offsets 一致；使用 `*_dzj3.so` |
| Galaxy S24 Ultra 国行 SM-S9280 | `e3q` | `S9280ZCS6DZJ3` / 同上 | ✅ 已真机验证（新增/恢复） | `docs/DZJ3_CALIBRATION.md` 记录真机 `uid=0`、KernelSU/LSPosed 通过 |
| Galaxy S24 Ultra 国行 SM-S9280 | `e3q` | `S9280ZCS6DZK2` / 同上 | ⚠️ 已定标，待真机复验 | 同源项目 `S9280ZCS6DZK2` 与 S9210 DZK2 的 offsets 一致（仅 7 个未被本 payload 使用的 `.rodata` 符号差 0x3b），本仓库无该组合真机日志 |
| Galaxy S24+ 国行 SM-S9260 | `e2q` | `S9260ZCS6DZK2` / 同上 | ⚠️ 同平台同构建复用，待真机验证 | 骁龙 8 Gen 3 同平台、同内核基线/构建号；无直接 boot.img 比对与真机日志，复用 DZK2 offsets |
| Galaxy S24+ 国行 SM-S9260 | `e2q` | `S9260ZCS6DZJ3` / 同上 | ⚠️ 同平台同构建复用，待真机验证 | 同上，复用 DZJ3 offsets |
| Galaxy S24 国行 SM-S9210 | `e1q` | `S9210ZCU6EZK5` / `6.1.162-android14-11-3610365`（One UI 9 / Android 17） | ✅ 已真机验证 | 从官方 `S9210ZCU6EZK5` boot.img 静态定标（符号/BTF/反汇编核验），使用独立 `libtimer_std_ezk5.so` / `libtimer_lspd_ezk5.so`；CVE-2026-98260 仍未修补；KSU 3.2.5（3.564s）/ 3.3.1（3.607s）/ 3.3.2（3.498s）均首轮成功，无 panic |
| Galaxy S24+ 国行 SM-S9260 | `e2q` | `S9260ZCU6EZK5` / 同上 | ⚠️ 已定标，待真机复验 | 下载官方 S9260 AP 提取 boot.img：kernel 6.1.162-android14-11-3610365-abS9260ZCU6EZK5；与 S9210 全部关键符号地址、BTF 结构布局、do_timer_create/prepare_creds/dup_task_struct 调用点及 `begin_new_exec` 清理顺序一致，仅 7 个未用 .rodata 字符串位移（±0x3b/0x2d/0xe）；复用 `*_ezk5.so` |
| Galaxy S24 Ultra 国行 SM-S9280 | `e3q` | `S9280ZCU6EZK5` / 同上 | ⚠️ 已定标，待真机复验 | 下载官方 S9280 AP 提取 boot.img：kernel 6.1.162-android14-11-3610365-abS9280ZCU6EZK5；与 S9210 全部关键符号地址、BTF 布局、关键调用点一致，仅 4 个未用 .rodata 符号位移（-0x2d/-0x68/-0x3b）；复用 `*_ezk5.so` |
| Galaxy S24 国行 SM-S9210 | `e1q` | `S9210ZCS6EZL2` / `6.1.162-android14-11-3610365`（One UI 9 / Android 17，2026-12 安全更新） | ✅ 已真机验证 | 由手机增量 OTA（EZK5→EZL2）`boot.img.p` 还原内核：Image sha256 `f75264b7…6e505`，构建 Dec 21 2026；CVE-2026-98260 未修复（`begin_new_exec` 调用顺序与 374 条指令语义同 EZK5，关键函数/调用点/BTF/offsets 全部一致），差异仅网络栈 skb/esp；复用 `*_ezk5.so`；真机实测（KSU 3.3.2 KDP、标准模式）3.513s 到 `KSU_LOADED`，`KERNELSU_LIVE`、无 panic、结束码=0，`uid=0 context=u:r:ksu:s0`，日志 `dist/EZL2-root-test-20261228.log` |
| Galaxy S24 Ultra 国行 SM-S9280 | `e3q` | `S9280ZCS6EZL2` / 同上 | ⚠️ 已定标，待真机复验 | 官方 S9280 AP 提取 boot.img：kernel `6.1.162-android14-11-3610365-abS9280ZCS6EZL2`（Image sha256 `473bd684…aa6897`，构建 Dec 21 09:36:28 UTC 2026）；与 S9210 EZL2 关键符号地址、BTF、调用点、`begin_new_exec` 顺序一致，仅 7 个未用 .rodata 字符串位移；复用 `*_ezk5.so` |
| Galaxy S24+ 国行 SM-S9260 | `e2q` | `S9260ZCS6EZL2` / 同上 | ⚠️ 已定标，待真机复验 | 官方 S9260 AP 提取 boot.img：kernel `6.1.162-android14-11-3610365-abS9260ZCS6EZL2`（Image sha256 `d8dc021c…7af75f`，构建 Dec 21 09:33:33 UTC 2026）；与 S9210 EZL2 关键符号地址、BTF、调用点、`begin_new_exec` 顺序一致，仅 7 个未用 .rodata 字符串位移；复用 `*_ezk5.so` |
| Galaxy S24 / S24+ Exynos 版（SM-S921B/N、SM-S926B/N 等） | `e1s` / `e2s` | Exynos 2400 内核 | ❌ 不支持 | 平台、内核镜像、结构/符号布局不同；当前 payload 仅为 pineapple 定标，需独立移植 |
| Galaxy S24 FE（SM-S721*） | `r12s` / `essi` | Exynos 2400e，`6.1.162-android14-11` | ❌ 不支持 | 独立内核镜像（无 `-ab` 后缀），且 BTF/物理基址/符号体系不同；需单独定标 |
| 其他地区/运营商 S24/S24+/Ultra（SM-S921U/U1/W/Q/J/D、SM-S926U/U1/W、SM-S928B/N/Q/U/U1/W/J/D、SC-* 等） | `e1q/e2q/e3q` | 非 `6.1.145-3254743` 的 DZK2/DZJ3：如 `6.1.145-33419968` DZF2/DZE2、`6.1.162-34343818` EZIF/EZJ1/EZJB/EZK1、`6.1.128` CZA1 等 | ❌ 不支持（未定标） | 固件 PDA/内核构建不同；地区/运营商变体存在独立内核镜像和关键偏移差异（如 `kmalloc_caches`、`nfnetlink_log`），不能复用 DZK2/DZJ3 payload；需各自 boot.img 定标 |
| 同构建号重编内核（如 EZK1 与 EZIF 同为 34343818） | `e3q` | 其它 | ❌ 不支持 | `uname -r` 构建号不能唯一标识内核；必须校验完整内核镜像/构建码与定标记录 |

> 说明：表中的“机型代号”用于识别与诊断；真正放行由 `RootTargets.kt` 的
> 设备+型号+`uname -r` 整串+`Build.VERSION.INCREMENTAL` 一致性共同决定。

## 3. 适配实现

### 3.1 统一目标表 `app/src/main/java/com/roottimer/app/RootTargets.kt`

- `TargetProfile`：`id`、`kernelBase`、`buildCode`、`device -> model` 映射、
  每个绑定独立的 `verification`/说明、以及该目标专属的 `stdPayload` / `lspdPayload` 文件；
- `evaluate(...)` 严格匹配：
  1. 设备/型号属于 S24 系列，否则返回“机型不支持”；
  2. `e1s/e2s` 返回 Exynos 不支持原因；`r12s/essi` 返回 S24 FE 不支持原因；
  3. `uname -r` 必须以对应 profile 的内核基线（`6.1.145-android14-11-3254743-ab` 或 `6.1.162-android14-11-3610365-ab`）开头；
  4. 若 `Build.VERSION.INCREMENTAL` 非空，要求 `uname -r == "<base>-ab<incremental>"`，
     且 incremental 前缀与 `Build.MODEL` 对应，防止“系统升级了但内核/载荷不匹配”；
  5. 取固件构建码（末 4 位）查 `PROFILES`（当前 `DZK2` / `DZJ3` / `EZK5` / `EZL2`），否则返回“固件未定标”；
  6. 查 `device -> model` 绑定，缺失则返回“该机型版本未定标”。
- 未验证/复用组合会生成 `warning`，界面日志和 `RootService` 日志都会明确打印
  “待真机验证”，但仍允许按目标表选择对应 payload（便于按验证计划推进）。

### 3.2 App 侧改动

- `MainActivity.kt`：删除 `SUPPORTED_KERNELS` 与旧 `checkKernel`，改用
  `RootTargets.current()`；不支持时（包括 Exynos、FE、未定标构建）保持红字并禁用按钮；
  日志导出文件名/目录按实际目标（`GalaxyS24-DZK2` / `GalaxyS24-DZJ3`），并记录
  `verification` 与 payload 名称。
- `RootService.kt`：删除重复白名单，执行前重新 `RootTargets.current()` 二次校验；
  按 `profile.stdPayload` / `profile.lspdPayload` 选择 native 库，不回退到其他构建载荷。
- `RootScreen.kt` / `strings.xml`：通用化标题、副标题与致谢文案，保留 DZK2 基础版显示。

### 3.3 Native payload 改动

- `native/offsets_dzj3.h`：从 `v3.1-e1q` 恢复的 DZJ3 定标常量（与 `native/offsets.h`
  仅 4 个代码/锚点常量不同，其余 `.data` 符号与结构体偏移一致）。
- `native/timer-dzj3-apk.c`：统一 exploit 源码，支持 `-DROOT_OFFSETS_HEADER=\"offsets_dzj3.h\"`（默认 `offsets.h` / DZK2）与 `-DROOT_LSPOSED`（LSPosed 模块模式）。
- `native/build.sh`：同时构建 DZK2（原文件名不变）、DZJ3（`libtimer_std_dzj3.so` /
  `libtimer_lspd_dzj3.so`）与 EZK5（`native/offsets_ezk5.h`，`libtimer_std_ezk5.so` /
  `libtimer_lspd_ezk5.so`）三套 PIE 可执行 payload（EZL2 复用 EZK5 载荷，不新增 native 库）；`app/src/main/jniLibs/arm64-v8a/`
  与 CI 同步打包 4 个库。
- 未改动 `assets/ksud-s25u-kdp`、`uhexec`、`umh_action.sh`：同一 KMI（`android14-6.1`）
  与相同 vermagic 尾段，DZJ3/DZK2 均沿用；但新增机型仍需按第 4 节核对符号集。

## 4. 仍需验证的风险点

1. **e2q（SM-S9260）DZK2/DZJ3 无真机验证**：当前按“同平台同构建”复用对应 offsets；
   若该机型 boot.img 存在未发现的布局差异，可能在写入阶段失败或 panic。需先抓
   `boot.img → vmlinux` 对比 4 个锚点与 BTF 结构体，再真机跑通。
2. **e3q（SM-S9280）DZK2 无本仓库真机日志**：静态 offsets 与 S9210 DZK2 一致，
   需真机确认 payload 全链路（尤其 `.rodata` 差异是否被 exploit 间接引用）。
3. **DZJ3 payload 为源码重新编译**：已核对 ELF 为 PIE 可执行、与 DZK2 二进制存在预期差异，
   但未在真机执行；需在 S9280/S9210 DZJ3 上按原流程复测。
4. **ksud 符号兼容性**：`ksud-s25u-kdp` 内嵌 ko 仅在 DZK2 上做过 206 个未定义符号全命中
   核对；DZJ3 及 e2q/e3q 变体仍需执行同等的符号/kdp 符号审计，避免 late-load 阶段失败。
5. **未覆盖的 S24 系列固件**：Exynos 版 S24/S24+、S24 FE 以及未定标的各地区/运营商及 6.1.162 系
   固件当前一律硬拦截；若要全量覆盖，需要按“提取 boot.img → vmlinux-to-elf → BTF/符号
   定标 → 编译独立 payload → 注册新 profile”的流程逐个完成，不能直接扩白名单。
6. **同构建号重编风险**：`uname -r` 的构建号可能对应多份不同镜像；当前按完整
   `uname -r`（含 `ab` 后完整固件串）和 `INCREMENTAL` 一致性把关，仍建议对每个新
   固件保留内核 Image 哈希/构建日期记录，避免误放行。
7. **硬件与使用风险不变**：一次性 UAF 链失败可能 panic；同一 boot 只能执行一次；
   成功后不要强杀 App；重启才能清场。

## 5. KernelSU 驱动版本实测（3.3.1 / 3.3.2）

测试环境：SM-S9210（`e1q`）/ `S9210ZCS6DZK2` / 内核 `6.1.145-android14-11-3254743-abS9210ZCS6DZK2` / Android 16。

| 驱动 | 版本信息 | 实测结果 | 备注 |
|---|---|---|---|
| 3.2.5（默认） | `ksud-s25u-kdp`，versionCode 32525，`--ephemeral` | 成功，`uid=0 ... context=u:r:ksu:s0`，约 30 秒 | 原基础版，未改动 payload；配 KernelSU 3.2.5 管理器 |
| 3.3.1 KDP | `ksud-331-kdp`，`ksud 3.3.1 (uapi: 5)` | 成功；`late_rc=0 (stock 3.3.x module-stage)`，模块 Live，`su` uid=0 | 首次运行卡在 marker 校验 `read()` 阻塞；修复后重启清场重试成功（约 25 秒内 Live）。测时管理器为 v3.2.5，v3.3.1 管理器匹配未单独验证 |
| 3.3.2 KDP | `ksud-332-kdp`，`ksud 3.3.2 (uapi: 7)`，versionCode 32767 | 成功；模块 Live，`su` uid=0；官方 KernelSU v3.3.2 管理器显示「工作中 [越狱模式]」`版本 16-7` / `v3.3.2 (32767-7)` | 首次运行 plant 失败（`status=42`）后重试，在 `rb_next()` 触发 Oops/panic 自动重启；重启清场后第二次约 3 秒成功，无 panic，未再重启 |

- 3.3.1 / 3.3.2 的 LKM 均由 DDK 镜像 `ghcr.io/ylarod/ddk-min:android14-6.1-20260313` 编译，目标 vermagic `6.1.145-android14-11-3254743-abS9210ZCS6DZK2`，`__versions` 的 `module_layout` CRC 为 `0xea759d7f`。
- 3.3.2 LKM SHA-256：`37ace53d0be6f0eb40f1bc7fbd2ce7bd57c6f787a43f50e7f400bd4ad0d30b41`；`ksud-332-kdp` SHA-256：`c1130f428e91897210846981621310a3934f95996c981d82db62141a48cac01f`。
- 3.3.2 与 3.3.1 的 `late-load` CLI 参数一致，但 UAPI 从 5 变为 7，且 `late_load.rs` 新增 `switch_mnt_ns(1)` 与 `hot_install::clean_trash()`；KDP 补丁已 rebase。
