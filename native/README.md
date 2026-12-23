# native payloads

- `timer-dzj3-apk.c`：统一 exploit 源码；默认编译标准模式（`--ephemeral --allow-shell`），
  加 `-DROOT_LSPOSED` 编译 LSPosed/模块模式（跑 module stage，不 ephemeral）
- `offsets.h`：DZK2 定标常量（默认 profile，兼容原有基础版 SM-S9210 / e1q）
- `offsets_dzj3.h`：DZJ3 定标常量（`-DROOT_OFFSETS_HEADER=\"offsets_dzj3.h\"` 构建）

编译：

```bash
export ANDROID_NDK_HOME=/path/to/android-ndk-r29
./build.sh
```

把生成的 `libtimer_std.so` / `libtimer_lspd.so`（DZK2）与
`libtimer_std_dzj3.so` / `libtimer_lspd_dzj3.so`（DZJ3）放入
`app/src/main/jniLibs/arm64-v8a/`。

源码基于 SamTimer（MIT）；见仓库根目录 `THIRD_PARTY_NOTICES.md`。
