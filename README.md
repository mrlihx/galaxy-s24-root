# 三星 Galaxy S24 系列临时 Root

[![Build](https://github.com/mrlihx/galaxy-s24-root/actions/workflows/build.yml/badge.svg?branch=main)](https://github.com/mrlihx/galaxy-s24-root/actions/workflows/build.yml)
[![Version](https://img.shields.io/badge/version-3.3.2-2f81f7)](https://github.com/mrlihx/galaxy-s24-root/releases)

> 用 CVE-2026-98260（`posix-cpu-timers` 的 UAF）拿到一次性的 uid 0，
> 再借这个身份把 KernelSU 的 LKM 挂进内核。重启即失效，不留任何持久化。

*A one-shot, non-persistent root for Galaxy S24 series Snapdragon (pineapple)
builds DZK2 / DZJ3 / EZK5 / EZL2, built on CVE-2026-98260 — a use-after-free in the POSIX CPU
timer teardown path of `execve`. Verified on SM-S9210 / SM-S9280; reboot restores
the device.*

---

## 这是什么

> **不刷机、不持久化**：用一次内核漏洞拿到 uid 0，把 KernelSU 以 LKM 形式挂进运行中的内核。

- **背景**：三星国行 S24 系列（骁龙 8 Gen 3 / `pineapple`，`e1q` / `e2q` / `e3q`）在 Android 16 / One UI 8.5 与 Android 17 / One UI 9 上都没有公开的 bootloader 解锁途径，无法使用 Magisk 刷入 boot 分区。
- **做法**：利用 CVE-2026-98260（`posix-cpu-timers` 的 UAF）将当前进程提权为 uid 0，再执行 `ksud late-load`，把 KernelSU 作为可加载内核模块注入当前内核。
- **结果**：得到一个**活的 KernelSU**（`u:r:ksu:s0`、模块可加载、LSPosed 可用）；所有状态只驻留在内存中，重启即恢复原状，`/data` 不留任何持久化内容。
- **边界**：它不是 Magisk 的替代品，也不解除 bootloader 锁；只适合“今天想临时装个 LSPosed 模块”这类需求。

---

## 支持范围

**S24 系列固件并非通用同一份内核镜像，不能只按机型白名单放行。** 当前版本用
`RootTargets.kt` 维护「设备 + 型号 + 内核构建」目标表，每个目标绑定独立编译的
payload（锚点/结构偏移按该内核镜像定标）：

| 目标 | 内核基线 / 构建 | payload | 覆盖机型与验证状态 |
|---|---|---|---|
| `DZK2` | `6.1.145-android14-11-3254743` / `DZK2` | `libtimer_std.so` / `libtimer_lspd.so` | SM-S9210 S24（`e1q`）✅ 已真机验证（原基础版）<br>SM-S9280 S24 Ultra（`e3q`）⚠️ 静态定标一致，待真机复验<br>SM-S9260 S24+（`e2q`）⚠️ 同平台同构建复用，待真机验证 |
| `DZJ3` | `6.1.145-android14-11-3254743` / `DZJ3` | `libtimer_std_dzj3.so` / `libtimer_lspd_dzj3.so` | SM-S9210 S24（`e1q`）✅ 已真机验证<br>SM-S9280 S24 Ultra（`e3q`）✅ 已真机验证<br>SM-S9260 S24+（`e2q`）⚠️ 同平台同构建复用，待真机验证 |
| `EZK5` | `6.1.162-android14-11-3610365` / `EZK5`（One UI 9 / Android 17） | `libtimer_std_ezk5.so` / `libtimer_lspd_ezk5.so` | SM-S9210 S24（`e1q`）✅ 已真机验证（KSU 3.2.5 / 3.3.1 / 3.3.2）<br>SM-S9260 S24+（`e2q`）⚠️ 静态定标一致，待真机复验<br>SM-S9280 S24 Ultra（`e3q`）⚠️ 静态定标一致，待真机复验 |
| `EZL2` | `6.1.162-android14-11-3610365` / `EZL2`（One UI 9 / Android 17，2026-12 安全更新） | `libtimer_std_ezk5.so` / `libtimer_lspd_ezk5.so`（复用） | SM-S9210 S24（`e1q`）✅ 已真机验证（KSU 3.3.2 KDP，3.513s，无 panic）<br>SM-S9260 S24+（`e2q`）⚠️ 静态定标一致（仅 7 个未用 .rodata 符号位移），待真机复验<br>SM-S9280 S24 Ultra（`e3q`）⚠️ 同上，待真机复验 |

> ✅ 已真机验证 · ⚠️ 已定标/同平台复用，待真机复验

明确**不支持**的同系列版本（会给出具体原因并阻止执行，需各自独立定标）：

- Exynos 2400 版 S24 / S24+（如 SM-S921B / SM-S921N / SM-S926B / SM-S926N，`e1s` / `e2s`）：平台与内核镜像不同；
- S24 FE（SM-S721*，`r12s` / `essi`，Exynos 2400e，内核 `6.1.162-android14-11`）：独立内核镜像；
- 其它地区/运营商/内核构建（如 Samsung 的 `6.1.162-34343818` EZIF/EZJ1/EZJB/EZK1、`6.1.145-33419968` DZF2/DZE2、`6.1.128` CZA1 等）：构建号/镜像不同，必须按各自 boot.img 重新定标并单独发布 payload；
- 同一构建号被重编的内核（例如 EZK1 与 EZIF 同构建号但镜像不同）：不能复用旧载荷。

完整的逐型号判断依据、限制和验证风险见 [docs/SERIES_SUPPORT.md](docs/SERIES_SUPPORT.md)。

## 验证环境

| 项目 | 内容 |
|---|---|
| 验证机型 | Samsung Galaxy S24（SM-S9210 · `e1q` · `e1qzcx`） |
| SoC 平台 | Snapdragon 8 Gen 3（`pineapple` / `sm8650`） |
| 已验证系统 | **Android 16 / One UI 8.5** · `S9210ZCS6DZK2`（安全补丁 `2026-10-05`，CP `S9210ZCS6DZK1`）<br>**Android 17 / One UI 9** · `S9210ZCU6EZK5`<br>**Android 17 / One UI 9** · `S9210ZCS6EZL2`（2026-12 安全更新） |
| 已验证内核 | `6.1.145-android14-11-3254743-abS9210ZCS6DZK2`<br>`6.1.162-android14-11-3610365-abS9210ZCU6EZK5`<br>`6.1.162-android14-11-3610365-abS9210ZCS6EZL2` |
| 静态核验（待真机） | **Android 17 / One UI 9** · `S9260ZCS6EZL2` / `S9280ZCS6EZL2`（`6.1.162-android14-11-3610365`，复用 EZK5 载荷） |

## 实测结果

```text
uid=0(root) gid=0(root) groups=0(root) context=u:r:ksu:s0
kernelsu 212992 0 - Live 0x0000000000000000 (O)
```

### KernelSU 驱动版本实测

| 驱动 | 资产 / 版本 | 管理器 | SM-S9210 实测记录 |
|---|---|---|---|
| **3.2.5**（默认） | `ksud-s25u-kdp` · `32525` · KMI `android14-6.1` | v3.2.5 | `DZK2`：约 8 秒首轮成功，无 panic<br>`EZK5`：**3.564 s** 到 `KSU_LOADED`（`KERNELSU_LIVE` 3.565 s） |
| **3.3.1 KDP** | `ksud-331-kdp` · `3.3.1 (uapi 5)` · KMI `android14-6.1` | v3.3.1 | `DZK2`：修复 marker 阻塞后第二次成功（约 25 秒）<br>`EZK5`：**3.607 s**（`KERNELSU_LIVE` 3.608 s） |
| **3.3.2 KDP**（实验） | `ksud-332-kdp` · `3.3.2 (uapi 7)` · `32767` · KMI `android14-6.1` | v3.3.2 | `DZK2`：首次 plant 失败，重试触发 panic 重启；清场后第二次约 3 秒成功<br>`EZK5`：**3.498 s**（`KERNELSU_LIVE` 3.498 s）<br>`EZL2`：**3.513 s** 到 `KSU_LOADED`，无 panic，`结束码=0` |

> EZK5 测试条件：标准模式、关闭自动软重启；三版驱动均首轮成功、无 panic，`结束码=0`。3.3.1 / 3.3.2 手动软重启后模块仍为 `Live`。
>
> EZL2 复用 EZK5 载荷：S9210ZCS6EZL2 已真机实测通过（标准模式、KSU 3.3.2 KDP、3.513s 到 `KSU_LOADED`、无 panic、`结束码=0`，`uid=0 context=u:r:ksu:s0`、`/proc/modules` 可见 `kernelsu` Live；日志见 `dist/EZL2-root-test-20261228.log`）。S9260 / S9280 EZL2 为静态核验（全部偏移/BTF/调用点一致，仅 7 个未用 .rodata 字符串位移），待真机复验。

- KernelSU 用户态 `ksud`：3.2.5 / 3.3.1 KDP / 3.3.2 KDP 可选，均通过 `ksud late-load` 加载 LKM；3.3.1 / 3.3.2 需配合对应版本管理器。
- 手动软重启不再只依赖 Shizuku：Shizuku UserService 可用时优先走它；未连接 Shizuku 但已 Root 时，App 直接通过 `su`（KernelSU 可能弹窗授权）执行同一套软重启流程。成功后通过 zygote PID 变化、boot_id 不变、KernelSU 仍为 `Live` 三项确认，不再只看 `setprop` 返回码。
- 3.3.1 / 3.3.2 使用内嵌 KDP `ksud` 已适配的 module-effective `ksud soft-reboot`（失败或 zygote 未变化时回退到分步流程）；3.2.5 保留 `post-fs-data → services → setprop ctl.restart zygote`，不会执行 init stop/start。自动软重启只在模块模式生效。
- 实测固件 `S9210ZCS6DZK2` / `S9210ZCU6EZK5` / `S9210ZCS6EZL2`：模块 Live 后重启即失效（临时 root），需重新执行。
- 已知降级：RKP 拦下 `sys_call_table[42]` 直写后走 kprobe fallback，`syscall event hooks` 不可用。
- 3.3.x late-load 失败可能触发内核 panic 并重启（曾观察到 `libtimer_std.so` 上下文 `Oops PC=rb_next+0x24/0x54`）；重启后再试即可。

## 构建

```bash
export JAVA_HOME=/path/to/jdk-21
export ANDROID_HOME=$HOME/Library/Android/sdk
export ANDROID_NDK_HOME=$HOME/Library/Android/sdk/ndk/28.2.13676358
(cd native && ./build.sh)                 # 生成三套 PIE 可执行 payload（DZK2 / DZJ3 / EZK5；EZL2 复用 EZK5）
cp native/libtimer_*.so app/src/main/jniLibs/arm64-v8a/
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
  现场，且可能留下脏页面。UserService 现在以 Shizuku daemon 模式绑定，退出界面、旋转屏幕或切换主题不会移除它；软重启期间 App 被 zygote 重启带走时，UserService 仍继续完成重启并校验结果。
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
