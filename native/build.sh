#!/usr/bin/env bash
# Build the exploit payloads (DZK2 default + DZJ3 + EZK5) for the Galaxy S24 series app.
# Requires: Android NDK r26+ (CI uses r28.2), aarch64-linux-android34-clang.
#
#   export ANDROID_NDK_HOME=/path/to/android-ndk
#   ./build.sh
#
# Outputs: libtimer_std.so, libtimer_lspd.so,
#          libtimer_std_dzj3.so, libtimer_lspd_dzj3.so,
#          libtimer_std_ezk5.so, libtimer_lspd_ezk5.so
# Copy all outputs into app/src/main/jniLibs/arm64-v8a/.
set -euo pipefail
cd "$(dirname "$0")"

if [ -z "${ANDROID_NDK_HOME:-}" ]; then
  echo "ANDROID_NDK_HOME is required" >&2
  exit 1
fi

HOST_TAG="linux-x86_64"
case "$(uname -s)" in
  Darwin) HOST_TAG="darwin-x86_64" ;;
  MINGW*|MSYS*|CYGWIN*) HOST_TAG="windows-x86_64" ;;
esac

CC="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/$HOST_TAG/bin/aarch64-linux-android34-clang"
if [ ! -x "$CC" ]; then
  echo "compiler not found: $CC" >&2
  exit 1
fi

# NOTE: these payloads are exec'd directly by the app (ProcessBuilder on the
# file in nativeLibraryDir), so they must be built as PIE *executables*.
# Linking with -shared yields a DSO with e_entry=0 and no PT_INTERP: exec'ing
# it jumps to address 0 and dies with SIGSEGV before main() runs.
CFLAGS=(-O2 -fPIE -fno-stack-protector -Wno-unused-result -Wno-incompatible-pointer-types)
LDFLAGS=(-pie -s -Wl,--build-id=none)

# Default profile: DZK2 offsets (native/offsets.h) — original Galaxy S24
# (SM-S9210 / e1q) target, reused by the S24 series DZK2 bindings.
"$CC" "${CFLAGS[@]}" "${LDFLAGS[@]}" -o libtimer_std.so timer-dzj3-apk.c
"$CC" "${CFLAGS[@]}" "${LDFLAGS[@]}" -DROOT_LSPOSED -o libtimer_lspd.so timer-dzj3-apk.c

# DZJ3 profile: DZJ3 offsets (native/offsets_dzj3.h) — S9280/S9210 DZJ3.
DZJ3_DEF=(-DROOT_OFFSETS_HEADER='"offsets_dzj3.h"')
"$CC" "${CFLAGS[@]}" "${LDFLAGS[@]}" "${DZJ3_DEF[@]}" -o libtimer_std_dzj3.so timer-dzj3-apk.c
"$CC" "${CFLAGS[@]}" "${LDFLAGS[@]}" "${DZJ3_DEF[@]}" -DROOT_LSPOSED -o libtimer_lspd_dzj3.so timer-dzj3-apk.c

# EZK5 profile: EZK5 offsets (native/offsets_ezk5.h) — S9210 EZK5 (6.1.162).
EZK5_DEF=(-DROOT_OFFSETS_HEADER='"offsets_ezk5.h"')
"$CC" "${CFLAGS[@]}" "${LDFLAGS[@]}" "${EZK5_DEF[@]}" -o libtimer_std_ezk5.so timer-dzj3-apk.c
"$CC" "${CFLAGS[@]}" "${LDFLAGS[@]}" "${EZK5_DEF[@]}" -DROOT_LSPOSED -o libtimer_lspd_ezk5.so timer-dzj3-apk.c

echo "built:"
ls -l libtimer_std.so libtimer_lspd.so libtimer_std_dzj3.so libtimer_lspd_dzj3.so \
      libtimer_std_ezk5.so libtimer_lspd_ezk5.so
