"""Publish curated source + verified local artifacts to ZkPlay-JiYue01.

Authorization comes from the already-connected same-user GitHub connector
process through the locally verified connected_github helper. The token is
kept in this process only: never written, printed, logged, put in an APK or
sent to the car. All release/asset URLs are hard-coded to ZkPlay-JiYue01.
"""
from __future__ import annotations
import argparse
import base64
import hashlib
import json
from pathlib import Path
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

OWNER = "mengkai0930-hub"
REPO = "ZkPlay-JiYue01"
API = f"https://api.github.com/repos/{OWNER}/{REPO}"
TOKEN_HELPERS = Path(__file__).resolve().parents[2] / "diplay-jiyue" / "tooling"
sys.path.insert(0, str(TOKEN_HELPERS))
from connected_github import connected_token  # noqa: E402


class GitHubApiError(RuntimeError):
    def __init__(self, message: str, code: int):
        super().__init__(message)
        self.code = code


def api_request(token: str, method: str, url: str, payload=None, raw: bytes | None = None,
                content_type: str = "application/json; charset=utf-8", timeout: int = 120):
    headers = {
        "Authorization": f"Bearer {token}",
        "Accept": "application/vnd.github+json",
        "User-Agent": "ZkPlay-JiYue01-Release",
        "X-GitHub-Api-Version": "2022-11-28",
    }
    data = raw
    if payload is not None:
        data = json.dumps(payload, ensure_ascii=False).encode("utf-8")
    if data is not None:
        headers["Content-Type"] = content_type
    request = urllib.request.Request(url, data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(request, timeout=timeout) as response:
            body = response.read()
            if response.status == 204 or not body:
                return {}
            return json.loads(body.decode("utf-8"))
    except urllib.error.HTTPError as e:
        detail = e.read().decode("utf-8", "replace")[:1200]
        raise GitHubApiError(f"GitHub HTTP {e.code} for {method} {url}: {detail}", e.code) from None


def push_source(token: str, source_root: Path, message: str) -> str:
    files = sorted(p for p in source_root.rglob("*") if p.is_file())
    if not files:
        raise SystemExit("source root is empty")
    # GitHub's Git Data API rejects blob creation on a completely empty repo.
    # Bootstrap main with a real contents-API commit, then normal tree flow works.
    try:
        api_request(token, "GET", f"{API}/git/ref/heads/main")
    except GitHubApiError as e:
        if e.code in (404, 409):
            api_request(token, "PUT", f"{API}/contents/README.md", {
                "message": "Initialize ZkPlay JiYue01 repository",
                "content": base64.b64encode("# ZkPlay JiYue 01\n".encode("utf-8")).decode("ascii"),
                "branch": "main",
            })
        else:
            raise
    tree_items = []
    for path in files:
        rel = path.relative_to(source_root).as_posix()
        if any(part in {".git", "__pycache__"} for part in path.parts):
            continue
        raw = path.read_bytes()
        blob = api_request(token, "POST", f"{API}/git/blobs",
                            {"content": base64.b64encode(raw).decode("ascii"), "encoding": "base64"})
        tree_items.append({"path": rel, "mode": "100644", "type": "blob", "sha": blob["sha"]})
        print(f"blob {rel} {len(raw)}", flush=True)
    parent = None
    try:
        ref = api_request(token, "GET", f"{API}/git/ref/heads/main")
        parent = ref["object"]["sha"]
    except GitHubApiError as e:
        if e.code not in (404, 409):
            raise
    tree_payload = {"tree": tree_items}
    if parent:
        tree_payload["base_tree"] = parent
    tree = api_request(token, "POST", f"{API}/git/trees", tree_payload)
    commit_payload = {"message": message, "tree": tree["sha"], "parents": [parent] if parent else []}
    commit = api_request(token, "POST", f"{API}/git/commits", commit_payload)
    if parent:
        api_request(token, "PATCH", f"{API}/git/refs/heads/main", {"sha": commit["sha"], "force": False})
    else:
        api_request(token, "POST", f"{API}/git/refs", {"ref": "refs/heads/main", "sha": commit["sha"]})
    api_request(token, "PATCH", API, {
        "description": "ZkPlay 极越01 独立适配：第2/3屏窗口、Simo Companion Adapter-only、公开 GitHub 手动更新与可复现补丁。",
        "has_issues": True,
    })
    print(f"source_commit={commit['sha']}", flush=True)
    return commit["sha"]


def sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(1024 * 1024), b""):
            h.update(chunk)
    return h.hexdigest()


def public_get(url: str, binary: bool = False, timeout: int = 180):
    request = urllib.request.Request(url, headers={"User-Agent": "ZkPlay-JiYue01-public-verifier", "Accept": "*/*"})
    with urllib.request.urlopen(request, timeout=timeout) as r:
        return r.status, r.read()


def publish_release(token: str, dist: Path, version: str, notes_file: Path, verification: Path,
                    replace_existing: bool = False) -> None:
    tag = f"v{version}"
    apk_name = f"ZkPlay-JiYue01-{version}.apk"
    source_name = f"ZkPlay-JiYue01-{version}-adapter-source.zip"
    asset_names = [apk_name, "SHA256SUMS.txt", "update-manifest.json", source_name]
    asset_paths = [dist / name for name in asset_names]
    for path in asset_paths:
        if not path.is_file():
            raise SystemExit(f"missing release asset: {path}")
    expected = {p.name: sha256_file(p) for p in asset_paths}
    manifest = json.loads((dist / "update-manifest.json").read_text(encoding="utf-8"))
    if manifest["apkName"] != apk_name or manifest["apkSha256"] != expected[apk_name] or manifest["versionCode"] <= 1307:
        raise SystemExit("update-manifest does not match the local APK")
    existing = None
    try:
        existing = api_request(token, "GET", f"{API}/releases/tags/{tag}")
    except GitHubApiError as e:
        if e.code != 404:
            raise
    if existing and not replace_existing:
        raise SystemExit(f"release {tag} already exists; pass --replace-existing only for an explicit same-tag correction")
    notes = notes_file.read_text(encoding="utf-8")
    if existing:
        # Explicit correction of an unpublished-to-owner build: keep tag/identity, replace every asset.
        release = api_request(token, "PATCH", f"{API}/releases/{existing['id']}", {
            "name": f"ZkPlay JiYue 01 {version}", "body": notes, "draft": False, "prerelease": False,
        })
        for asset in existing.get("assets", []):
            api_request(token, "DELETE", f"{API}/releases/assets/{asset['id']}")
    else:
        release = api_request(token, "POST", f"{API}/releases", {
            "tag_name": tag, "target_commitish": "main", "name": f"ZkPlay JiYue 01 {version}",
            "body": notes, "draft": True, "prerelease": False,
        })
    rid = str(release["id"])
    upload = str(release["upload_url"]).replace("{?name,label}", "")
    if not upload.startswith("https://uploads.github.com/") or not rid:
        raise SystemExit("GitHub did not return a valid draft upload URL")
    try:
        for path in asset_paths:
            url = upload + "?name=" + urllib.parse.quote(path.name)
            print(f"upload {path.name} {path.stat().st_size} bytes", flush=True)
            uploaded = api_request(token, "POST", url, raw=path.read_bytes(),
                                   content_type="application/octet-stream", timeout=300)
            if uploaded.get("state") != "uploaded":
                raise RuntimeError(f"asset {path.name} state={uploaded.get('state')}")
            print(f"  uploaded state={uploaded['state']} id={uploaded['id']}", flush=True)
        published = api_request(token, "PATCH", f"{API}/releases/{rid}", {"draft": False, "prerelease": False})
    except Exception:
        try:
            api_request(token, "DELETE", f"{API}/releases/{rid}")
        except Exception:
            pass
        raise
    print(f"published tag={published['tag_name']} draft={published['draft']} url={published['html_url']}", flush=True)
    time.sleep(2)
    # Every verification below uses anonymous requests only.
    api_url = f"{API}/releases/tags/{tag}"
    status, raw = public_get(api_url)
    verified = json.loads(raw)
    if status != 200 or verified.get("draft") is not False or verified.get("tag_name") != tag:
        raise SystemExit("public release verification failed")
    server_assets = {a["name"]: a for a in verified.get("assets", [])}
    report = {
        "verified_at_unix": int(time.time()), "public_api": api_url, "http_status": status,
        "html_url": verified["html_url"], "tag_name": verified["tag_name"], "draft": verified["draft"],
        "prerelease": verified["prerelease"], "authenticated_download": False, "assets": [],
    }
    for name in asset_names:
        a = server_assets.get(name)
        if not a or a.get("state") != "uploaded":
            raise SystemExit(f"public release missing uploaded asset {name}")
        url = a["browser_download_url"]
        if not url.startswith(f"https://github.com/{OWNER}/{REPO}/releases/download/{tag}/"):
            raise SystemExit("unexpected public download origin")
        print(f"public download {name}", flush=True)
        code, content = public_get(url)
        actual_hash = hashlib.sha256(content).hexdigest()
        item = {
            "name": name, "url": url, "http_status": code, "bytes": len(content),
            "sha256_remote": actual_hash, "sha256_local": expected[name],
            "matches": len(content) == asset_paths[asset_names.index(name)].stat().st_size and actual_hash == expected[name],
            "github_digest": a.get("digest"),
        }
        report["assets"].append(item)
        if code != 200 or not item["matches"]:
            raise SystemExit(f"public download verification failed for {name}: {item}")
        print(f"  verified bytes={len(content)} sha256={actual_hash}", flush=True)
    report["ok"] = True
    verification.parent.mkdir(parents=True, exist_ok=True)
    verification.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(f"PUBLIC VERIFICATION OK -> {verification}")


def main() -> None:
    p = argparse.ArgumentParser()
    p.add_argument("--source-root")
    p.add_argument("--commit-message", default="Update ZkPlay JiYue01 adaptation")
    p.add_argument("--dist")
    p.add_argument("--version")
    p.add_argument("--notes-file")
    p.add_argument("--verification", default="verification/public-release-download.json")
    p.add_argument("--skip-source", action="store_true")
    p.add_argument("--replace-existing", action="store_true")
    args = p.parse_args()
    token = connected_token()
    me = api_request(token, "GET", "https://api.github.com/user")
    if me.get("login") != OWNER:
        raise SystemExit("connected token belongs to unexpected account")
    print(f"authorized login={me['login']} token=<not printed>", flush=True)
    repo = api_request(token, "GET", API)
    if repo.get("private") is not False or repo.get("full_name") != f"{OWNER}/{REPO}":
        raise SystemExit("repository must exist and be public")
    if not args.skip_source:
        if not args.source_root:
            raise SystemExit("--source-root required")
        commit = push_source(token, Path(args.source_root), args.commit_message)
    else:
        commit = api_request(token, "GET", f"{API}/git/ref/heads/main")["object"]["sha"]
    if args.dist and args.version and args.notes_file:
        if not commit:
            raise SystemExit("no main commit")
        publish_release(token, Path(args.dist), args.version, Path(args.notes_file), Path(args.verification),
                        args.replace_existing)


if __name__ == "__main__":
    main()
