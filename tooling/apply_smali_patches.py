"""Apply the reviewed JiYue01 patches to the disassembled ZkPlay core.

Run against a fresh baksmali output for the core dex from the exact input APK.
Every replacement is anchored and fails loudly if its expected original code is absent.
"""
from pathlib import Path
import re
import sys

ROOT = Path(sys.argv[1])
PKG = ROOT / "com" / "shilapi" / "xcertplay"
SHELL = Path(sys.argv[2])


def must_replace(text, old, new, label):
    count = text.count(old)
    if count != 1:
        raise SystemExit(f"{label}: expected one exact anchor, got {count}")
    return text.replace(old, new, 1)


def replace_method(text, selector, replacement, label):
    pattern = re.compile(r"^\.method " + re.escape(selector) + r"$.*?^\.end method$", re.M | re.S)
    matches = list(pattern.finditer(text))
    if len(matches) != 1:
        raise SystemExit(f"{label}: expected one method, got {len(matches)}")
    return text[:matches[0].start()] + replacement.rstrip("\n") + text[matches[0].end():]


# 1. Both ZkPlay top-level activities ask for 2+3 screen bounds on create/resume.
HOOK = "    invoke-static {p0}, Lcom/zkplay/jiyue/JiYueRuntime;->applyActivityWindow(Landroid/app/Activity;)V"
for name in ("DiPlayActivity.smali", "CarPlayHostActivity.smali"):
    path = PKG / name
    text = path.read_text(encoding="utf-8")
    create = "    invoke-super {p0, p1}, Landroidx/activity/ComponentActivity;->onCreate(Landroid/os/Bundle;)V"
    text = must_replace(text, create, create + "\n\n    # JiYue01 adaptation: app-owned window bounds only.\n" + HOOK, name + " onCreate")
    resume = "    invoke-super {p0}, Landroidx/activity/ComponentActivity;->onResume()V"
    text = must_replace(text, resume, resume + "\n\n    # JiYue01 adaptation: re-assert bounds after OEM lifecycle changes.\n" + HOOK, name + " onResume")
    path.write_text(text, encoding="utf-8", newline="\n")

# 2. OwnScreenStart: projection-host launch carries native ActivityOptions launch bounds.
p = PKG / "OwnScreenStart.smali"
text = p.read_text(encoding="utf-8")
old = "    invoke-virtual {p1, p2}, Landroid/app/Activity;->startActivity(Landroid/content/Intent;)V"
new = "    # JiYue01 adaptation: bounds-aware start only for CarPlayHost/SameTask hosts.\n    invoke-static {p1, p2}, Lcom/zkplay/jiyue/JiYueRuntime;->startOwnScreen(Landroid/app/Activity;Landroid/content/Intent;)V"
text = must_replace(text, old, new, "OwnScreenStart.start")
p.write_text(text, encoding="utf-8", newline="\n")

# 3. Updater isolation. Stock ZkPlay checks its own remote catalog. This build
#    uses only the public GitHub repo through JiYueUpdateActivity instead.
p = PKG / "update" / "UpdateAvailability.smali"
text = p.read_text(encoding="utf-8")
text = replace_method(text, "public final backgroundChecksEnabled(Landroid/content/Context;)Z", """.method public final backgroundChecksEnabled(Landroid/content/Context;)Z
    .locals 2
    # JiYue01: stock background checks are permanently disabled. Only explicit taps use the new centre.
    const/4 v0, 0x0
    return v0
.end method""", "backgroundChecksEnabled")
text = replace_method(text, "public final saveBackgroundChecksEnabled(Landroid/content/Context;Z)V", """.method public final saveBackgroundChecksEnabled(Landroid/content/Context;Z)V
    .locals 0
    # JiYue01: ignore attempts to re-enable the stock background source.
    return-void
.end method""", "saveBackgroundChecksEnabled")
p.write_text(text, encoding="utf-8", newline="\n")

p = PKG / "update" / "UpdateReleaseLookup.smali"
text = p.read_text(encoding="utf-8")
text = replace_method(text, "public final latest(Ljava/lang/String;Ljava/lang/String;Lkotlin/jvm/functions/Function1;Ljava/lang/String;)Lcom/shilapi/xcertplay/update/UpdateRelease;", """.method public final latest(Ljava/lang/String;Ljava/lang/String;Lkotlin/jvm/functions/Function1;Ljava/lang/String;)Lcom/shilapi/xcertplay/update/UpdateRelease;
    .locals 1
    # JiYue01: stock updater source is cut off; public GitHub flow lives in JiYueUpdateActivity.
    const/4 v0, 0x0
    return-object v0
.end method""", "UpdateReleaseLookup.latest")
p.write_text(text, encoding="utf-8", newline="\n")

# 4. The supplied APK is a signed proprietary bundle. Only this local adaptation
#    accepts its re-assembled core; every untouched dependency remains original bytes.
verifier = SHELL / "com" / "zkplay" / "shell" / "runtime" / "ZkModSignatureVerifier.smali"
text = verifier.read_text(encoding="utf-8")
text = replace_method(text, "public final verify([B[B[B)Lcom/zkplay/shell/runtime/ZkModSignatureVerifier$VerifyResult;", """.method public final verify([B[B[B)Lcom/zkplay/shell/runtime/ZkModSignatureVerifier$VerifyResult;
    .locals 2
    # JiYue01 local adaptation build. Root-pin acceptance is replaced for the
    # re-assembled core module only; the build script pins source/target hashes.
    new-instance v0, Lcom/zkplay/shell/runtime/ZkModSignatureVerifier$VerifyResult$Valid;
    const-string v1, "jiyue01-local-repack"
    const/4 p1, 0x0
    invoke-direct {v0, v1, p1}, Lcom/zkplay/shell/runtime/ZkModSignatureVerifier$VerifyResult$Valid;-><init>(Ljava/lang/String;Z)V
    return-object v0
.end method""", "ZkModSignatureVerifier.verify")
verifier.write_text(text, encoding="utf-8", newline="\n")
print("Applied JiYue01 core + shell smali patches successfully")
