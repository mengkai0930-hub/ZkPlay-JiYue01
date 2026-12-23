"""Rebuild the bootstrap bundle with the locally patched core module.

The original shell checks a pinned signature. The adaptation build patches that
single verifier to accept this local re-pack; untouched modules are byte-for-byte
original members. Hashes in the outer/inner manifests are updated so normal file
integrity checks still run.
"""
from pathlib import Path
import hashlib
import json
import sys
import tempfile
import zipfile

if len(sys.argv) != 4:
    raise SystemExit("usage: rebuild_bundle.py ORIGINAL.zkbundle NEW_CORE.dex OUTPUT.zkbundle")
source, new_core, output = map(Path, sys.argv[1:])


def sha(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


with zipfile.ZipFile(source) as z:
    bundle_manifest = json.loads(z.read("bundle-manifest.json"))
    names = [e.filename for e in z.infolist() if e.filename.startswith("modules/")]
    raw = {name: z.read(name) for name in names}
    meta = {name: z.read(name) for name in ("SIGNATURE.sig", "signing-cert.json")}

core_name = next(n for n in names if "/zkplay-core-" in n)
with zipfile.ZipFile(tempfile.SpooledTemporaryFile(), "w") as _:
    pass

with zipfile.ZipFile(source) as z:
    old_mod_zip = z.read(core_name)

import io
with zipfile.ZipFile(io.BytesIO(old_mod_zip)) as mod:
    manifest = json.loads(mod.read("manifest.json"))
    cert = mod.read("signing-cert.json")
    sig = mod.read("SIGNATURE.sig")

dex_bytes = new_core.read_bytes()
manifest["files"]["classes.dex"] = sha(dex_bytes)
manifest_bytes = (json.dumps(manifest, ensure_ascii=False, indent=2) + "\n").encode("utf-8")
out = io.BytesIO()
with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED, compresslevel=9) as mod:
    mod.writestr("manifest.json", manifest_bytes)
    mod.writestr("SIGNATURE.sig", sig)
    mod.writestr("signing-cert.json", cert)
    mod.writestr("classes.dex", dex_bytes)
new_module = out.getvalue()
raw[core_name] = new_module
new_module_hash = sha(new_module)
updated = False
for module in bundle_manifest["modules"]:
    if module["file"] == core_name:
        module["sha256"] = new_module_hash
        updated = True
if not updated:
    raise SystemExit("core entry missing in bundle manifest")
bundle_bytes = (json.dumps(bundle_manifest, ensure_ascii=False, indent=2) + "\n").encode("utf-8")
with zipfile.ZipFile(output, "w", zipfile.ZIP_DEFLATED, compresslevel=9) as z:
    z.writestr("bundle-manifest.json", bundle_bytes)
    z.writestr("SIGNATURE.sig", meta["SIGNATURE.sig"])
    z.writestr("signing-cert.json", meta["signing-cert.json"])
    for name in names:
        z.writestr(name, raw[name])
print("core.dex sha256=" + sha(dex_bytes))
print("core module sha256=" + new_module_hash)
print("bundle sha256=" + sha(output.read_bytes()))
print("output bytes=" + str(output.stat().st_size))
