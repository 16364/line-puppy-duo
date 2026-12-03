"""Verify that the README renders correctly on the repository page.

Posts the local README to GitHub's markdown renderer, which is what the
repository page uses, and checks the resulting structure.
"""
import json
import re
import subprocess
import sys
import urllib.error
import urllib.request

OWNER_REPO = "16364/line-puppy-duo"
README = r"D:\gem\line-puppy-duo\README.md"


def token():
    return subprocess.run(
        ["gh", "auth", "token"], capture_output=True, check=True
    ).stdout.decode().strip()


def render(text):
    """Render markdown exactly the way the repository page does."""
    payload = json.dumps(
        {"text": text, "mode": "gfm", "context": OWNER_REPO}, ensure_ascii=False
    ).encode("utf-8")
    req = urllib.request.Request(
        "https://api.github.com/markdown",
        data=payload,
        method="POST",
        headers={
            "Authorization": f"Bearer {token()}",
            "Accept": "application/vnd.github+json",
            "Content-Type": "application/json; charset=utf-8",
            "User-Agent": "readme-check",
        },
    )
    with urllib.request.urlopen(req, timeout=60) as resp:
        return resp.read().decode("utf-8")


def main():
    text = open(README, encoding="utf-8").read()
    html = render(text)
    print(f"source : {len(text)} chars")
    print(f"rendered: {len(html)} chars")

    checks = {
        "centered header block": r'<div\s+align="center"',
        "badge images": r"img\.shields\.io|github\.com/.*badge\.svg",
        "release link": r"/releases",
        "ci badge": r"workflows/android-ci\.yml",
        "tables": r"<table[\s>]",
        "code blocks": r"<pre[\s>]|<code[\s>]",
        "image preview-rig": r"docs/preview-rig\.png",
    }
    print()
    for label, pattern in checks.items():
        count = len(re.findall(pattern, html))
        status = "OK  " if count else "MISS"
        print(f"  {status} {label}" + (f" (x{count})" if count else ""))

    # Unrendered markdown leaking into the page would show up as literal
    # table pipes or asterisks in the text.
    text_only = re.sub(r"<[^>]+>", " ", html)
    problems = []
    if "| --- |" in text_only:
        problems.append("a markdown table did not render")
    if "**" in text_only:
        problems.append("bold markers did not render")
    print()
    if problems:
        for p in problems:
            print("  WARN:", p)
    else:
        print("  no unrendered markdown markers found")

    # Show the heading outline GitHub will build the table of contents from.
    headings = re.findall(r"<h([1-4])[^>]*>(.*?)</h\1>", html, re.S)
    print()
    print("heading outline:")
    for level, body in headings:
        label = re.sub(r"<[^>]+>", "", body).strip()
        print(f"  {'  ' * (int(level) - 1)}{'#' * int(level)} {label}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
