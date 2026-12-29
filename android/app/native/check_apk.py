"""Inspect the native payload in a Lingxi release APK. Uses only Python 3."""
import struct
import argparse
import zipfile

ARCHES = {"armeabi-v7a": (1, 40), "arm64-v8a": (2, 183), "x86": (1, 3), "x86_64": (2, 62)}
TARGETS = {"arm64": {"arm64-v8a"}, "arm32": {"armeabi-v7a"}, "emulator": {"x86_64", "x86"}}
REQUIRED = {"liblxprint.so", "libandroidx.graphics.path.so", "libtranslate_jni.so"}


def check_elf(path, data, abi):
    bits = data[4]
    if (data[:4] != b"\x7fELF" or data[5] != 1 or
            (bits, struct.unpack_from("<H", data, 18)[0]) != ARCHES[abi]):
        raise ValueError(f"{path}: ELF machine or bitness mismatch")
    if bits == 2:
        offset = struct.unpack_from("<Q", data, 32)[0]
        size, count = struct.unpack_from("<HH", data, 54)
        loads = [struct.unpack_from("<IIQQQQQQ", data, offset + i * size) for i in range(count)]
        alignments = [entry[7] for entry in loads if entry[0] == 1]
        if not alignments or min(alignments) < 16384:
            raise ValueError(f"{path}: incompatible 16 KiB segment alignment")
    if path.endswith("/liblxprint.so"):
        for method in ("create", "push", "finish", "close"):
            if b"Java_app_lingxi_Prints_" + method.encode() + b"\0" not in data:
                raise ValueError(f"{path}: missing JNI entry {method}")


def check(apk, target):
    libs = {abi: set() for abi in TARGETS[target]}
    with zipfile.ZipFile(apk) as archive:
        for path in archive.namelist():
            if path.startswith("lib/") and path.endswith(".so"):
                _, abi, name = path.split("/")
                if abi not in libs:
                    raise ValueError(f"{target}: unexpected ABI {abi}")
                check_elf(path, archive.read(path), abi)
                libs[abi].add(name)
    expected = REQUIRED.union(*libs.values())
    for abi, names in libs.items():
        if names != expected:
            raise ValueError(f"{abi}: missing {expected - names}")
        print(abi, *sorted(names))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk")
    parser.add_argument("--target", choices=TARGETS, default="arm64")
    args = parser.parse_args()
    check(args.apk, args.target)
