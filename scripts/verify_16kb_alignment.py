import io
import os
import struct
import sys
import zipfile


def check_elf_16kb(buf: bytes, label: str) -> bool:
    if buf[:4] != b"\x7fELF":
        print(f"SKIP (not ELF): {label}")
        return True
    ei_class = buf[4]
    ei_data = buf[5]
    endian = "<" if ei_data == 1 else ">"
    aligns = []
    if ei_class == 2:
        e_phoff = struct.unpack_from(endian + "Q", buf, 32)[0]
        e_phentsize, e_phnum = struct.unpack_from(endian + "HH", buf, 54)
        for i in range(e_phnum):
            off = e_phoff + i * e_phentsize
            p_type = struct.unpack_from(endian + "I", buf, off)[0]
            if p_type == 1:
                aligns.append(struct.unpack_from(endian + "Q", buf, off + 48)[0])
    else:
        e_phoff = struct.unpack_from(endian + "I", buf, 28)[0]
        e_phentsize, e_phnum = struct.unpack_from(endian + "HH", buf, 42)
        for i in range(e_phnum):
            off = e_phoff + i * e_phentsize
            p_type = struct.unpack_from(endian + "I", buf, off)[0]
            if p_type == 1:
                aligns.append(struct.unpack_from(endian + "I", buf, off + 28)[0])
    ok = bool(aligns) and all(a >= 16384 for a in aligns)
    status = "PASS (16KB)" if ok else "FAIL (<16KB)"
    print(f"[{status}] {label}: {ei_class*32}-bit PT_LOAD aligns={aligns}")
    return ok


def scan_archive(path: str) -> bool:
    all_ok = True
    so_count = 0
    with zipfile.ZipFile(path) as z:
        for name in sorted(z.namelist()):
            if name.endswith(".so"):
                so_count += 1
                if not check_elf_16kb(z.read(name), f"{os.path.basename(path)}::{name}"):
                    all_ok = False
    print(f"Summary for {path}: {so_count} .so files, all_16kb_ok={all_ok}")
    return all_ok


if __name__ == "__main__":
    if len(sys.argv) < 2:
        print("Usage: verify_16kb_alignment.py <apk|aab|aar|so>...")
        sys.exit(2)
    overall = True
    for target in sys.argv[1:]:
        if target.endswith((".apk", ".aab", ".aar", ".zip")):
            if not scan_archive(target):
                overall = False
        elif target.endswith(".so"):
            if not check_elf_16kb(open(target, "rb").read(), target):
                overall = False
        else:
            print(f"Unknown file type: {target}")
            overall = False
    sys.exit(0 if overall else 1)
