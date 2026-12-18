"""Fail the release build when Play cannot symbolicate crashes."""
from pathlib import Path
import re
import sys
from zipfile import ZipFile


def require(condition, message):
    if not condition:
        raise SystemExit(f"Play bundle check failed: {message}")


with ZipFile(sys.argv[1]) as bundle:
    paths = set(bundle.namelist())
    metadata = "BUNDLE-METADATA/com.android.tools.build."
    mapping = metadata + "obfuscation/proguard.map"
    require(mapping in paths, "missing R8 mapping")
    data = bundle.read(mapping)
    require(b" -> " in data and data == Path(sys.argv[2]).read_bytes(),
            "empty or mismatched R8 mapping")
    libraries = [path.split("/lib/", 1)[1] for path in paths
                 if re.fullmatch(r"[^/]+/lib/[^/]+/[^/]+\.so", path)]
    for library in libraries:
        base = metadata + "debugsymbols/" + library
        symbols = next((bundle.read(base + ext) for ext in (".sym", ".dbg")
                        if base + ext in paths), b"")
        require(symbols.startswith(b"\x7fELF") and b".symtab\0" in symbols,
                f"missing symbol table for {library}. Check the configured NDK.")
    manifest = bundle.read("base/manifest/AndroidManifest.xml")
    for permission in (b"com.google.android.gms.permission.AD_ID",
                       b"android.permission.ACCESS_ADSERVICES_"):
        require(permission not in manifest, "unexpected advertising permission")
    print(f"Verified matching R8 map, {len(libraries)} native symbol tables and ad permissions.")
