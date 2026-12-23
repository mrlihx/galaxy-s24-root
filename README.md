# 三星 Galaxy S24 系列临时 Root

[![Build](https://github.com/mrlihx/galaxy-s24-root/actions/workflows/build.yml/badge.svg?branch=main)](https://github.com/mrlihx/galaxy-s24-root/actions/workflows/build.yml)
[![Version](https://img.shields.io/badge/version-3.3.0-2f81f7)](https://github.com/mrlihx/galaxy-s24-root/releases)

> 用 CVE-2026-98260（`posix-cpu-timers` 的 UAF）拿到一次性的 uid 0，
> 再借这个身份把 KernelSU 的 LKM 挂进内核。重启即失效，不留任何持久化。

*A one-shot, non-persistent root for Galaxy S24 series Snapdragon (pineapple)
builds DZK2 / DZJ3, built on CVE-2026-98260 — a use-after-free in the POSIX CPU
timer teardown path of `execve`. Verified on SM-S9210 / SM-S9280; reboot restores
the device.*

---

## 这是什么

三星国行 S24 系列（骁龙 8 Gen 3 / `pineapple`，设备代号 `e1q` / `e2q` / `e3q`）在 Android 16 / One UI 8.5 上没有任何公开的 bootloader 解锁途径，
所以拿不到 Magisk 那种刷 boot 分区的 root。这个仓库走的是另一条路：先用一个内核漏洞
把当前进程提成 uid 0，再用这个身份调用 `ksud late-load`，把 KernelSU 以可加载模块的
形式塞进运行中的内核。

结果是一个**活的 KernelSU**（`u:r:ksu:s0`、模块可加载、LSPosed 可用），
代价是它只活到下一次重启——所有状态都在内存里，`/data` 上不落任何东西。

它不是 Magisk 的替代品，也不解决 bootloader 锁。它只是让"我今天想装个 LSPosed 模块"
这种需求不必等官方解锁。

---

## 支持范围

**S24 系列固件并非通用同一份内核镜像，不能只按机型白名单放行。** 当前版本用
`RootTargets.kt` 维护「设备 + 型号 + 内核构建」目标表，每个目标绑定独立编译的
payload（锚点/结构偏移按该内核镜像定标）：

| 目标 profile | 覆盖机型（设备代号） | 内核 / 构建 | 状态 | payload |
|---|---|---|---|---|
| `DZK2` | SM-S9210 S24（`e1q`） | `6.1.145-android14-11-3254743` / `DZK2` | 已真机验证（保留原基础版） | `libtimer_std.so` / `libtimer_lspd.so` |
| `DZK2` | SM-S9280 S24 Ultra（`e3q`） | 同上 / `DZK2` | 静态定标一致，待真机复验 | 同上 |
| `DZK2` | SM-S9260 S24+（`e2q`） | 同上 / `DZK2` | 同平台同构建复用，待真机验证 | 同上 |
| `DZJ3` | SM-S9280 S24 Ultra（`e3q`） | `6.1.145-android14-11-3254743` / `DZJ3` | 已真机验证 | `libtimer_std_dzj3.so` / `libtimer_lspd_dzj3.so` |
| `DZJ3` | SM-S9210 S24（`e1q`） | 同上 / `DZJ3` | 已真机验证（与 S9280 共用内核镜像） | 同上 |
| `DZJ3` | SM-S9260 S24+（`e2q`） | 同上 / `DZJ3` | 同平台同构建复用，待真机验证 | 同上 |

明确**不支持**的同系列版本（会给出具体原因并阻止执行，需各自独立定标）：

- Exynos 2400 版 S24 / S24+（如 SM-S921B / SM-S921N / SM-S926B / SM-S926N，`e1s` / `e2s`）：平台与内核镜像不同；
- S24 FE（SM-S721*，`r12s` / `essi`，Exynos 2400e，内核 `6.1.162-android14-11`）：独立内核镜像；
- 其它地区/运营商/内核构建（如 Samsung 的 `6.1.162-34343818` EZIF/EZJ1/EZJB/EZK1、`6.1.145-33419968` DZF2/DZE2、`6.1.128` CZA1 等）：构建号/镜像不同，必须按各自 boot.img 重新定标并单独发布 payload；
- 同一构建号被重编的内核（例如 EZK1 与 EZIF 同构建号但镜像不同）：不能复用旧载荷。

完整的逐型号判断依据、限制和验证风险见 [docs/SERIES_SUPPORT.md](docs/SERIES_SUPPORT.md)。

## 验证环境

| 项 | 值 |
|---|---|
| 机型 | Samsung Galaxy S24（SM-S9210，`device=e1q`，`product=e1qzcx`） |
| 系统 | Android 16 / One UI 8.5，编译编号 `BP4A.251205.006.S9210ZCS6DZK2` |
| 内核 | `6.1.145-android14-11-3254743-abS9210ZCS6DZK2` |
| 基带（CP） | `S9210ZCS6DZK1` |
| 安全补丁 | 2026-10-05 |
| 平台 | `pineapple`（sm8650） |

## 实测结果

基础验证（3.2.5）：

```
uid=0(root) gid=0(root) groups=0(root) context=u:r:ksu:s0
kernelsu 212992 0 - Live 0x0000000000000000 (O)
```

### KernelSU 驱动版本实测

| 驱动选项 | 资产 / 版本 | 机型 / 固件 | 结果与备注 |
|---|---|---|---|
| **3.2.5**（默认） | `ksud-s25u-kdp`，versionCode `32525`，KMI `android14-6.1` | SM-S9210 / `S9210ZCS6DZK2` | 早期基础版实测；点「立即 Root」到模块 Live 约 8 秒，首次成功，无 panic；配套 KernelSU 3.2.5 管理器 |
| **3.3.1 KDP** | `ksud-331-kdp`，`ksud 3.3.1 (uapi: 5)`，KMI `android14-6.1` | SM-S9210 / `S9210ZCS6DZK2` | `stock late-load` 返回 `late_rc=0 (stock 3.3.x module-stage)`；模块 `kernelsu ... Live`，`su` 返回 `uid=0 ... context=u:r:ksu:s0`，`/data/adb/ksud` 为 3.3.1 资产。首次运行曾卡在 marker 校验阻塞（已修为非阻塞读取 + 3.3.x stock 脚本 + 启动前清理旧标记），重启清场后第二次成功（约 25 秒内模块 Live）。 |
| **3.3.2 KDP**（实验） | `ksud-332-kdp`，`ksud 3.3.2 (uapi: 7)`，versionCode `32767`，KMI `android14-6.1` | SM-S9210 / `S9210ZCS6DZK2` | `late_rc=0 (stock 3.3.x module-stage)`；模块 `kernelsu 262144 ... Live`；`su` 返回 `uid=0 ... context=u:r:ksu:s0`；官方 **KernelSU v3.3.2 管理器**显示 `工作中 [越狱模式]`、`版本 16-7`、`管理器 v3.3.2 (32767-7)`。首次运行因 exploit plant 失败（`status=42`）后自动重试，在 `rb_next()` 触发内核 Oops/panic 并自动重启；重启清场后第二次约 3 秒成功，无 panic，成功未重启 |

- KernelSU 用户态 `ksud`：3.2.5 / 3.3.1 KDP / 3.3.2 KDP 可选，均为 LKM 经 `ksud late-load` 挂载。
- 实测固件 `S9210ZCS6DZK2`：模块 Live 后重启即失效（临时 root），需重新执行。
- 已知降级：RKP 拦下 `sys_call_table[42]` 直写后走 kprobe fallback，`syscall event hooks` 不可用。
- 3.3.x late-load 失败可能触发内核 panic 并重启（曾观察到 `libtimer_std.so` 上下文 `Oops PC=rb_next+0x24/0x54`）；重启后再试即可。

## 构建

```bash
export JAVA_HOME=/path/to/jdk-21
export ANDROID_HOME=$HOME/Library/Android/sdk
export ANDROID_NDK_HOME=$HOME/Library/Android/sdk/ndk/28.2.13676358
(cd native && ./build.sh)                 # 生成两套 PIE 可执行 payload
cp native/libtimer_std.so native/libtimer_lspd.so \
   native/libtimer_std_dzj3.so native/libtimer_lspd_dzj3.so \
   app/src/main/jniLibs/arm64-v8a/
./gradlew :app:assembleRelease
```

App 内「运行设置 → KSU 内核驱动」可切换 3.2.5（默认，`ksud-s25u-kdp`）、3.3.1 KDP（`ksud-331-kdp`）与 3.3.2 KDP（`ksud-332-kdp`，均走 module stage）；3.3.1 / 3.3.2 分别需配官方 v3.3.1 / v3.3.2 管理器。

提醒：Gradle 8.13 不认 JDK 25（Android Studio 自带的 JBR），需要 JDK 17/21。

产物：`app/build/outputs/apk/release/app-release.apk`（R8 压缩/资源裁剪、仅 `arm64-v8a`、
字体仅 `zh/ko`）。调试可用 `./gradlew :app:assembleDebug` 生成 `app/build/outputs/apk/debug/app-debug.apk`。

Release 签名固定：本地读取项目根目录的 `keystore.properties`（已 gitignore，字段
`storeFile` / `storePassword` / `keyAlias` / `keyPassword`），CI 从仓库 Secrets
`RELEASE_KEYSTORE_BASE64`、`RELEASE_KEYSTORE_PASSWORD`、
`RELEASE_KEY_ALIAS`、`RELEASE_KEY_PASSWORD` 解码临时 keystore。本机与 GitHub Actions
使用同一把私有 release 密钥签名，后续版本可直接覆盖安装；更换密钥或从旧 debug 签名切换时
需卸载重装一次。

## 使用

1. `adb install -r app-debug.apk`
2. 打开 App，确认已连上 Shizuku（shell uid 2000）
3. 点「立即 Root」，等内核模块出现（通常 10–60 秒）
4. 若要 LSPosed，点「手动软重启」
5. App 启动后会在「关于」页顶部自动检查 GitHub Releases 更新，展示更新说明；
   发现新版本时可跳转浏览器打开发布页面下载 APK

## 代价与边界

这个方案的设计里，"稳"和"能用"是冲突的，理解下面几条再决定要不要跑：

- **触发后无法回收**。那个 stale timerqueue 节点一直在，任何一次正常 reap 都会让
  `timerqueue_del` 作用到已被复用的内存上，直接 panic。所以代码在成功之后主动 park，
  失败也不回收。**唯一清场手段是重启。**
- **一次成功就够，不要连续重试**。失败后接着重试会叠加未知状态的节点。
- **不要强杀 App 进程**。源码有意驻留以保住 zombie 链和 socket buffer，杀了等于放弃
  现场，且可能留下脏页面。
- **失败可能 panic**，重启即可恢复，但请自行承担。
- 这是**临时 root**：重启失效、无持久化、不能卸载模块。

## 上游与致谢

- 原仓库：[Reallyliked21/galaxy-s24u-dzj3-temp-root](https://github.com/Reallyliked21/galaxy-s24u-dzj3-temp-root)
- 同源参考：[NanoTurtle1145/root-my-s24](https://github.com/NanoTurtle1145/root-my-s24)
- 漏洞研究：Hyunwoo Kim (@v4bel) / V4bel/InfinityCore — CVE-2026-98260 `posix-cpu-timers` UAF
- 利用引擎：yoro1836/SamTimer — `timer.c` / `offsets.h`（MIT）
- UMH 流程 / Shizuku UserService：RiosWesley/SamTimer（MIT）
- KernelSU：KernelSU / JamXisu fork
- LSPosed：LSPosed 团队

原始许可证见 `LICENSE`、`LICENSES/`、`NOTICE`、`THIRD_PARTY_NOTICES.md`，本分支沿用上游授权。
