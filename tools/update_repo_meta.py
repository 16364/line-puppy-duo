"""Update the GitHub repository page metadata.

The About section of a repository has three fields that matter for anyone
landing on the page: the one-line description, the topic chips (GitHub's
search index) and the homepage link.
"""
import json
import os
import subprocess
import sys
import urllib.error
import urllib.request

OWNER = "16364"
REPO = "line-puppy-duo"

DESCRIPTION = (
    "🐶 Android 桌面宠物：马尔济斯与小金毛常驻桌面，"
    "13 态 Canvas 动画 + 接入任意 OpenAI 兼容大模型流式对话"
)

HOMEPAGE = "https://github.com/16364/line-puppy-duo/releases/latest"

TOPICS = [
    "android",
    "kotlin",
    "jetpack-compose",
    "desktop-pet",
    "canvas-animation",
    "openai-compatible",
    "chatbot",
    "server-sent-events",
    "android-overlay",
    "personal-project",
]


def token():
    return subprocess.run(
        ["gh", "auth", "token"], capture_output=True, check=True
    ).stdout.decode().strip()


def rest(method, path, payload=None):
    data = json.dumps(payload).encode("utf-8") if payload is not None else None
    req = urllib.request.Request(
        "https://api.github.com" + path,
        data=data,
        method=method,
        headers={
            "Authorization": f"Bearer {token()}",
            "Accept": "application/vnd.github+json",
            "X-GitHub-Api-Version": "2022-11-28",
            "User-Agent": "repo-meta",
            "Content-Type": "application/json; charset=utf-8",
        },
    )
    try:
        with urllib.request.urlopen(req, timeout=60) as resp:
            body = resp.read().decode("utf-8")
            return json.loads(body) if body else {}
    except urllib.error.HTTPError as exc:
        detail = exc.read().decode("utf-8", "replace")
        raise SystemExit(f"{method} {path} -> HTTP {exc.code}\n{detail}")


def main():
    result = rest(
        "PATCH",
        f"/repos/{OWNER}/{REPO}",
        {"description": DESCRIPTION, "homepage": HOMEPAGE},
    )
    print("description:", result.get("description"))
    print("homepage   :", result.get("homepage"))

    # PUT /topics replaces the whole set, so all of them go in one call.
    rest("PUT", f"/repos/{OWNER}/{REPO}/topics", {"names": TOPICS})
    repo = rest("GET", f"/repos/{OWNER}/{REPO}")
    print("topics     :", ", ".join(repo.get("topics", [])))

    # The README is the landing page; make sure it exists and is not empty.
    readme = rest("GET", f"/repos/{OWNER}/{REPO}/readme")
    print("readme     :", readme.get("path"), f"({readme.get('size')} bytes)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
