"""Reject web screens, bundled scripts and WebView creation in any DEX, including libraries."""
from pathlib import Path
from zipfile import ZipFile
import os
import re
import subprocess
import sys

apk = Path(sys.argv[1]).resolve()
sdk = Path(os.environ.get('ANDROID_HOME') or os.environ['ANDROID_SDK_ROOT'])
tools = sorted((sdk/'build-tools').glob('*/dexdump'),reverse=True)
if not tools:
    raise SystemExit("Android SDK dexdump is required")
with ZipFile(apk) as bundle:
    pages = [name for name in bundle.namelist()
             if name.lower().endswith(('.htm','.html','.js','.mjs','.css'))]
    if pages:
        raise SystemExit(f"Unexpected web assets: {pages}")
    dex_count = sum(bool(re.fullmatch(r"classes\d*\.dex", n)) for n in bundle.namelist())
    for n in bundle.namelist():
        if n.startswith('res/') and n.endswith('.xml'):
            layout = bundle.read(n).replace(b'\0',b'')
            if b'WebView' in layout:
                raise SystemExit(f'WebView XML reference in {n}')

seen = 0
refs = 0
with subprocess.Popen([str(tools[0]), '-d', str(apk)], stdout=subprocess.PIPE) as proc:
    for line in proc.stdout:
        if b'Class descriptor' in line:
            seen += 1
        if b'Landroid/webkit/WebView;' in line:
            refs += 1
            if any(op in line for op in (b'new-instance', b'Superclass', b'WebView;.<init>', b'WebView;.load', b'WebView;.evaluateJavascript', b'WebView;.addJavascriptInterface')):
                proc.kill()
                raise SystemExit('WebView constructor, subclass or content loading found: ' + line.decode(errors='replace'))
    if proc.wait() or not seen or not dex_count:
        raise SystemExit("No usable DEX inspection")
print(f"Checked {dex_count} DEX files and {seen} classes. No WebView creation, subclasses, page loads or packaged web assets. {refs} WebView type references.")
