"""
Push a local git commit to GitHub through the REST API.

The normal `git push` over HTTPS to github.com is blocked on this network
(GET works, POST is reset), while api.github.com is reachable. The Git Data
API can recreate the commit remotely:

  1. upload a blob for every changed file
  2. build a tree on top of the remote branch tree
  3. create a commit with the local message / author
  4. move the branch ref

Usage:  python push_via_api.py <owner/repo> <branch> <ref>
"""
import base64
import json
import os
import subprocess
import sys
import urllib.error
import urllib.request

OWNER_REPO = sys.argv[1]
BRANCH = sys.argv[2]
LOCAL_REF = sys.argv[3]
API = "https://api.github.com"


REPO_ROOT = subprocess.run(
    ["git", "rev-parse", "--show-toplevel"], capture_output=True, check=True
).stdout.decode().strip()


def git(*args, binary=False):
    """Run git in the repository root.

    The root matters for path-limited commands such as `ls-tree -- <path>`:
    git resolves those pathspecs against the current directory, so running
    from the tools/ subdirectory would silently match nothing.
    """
    out = subprocess.run(
        ["git", "-C", REPO_ROOT, *args],
        capture_output=True,
        check=True,
    ).stdout
    return out if binary else out.decode("utf-8", "replace")


def token():
    return subprocess.run(
        ["gh", "auth", "token"], capture_output=True, check=True
    ).stdout.decode().strip()


def api(method, path, payload=None, allow_404=False):
    data = json.dumps(payload).encode() if payload is not None else None
    req = urllib.request.Request(
        API + path,
        data=data,
        method=method,
        headers={
            "Authorization": f"Bearer {token()}",
            "Accept": "application/vnd.github+json",
            "X-GitHub-Api-Version": "2022-11-28",
            "User-Agent": "line-puppy-push-script",
            "Content-Type": "application/json",
        },
    )
    try:
        with urllib.request.urlopen(req, timeout=60) as resp:
            body = resp.read().decode("utf-8", "replace")
            return json.loads(body) if body else {}
    except urllib.error.HTTPError as exc:
        detail = exc.read().decode("utf-8", "replace")
        if allow_404 and exc.code == 404:
            return None
        raise SystemExit(f"{method} {path} -> HTTP {exc.code}\n{detail}")


def apply_changes(owner, repo, tree_sha, changes):
    """Rebuild a tree so that it contains `changes`.

    `changes` maps a path *relative to tree_sha* to an entry
    ({"mode", "type", "sha"}) or to None for a deletion.

    The tree API is picky: passing a full path such as
    ".github/workflows/android-ci.yml" together with `base_tree` is rejected
    with HTTP 404 whenever the blob actually differs from the one in the
    base tree. Applying the change to the *sub*tree and using a path
    relative to that subtree works, so the tree is rebuilt bottom up.
    """
    if not changes:
        return tree_sha

    direct = {}
    subdirs = {}
    for path, entry in changes.items():
        if "/" in path:
            directory, _, rest = path.partition("/")
            subdirs.setdefault(directory, {})[rest] = entry
        else:
            direct[path] = entry

    entries = []
    for path, entry in direct.items():
        if entry is None:
            # A null sha removes the path from the tree.
            entries.append({"path": path, "mode": "100644", "type": "blob", "sha": None})
        else:
            entries.append({"path": path, **entry})

    for directory, sub_changes in subdirs.items():
        children = api("GET", f"/repos/{owner}/{repo}/git/trees/{tree_sha}")["tree"]
        child = next(
            (c for c in children if c["path"] == directory and c["type"] == "tree"),
            None,
        )
        if child is None:
            # The directory does not exist yet; build it from scratch.
            new_child = api(
                "POST",
                f"/repos/{owner}/{repo}/git/trees",
                {
                    "tree": [
                        {
                            "path": name,
                            **({"mode": "100644", "type": "blob", "sha": None}
                               if value is None else value),
                        }
                        for name, value in sub_changes.items()
                    ]
                },
            )["sha"]
        else:
            new_child = apply_changes(owner, repo, child["sha"], sub_changes)
        entries.append(
            {"path": directory, "mode": "040000", "type": "tree", "sha": new_child}
        )

    return api(
        "POST",
        f"/repos/{owner}/{repo}/git/trees",
        {"base_tree": tree_sha, "tree": entries},
    )["sha"]


def main():
    owner, repo = OWNER_REPO.split("/")

    # --- remote state -------------------------------------------------
    # The branch may not exist yet; in that case fork it from the repo's
    # default branch and create the ref afterwards.
    ref = api(
        "GET", f"/repos/{owner}/{repo}/git/ref/heads/{BRANCH}", allow_404=True
    )
    if ref is not None:
        remote_head = ref["object"]["sha"]
    else:
        default_branch = api("GET", f"/repos/{owner}/{repo}")["default_branch"]
        ref = api("GET", f"/repos/{owner}/{repo}/git/ref/heads/{default_branch}")
        remote_head = ref["object"]["sha"]
        print(f"branch {BRANCH} does not exist yet; creating it from {default_branch}")
    # `base_tree` must be a tree SHA, not a commit SHA.
    base_tree = api("GET", f"/repos/{owner}/{repo}/git/commits/{remote_head}")["tree"]["sha"]
    print(f"remote head : {remote_head}")
    print(f"remote tree : {base_tree}")

    # --- local commit metadata ---------------------------------------
    local_sha = git("rev-parse", LOCAL_REF).strip()
    parent = git("rev-parse", f"{LOCAL_REF}^").strip()
    message = git("log", "-1", "--format=%B", LOCAL_REF)
    author = git("log", "-1", "--format=%an <%ae>", LOCAL_REF).strip()
    author_name, author_email = author.rsplit(" <", 1)
    author_email = author_email.rstrip(">")
    author_date = git("log", "-1", "--format=%aI", LOCAL_REF).strip()
    committer_name = git("log", "-1", "--format=%cn", LOCAL_REF).strip()
    committer_email = git("log", "-1", "--format=%ce", LOCAL_REF).strip()
    committer_date = git("log", "-1", "--format=%cI", LOCAL_REF).strip()
    print(f"local {LOCAL_REF}: {local_sha} (parent {parent})")

    # The local parent must exist on the remote, otherwise the API cannot
    # attach the new commit to the branch history.
    #
    # A commit recreated through the API never has the same SHA as the local
    # one (the author/committer timestamps are re-encoded), so after the
    # first API push the local parent is missing upstream even though the
    # content is identical. In that case the remote head becomes the parent
    # and the diff is computed against the *remote* tree, so the new commit
    # carries the whole difference instead of just the last commit.
    local_parent = api(
        "GET", f"/repos/{owner}/{repo}/git/commits/{parent}", allow_404=True
    )
    diff_base = f"{LOCAL_REF}^"
    if local_parent is None:
        # The remote head has to be a local object for `git diff` to work
        # against it. Fetching uses GET, which this network allows.
        subprocess.run(
            ["git", "-C", REPO_ROOT, "fetch", "origin", BRANCH],
            capture_output=True,
            check=False,
        )
        diff_base = remote_head
        print(
            f"local parent {parent[:10]} was recreated upstream; "
            f"diffing against the remote head {remote_head[:10]} instead"
        )
    else:
        print(f"parent {parent[:10]} present on remote: yes")

    # --- upload blobs -------------------------------------------------
    # Deleting a path that is already gone from the base tree makes the
    # tree API fail with "GitRPC::BadObjectState", so the set of paths that
    # still exists is fetched first.
    base_tree_paths = {
        e["path"]
        for e in api(
            "GET", f"/repos/{owner}/{repo}/git/trees/{base_tree}?recursive=1"
        )["tree"]
    }

    # path -> entry, where entry is None for a deletion
    changes = {}
    changed = git("diff", "--name-status", diff_base, LOCAL_REF).splitlines()
    for line in changed:
        status, path = line.split("\t", 1)
        if status == "D":
            if path not in base_tree_paths:
                print(f"  skip  D {path} (already absent upstream)")
                continue
            changes[path] = None
            continue
        mode = git("ls-tree", LOCAL_REF, "--", path).split()[0]
        content = git("show", f"{LOCAL_REF}:{path}", binary=True)
        blob = api(
            "POST",
            f"/repos/{owner}/{repo}/git/blobs",
            {"content": base64.b64encode(content).decode(), "encoding": "base64"},
        )
        changes[path] = {"mode": mode, "type": "blob", "sha": blob["sha"]}
        print(f"  blob {status} {path} -> {blob['sha'][:10]}")

    # --- build the tree -----------------------------------------------
    tree_sha = apply_changes(owner, repo, base_tree, changes)
    print(f"tree: {tree_sha}")

    # --- create the commit --------------------------------------------
    commit = api(
        "POST",
        f"/repos/{owner}/{repo}/git/commits",
        {
            "message": message,
            "tree": tree_sha,
            "parents": [remote_head],
            "author": {
                "name": author_name,
                "email": author_email,
                "date": author_date,
            },
            "committer": {
                "name": committer_name,
                "email": committer_email,
                "date": committer_date,
            },
        },
    )
    print(f"commit: {commit['sha']}")

    # --- move the ref --------------------------------------------------
    try:
        api(
            "PATCH",
            f"/repos/{owner}/{repo}/git/refs/heads/{BRANCH}",
            {"sha": commit["sha"], "force": False},
        )
    except SystemExit:
        api(
            "POST",
            f"/repos/{owner}/{repo}/git/refs",
            {"ref": f"refs/heads/{BRANCH}", "sha": commit["sha"]},
        )
    print(f"branch {BRANCH} now points at {commit['sha']}")


if __name__ == "__main__":
    main()
