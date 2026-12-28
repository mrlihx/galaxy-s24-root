# EZL2 定标记录

目标设备：SM-S9210 国行（`e1q`）
固件：`S9210ZCS6EZL2`（One UI 9 / Android 17，2026-12 安全更新）
内核：`6.1.162-android14-11-3610365-abS9210ZCS6EZL2`
内核 Image SHA-256：`f75264b7591c2003f83bac61e22217f70d04d4e983a42120dfa872f6d060e505`
内核构建：`#1 SMP PREEMPT Mon Dec 21 09:32:46 UTC 2026`
CVE：CVE-2026-98260 **仍未修复**

## 来源与方法

1. 取自手机内已下载的官方增量 OTA `/data/fota/update.zip`
   （sha256 `cf2da2d971979d2e46d8d9ccebfcdc44011309b1ade382281cfbe355c34a1319`，
   `S9210ZCU6EZK5 → S9210ZCS6EZL2`，post-sdk 37，post-security-patch-level `2026-10-05`）。
2. 提取 `boot.img.p`（BSDIFF40，311,233 B），以 EZK5 官方 `boot.img` 为旧镜像执行 bsdiff，
   得到 `boot_ezl2.img`（sha256 `40adf62fe94df36fdad739caff449680494c15462b59e85757ad6ce878e247ee`）。
3. 按 boot header（kernel_size `0x0245FA00` = 38,140,416 B）在偏移 `0x1000` 取出 kernel Image。
4. `vmlinux-to-elf` 恢复符号（~10.7 万符号），与 EZK5 对比。

## 漏洞判定（未修复）

- `begin_new_exec` 调用顺序不变：
  `exec_mmap (0x3aeb78) → posix_cpu_timers_exit (0x3aebb8) → exit_itimers (0x3aebc8) → flush_itimer_signals (0x3aebcc)`。
- `begin_new_exec` 374 条指令与 EZK5 逐条语义相同（仅 BL 目标因网络栈位移而地址不同，符号名一致）。
- 关键函数全部语义一致：
  `exit_itimers`、`posix_cpu_timers_exit(_group)`、`flush_itimer_signals`、`do_timer_create`、
  `prepare_creds`、`dup_task_struct`、`get_task_creds`、`posix_cpu_timer_set/del/get/rearm`、
  `run_posix_cpu_timers`、`thread_group_cputime_adjusted`。
- `exit_itimers` / `posix_cpu_timers_exit(_group)` / `flush_itimer_signals` 的调用点与 EZK5 完全相同
  （`0x80b34bc`、`0x80b34c8`、`0x80b3fd8`、`0x3aebb8`、`0x3aebc8`、`0x3aebcc`），无新增提前清理路径。
- 上游修复 acb03d3 未回灌。

## 与 EZK5 的差异（仅网络栈）

| 符号 | EZK5 span | EZL2 span | 变化 |
|---|---|---|---|
| `skb_gro_receive` | 824 | 880 | +56 |
| `skb_segment` | 3236 | 3280 | +44 |
| `skb_shift` | 1072 | 1108 | +36 |
| `skb_gro_receive_list` | 204 | 240 | +36 |
| `__pskb_copy_fclone` | 808 | 844 | +36 |
| `skb_try_coalesce` | 844 | 872 | +28 |
| `ip_append_page` | 1108 | 1128 | +20 |
| `esp_input` | 868 | 876 | +8 |
| `esp6_input` | 864 | 872 | +8 |

导致 `0x8e3b…–0x9116…` 区间符号整体后移 +0x24…+0x110 后被补偿；
exploit 路径符号地址全部未变。

## 关键常量（与 offsets_ezk5.h 完全一致）

| 常量 | 值 |
|---|---|
| STATIC_TIMER_SITE | `0xffffffc00819395c` |
| CRED_SITE_STATIC | `0xffffffc0080e5324` |
| TASK_SITE_STATIC | `0xffffffc0080ac27c` |
| SELINUX_STATE_STATIC | `0xffffffc00a542618` |
| PANIC_ON_WARN_STATIC | `0xffffffc00a25ac08` |
| SYSTEM_UNBOUND_WQ_STATIC | `0xffffffc00a25ac60` |
| UMH_EXEC_WORK_STATIC | `0xffffffc0080d3bfc` |
| CREDS_FAST_HASH_STATIC | `0xffffffc00a5c6d08` |
| ROOT_USER / INIT_USER_NS / INIT_UCOUNTS / INIT_GROUPS | `0xa280ac0` / `0xa280830` / `0xa282298` / `0xa281de0` |
| ANON_PIPE_BUF_OPS_STATIC | `0xffffffc00922ad50` |

- 分配返回点：`do_timer_create` `0x19395c`、`prepare_creds` `0xe5324`、`dup_task_struct` `0xac27c`，均不变。
- BTF 关键结构逐字段一致：`k_itimer` 264、`cred` 176、`task_struct` 4800、`posix_cputimers` 80、
  `pipe_inode_info` 184、`pipe_buffer` 40、`workqueue_struct` 320、`pool_workqueue` 256、
  `worker_pool` 800、`subprocess_info` 112、`selinux_state` 136。
- 所有常量周围数据字节（含 `selinux_state-8`）与 EZK5 一致。
- `module_layout` 地址与首 16 字节相同（`0xffffffc00817e584`）。

## S9260 / S9280 EZL2 交叉核验

从三星 FUS 下载官方 AP（`S9260ZCS6EZL2` / `S9280ZCS6EZL2`，CHC），取 AP tar 首个条目
`boot.img.lz4` 解压出 `boot.img` 后提取 kernel（偏移 `0x1000`，38,140,416 B）：

| 机型 | kernel | Image sha256 | 构建时间 |
|---|---|---|---|
| SM-S9260 (`e2q`) | `6.1.162-android14-11-3610365-abS9260ZCS6EZL2` | `d8dc021cd61a0c45d932d6f8521c030eaf4d67f7186b90f9682fbbf7cc7af75f` | Mon Dec 21 09:33:33 UTC 2026 |
| SM-S9280 (`e3q`) | `6.1.162-android14-11-3610365-abS9280ZCS6EZL2` | `473bd68482bdb8ff1b64de2125e3596628732e7b28146951693ae94614aa6897` | Mon Dec 21 09:36:28 UTC 2026 |

与 S9210 EZL2 对比（`vmlinux-to-elf` 恢复符号，103,819 个共同符号）：

- 仅 7 个未使用 `.rodata` 字符串地址不同（`f_midi_shortname`、`pty_line_name.ptychar`、
  `f_midi_longname`、`task_index_to_char.state_char`、`trunc_msg`、`zero_mask`、`max_tt_usecs`）；
- `begin_new_exec`（374 条）、`exit_itimers`、`posix_cpu_timers_exit(_group)`、
  `flush_itimer_signals`、`do_timer_create`、`prepare_creds`、`dup_task_struct`、
  `get_task_creds`、`posix_cpu_timer_*` 等关键函数语义 0 差异；
- BTF 关键结构布局逐字段一致，常量区数据字节 0 差异；
- `begin_new_exec` 调用顺序同 S9210 EZL2（CVE-2026-98260 未修复）。

## 真机实测（S9210）

- 时间：2026-12-28 23:11:09；设备 SM-S9210 / `S9210ZCS6EZL2` / 内核 `6.1.162-android14-11-3610365-abS9210ZCS6EZL2`。
- 模式：标准模式；KSU 驱动 **3.3.2 KDP**（`ksud-332-kdp`）；payload `libtimer_std_ezk5.so`（`bin=libtimer_std_ezk5.so`）。
- 结果：`2.997s UMHPIPE_STARTED` → **`3.513s KSU_LOADED`** → `KERNELSU_LIVE`，`结束码=0`，无 panic/未重启；
  `marker pfn verified=0xace0df`，`slide=0x1b0000`，`kimage_phys=0xa81b0000`。
- 验证：`su -c id` → `uid=0(root) gid=0(root) context=u:r:ksu:s0`；`/proc/modules`：`kernelsu 262144 0 - Live`。
- 日志：`dist/EZL2-root-test-20261228.log`（手机副本 `/sdcard/Download/GalaxyS24-EZL2/GalaxyS24-EZL2-log-20261228_231109.txt`）。

## 适配结论

- `RootTargets.EZL2`：`kernelBase = 6.1.162-android14-11-3610365`，`buildCode = EZL2`，
  统一复用 `libtimer_std_ezk5.so` / `libtimer_lspd_ezk5.so`（不新增 native 库）。
- `e1q / SM-S9210`：**已真机验证**（2026-12-28，KSU 3.3.2 KDP，3.513s，无 panic）。
- `e2q / SM-S9260`、`e3q / SM-S9280`：已静态定标，待真机复验。
