# ksu-kdp：KernelSU 3.3.2 + Samsung KDP 补丁

用于生成 App 内置的 `assets/ksud-332-kdp`。

- 补丁：`patches/ksu-3.3.2-kdp.patch`，基线 `tiann/KernelSU v3.3.2`。
  - Samsung KDP/RKP/DEFEX 兼容层（源自 Reallyliked21/dzj3-ksu-331-kdp 的 0001 补丁，已 rebase 到 3.3.2）。
  - `soft_reboot()` 改为 module-effective 路径（重跑 post-fs-data/service + 重启 zygote）。
- LKM：DDK 镜像 `ghcr.io/ylarod/ddk-min:android14-6.1-20260313`，
  `6.1.145-android14-11-3254743-abS9210ZCS6DZK2`，`__versions` 补 `module_layout` CRC `0xea759d7f`。
- 产物 SHA-256：
  - `kernelsu.ko`（490K）：`37ace53d0be6f0eb40f1bc7fbd2ce7bd57c6f787a43f50e7f400bd4ad0d30b41`
  - `ksud-332-kdp`：`c1130f428e91897210846981621310a3934f95996c981d82db62141a48cac01f`
- 配套管理器：官方 KernelSU v3.3.2（32767，uapi 7）。
- 真机验证（SM-S9210 / DZK2）：late-load 成功，`ksud 3.3.2 (uapi: 7)`，`su` uid=0，管理器显示「工作中 [越狱模式]」。
