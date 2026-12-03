"""Register the local SSH key as a deploy key on the repository.

A deploy key is scoped to one repository and is authorised through the
repository's own admin permission, so it does not need the
`admin:public_key` OAuth scope that a *user* SSH key would require.
"""
import json
import os
import subprocess
import sys
import urllib.error
import urllib.request

OWNER = "16364"
REPO = "line-puppy-duo"
KEY_PATH = os.path.expanduser(r"~\.ssh\id_ed25519_github_linepuppy")


def token():
    return subprocess.run(
        ["gh", "auth", "token"], capture_output=True, check=True
    ).stdout.decode().strip()


def rest(method, path, payload=None):
    data = json.dumps(payload).encode() if payload is not None else None
    req = urllib.request.Request(
        "https://api.github.com" + path,
        data=data,
        method=method,
        headers={
            "Authorization": f"Bearer {token()}",
            "Accept": "application/vnd.github+json",
            "X-GitHub-Api-Version": "2022-11-28",
            "User-Agent": "deploy-key-script",
            "Content-Type": "application/json",
        },
    )
    try:
        with urllib.request.urlopen(req, timeout=60) as resp:
            body = resp.read().decode()
            return json.loads(body) if body else {}
    except urllib.error.HTTPError as exc:
        return {"__error__": exc.code, "__body__": exc.read().decode()[:250]}


def main():
    public = open(KEY_PATH + ".pub").read().strip()
    result = rest(
        "POST",
        f"/repos/{OWNER}/{REPO}/keys",
        {"title": "LinePuppy dev deploy key", "key": public, "read_only": False},
    )
    if "id" in result:
        print(f"deploy key created: id={result['id']} title={result['title']}")
        return 0
    print("FAILED:", result.get("__error__"), result.get("__body__", ""))
    return 1


if __name__ == "__main__":
    sys.exit(main())
