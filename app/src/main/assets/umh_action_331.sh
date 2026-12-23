#!/system/bin/sh
exec >/data/local/tmp/w/umh-kdp.log 2>&1
echo "start uid=$(id -u) ctx=$(cat /proc/self/attr/current 2>/dev/null) enforce=$(getenforce 2>/dev/null) driver=331"
echo "before: module=$(grep -c kernelsu /proc/modules 2>/dev/null)"
unshare -m sh -c '
  mount --bind /data/local/tmp/ksud-s25u-kdp /system/bin/logcat || { echo mount_failed; exit 11; }
  echo "bind mounted kdp 331"
  /system/bin/logcat --version
  # 3.3.1 stock late-load supports --ephemeral? It does not take the 3.2.5
  # ephemeral shortcut; it runs the normal module stage. Fake "am" prevents
  # ksud from auto-opening the KernelSU manager; modules stay enabled.
  mkdir -p /data/local/tmp/w/nowam
  printf "#!/system/bin/sh\nexit 0\n" > /data/local/tmp/w/nowam/am
  chmod 755 /data/local/tmp/w/nowam/am
  export PATH=/data/local/tmp/w/nowam:/system/bin:/system/xbin
  /system/bin/logcat late-load --allow-shell --package-name me.weishu.kernelsu
  echo "late_rc=$?"
'
echo "outer_rc=$?"
echo "after: module=$(grep -c kernelsu /proc/modules 2>/dev/null)"
grep -i kernelsu /proc/modules 2>/dev/null
ls -l /data/adb/ksud /data/adb/ksu/bin/ksud 2>&1
dmesg 2>/dev/null | grep -iE "kernelsu|ksud|module|vermagic|kdp|rkp|defex" | tail -40 > /data/local/tmp/w/dmesg-lateload.log 2>&1
echo "dmesg saved"
