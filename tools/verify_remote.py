"""Verify that the remote branch matches the local commit."""
import json
import subprocess
import sys
import urllib.request

OWNER_REPO = "16364/line-puppy-duo"
BRANCH = "fix/audit-hardening"
API = "https://api.github.com"


def token():
    return subprocess.run(
        ["gh", "auth", "token"], capture_output=True, check=True
    ).stdout.decode().strip()


def api(path):
    req = urllib.request.Request(
        API + path,
        headers={
            "Authorization": f"Bearer {token()}",
            "Accept": "application/vnd.github+json",
            "X-GitHub-Api-Version": "2022-11-28",
            "User-Agent": "verify-script",
        },
    )
    with urllib.request.urlopen(req, timeout=60) as resp:
        return json.loads(resp.read().decode())


def git(*args):
    return subprocess.run(
        ["git", "-C", r"D:\gem\line-puppy-duo", *args],
        capture_output=True,
        check=True,
    ).stdout.decode("utf-8", "replace")


commit = api(f"/repos/{OWNER_REPO}/commits/{BRANCH}")
print(f"remote commit : {commit['sha']}")
print(f"local  commit : {git('rev-parse', 'HEAD').strip()}")
print(f"message       : {commit['commit']['message'].splitlines()[0]}")
print(f"author        : {commit['commit']['author']['name']} <{commit['commit']['author']['email']}>")
print(f"files changed : {len(commit['files'])}")

tree = api(f"/repos/{OWNER_REPO}/git/trees/{commit['sha']}?recursive=1")
paths = [e["path"] for e in tree["tree"]]

print()
print("deleted files still present? (expect none)")
for needle in ("PuppyRigRenderer", "SvgPathLoader", "SvgPathParser", "PuppyRig.kt"):
    hits = [p for p in paths if needle in p]
    print(f"  {needle:<18} {hits if hits else 'gone OK'}")

print()
print("new files present? (expect all four)")
for needle in (
    "SecretBox.kt",
    "TapStateMachine.kt",
    "PuppyArtworkCache.kt",
    "network_security_config.xml",
    "PuppyPalette.kt",
):
    hits = [p for p in paths if needle in p]
    print(f"  {needle:<30} {hits[0] if hits else 'MISSING!'}")

print()
print("new test present?")
hits = [p for p in paths if "TapStateMachineTest" in p]
print(f"  {hits[0] if hits else 'MISSING!'}")
