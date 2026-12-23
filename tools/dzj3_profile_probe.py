"""Read key static symbols and alloc call sites from a recovered vmlinux ELF.

Usage:
  VMLINUX=vmlinux.elf KERNEL=kernel python3 tools/dzj3_profile_probe.py

Paths default to ./vmlinux.elf and ./kernel.
"""
import os
import struct
from elftools.elf.elffile import ELFFile
from capstone import Cs, CS_ARCH_ARM64, CS_MODE_ARM

BASE = 0xffffffc008000000
VMLINUX = os.environ.get("VMLINUX", "vmlinux.elf")
KERNEL = os.environ.get("KERNEL", "kernel")

with open(KERNEL, "rb") as f:
    img = f.read()
syms = {}
with open(VMLINUX, "rb") as f:
    elf = ELFFile(f)
    symtab = elf.get_section_by_name(".symtab")
    for sym in symtab.iter_symbols():
        if sym.name:
            syms.setdefault(sym.name, []).append(sym["st_value"])
name2addr = {}
for name, values in syms.items():
    for value in values:
        name2addr.setdefault(value, name)

def off(name):
    values = syms.get(name)
    return (values[0] - BASE) if values else None

keys = [
    "init_cred", "kdp_enable", "init_task", "init_user_ns", "root_user",
    "init_groups", "init_ucounts", "selinux_state", "posix_timers_cache",
    "cred_jar", "system_unbound_wq", "call_usermodehelper_exec_work",
    "anon_pipe_buf_ops", "creds_fast_hash", "panic_on_warn",
]
print("=== key static symbols ===")
for key in keys:
    value = off(key)
    print(f"{key:34s} {('0x%08x' % value) if value is not None else 'NOT FOUND':>12s}")

def find_call(func, callees):
    func_off = off(func)
    if func_off is None:
        return None
    md = Cs(CS_ARCH_ARM64, CS_MODE_ARM)
    for ins in md.disasm(img[func_off:func_off + 0x400], BASE + func_off):
        if ins.mnemonic != "bl":
            continue
        raw = img[ins.address - BASE:ins.address - BASE + 4]
        word = struct.unpack("<I", raw)[0]
        imm = word & 0x03FFFFFF
        if imm & 0x02000000:
            imm -= 0x04000000
        target = ins.address + imm * 4
        callee = name2addr.get(target)
        if callee in callees:
            return ins.address - BASE + 4, callee
    return None

print("\n=== call sites ===")
for func, callees in [
    ("do_timer_create", {"kmem_cache_alloc", "kmem_cache_alloc_trace", "kmem_cache_alloc_node"}),
    ("prepare_creds", {"kmem_cache_alloc", "kmem_cache_alloc_trace", "kmem_cache_alloc_node"}),
    ("dup_task_struct", {"kmem_cache_alloc", "kmem_cache_alloc_trace", "kmem_cache_alloc_node"}),
    ("copy_process", {"kmem_cache_alloc", "kmem_cache_alloc_trace", "kmem_cache_alloc_node"}),
]:
    print(func, "->", find_call(func, callees))
