# calibration tools

- `dzj3_profile_probe.py`：从 `vmlinux.elf` + 内核 Image 读取关键符号和
  `do_timer_create` / `prepare_creds` / `dup_task_struct` 的分配返回点；
- `diff_kernels.py`：比较两个内核 Image 的差异（用于确认不同 build 是否同布局）。

通过环境变量 `VMLINUX` / `KERNEL` 指定路径（默认 `vmlinux.elf` / `kernel`）。
依赖：`pyelftools`、`capstone`。

这些脚本只做静态分析，不接触设备。
