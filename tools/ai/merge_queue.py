"""Cross-worktree reminder ledger. No fetch, merge, deployment or network access."""
import argparse
import json
import os
from pathlib import Path
import subprocess
import tempfile
import zipfile


def git(*args):
    return subprocess.check_output(["git", *args], text=True, encoding="utf8").strip()


def resolve(ref):
    if Path(ref).is_file() and ref.endswith(".jar"):
        with zipfile.ZipFile(ref) as jar:
            matches = [n for n in jar.namelist() if n.endswith("build.properties")
                       and b"commit=" in jar.read(n) and b"seal=" in jar.read(n)]
            if len(matches) != 1:
                raise ValueError("cannot identify radaraddon build.properties")
            props = dict(s.split("=", 1) for s in jar.read(matches[0]).decode().splitlines() if "=" in s)
            if props.get("dirty") != "false":
                raise ValueError("cannot verify dirty build")
            ref = props["commit"]
    return git("rev-parse", "--verify", "--end-of-options", ref + "^{commit}")


def included(commit, head):
    code = subprocess.run(["git", "merge-base", "--is-ancestor", commit, head]).returncode
    if code not in (0, 1):
        raise ValueError("cannot check ancestry for " + commit)
    return code == 0


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest="action", required=True)
    add = commands.add_parser("add")
    add.add_argument("commit")
    add.add_argument("topic")
    add.add_argument("--branch")
    check = commands.add_parser("check")
    check.add_argument("target", nargs="?", default="HEAD")
    check.add_argument("--installed", help="also require the installed build in the candidate")
    args = parser.parse_args()
    folder = Path(git("rev-parse", "--path-format=absolute", "--git-common-dir")) / "radar-merge-queue"
    if args.action == "add":
        commit = resolve(args.commit)
        branch = args.branch or git("branch", "--show-current")
        if not branch or not args.topic.strip() or not included(commit, resolve(branch)):
            raise ValueError("supply a topic and source branch containing this commit")
        folder.mkdir(exist_ok=True)
        row = dict(commit=commit, branch=branch, topic=args.topic)
        with tempfile.NamedTemporaryFile(dir=folder, delete=False, mode="w", encoding="utf8") as f:
            json.dump(row, f, ensure_ascii=False)
        os.replace(f.name, folder / (commit + ".json"))
        print("registered", commit, branch, args.topic)
        return 0
    target = resolve(args.target)
    print("target", target, "queue", folder)
    rows = [json.loads(p.read_text("utf8")) for p in sorted(folder.glob("*.json"))]
    if not rows:
        print("No registrations. Check handoff and recent branch tips manually.")
    if args.installed:
        installed = resolve(args.installed)
        if not any(r["commit"] == installed for r in rows):
            rows.append(dict(commit=installed, branch="installed", topic=args.installed))
    missing = 0
    for row in rows:
        commit = row["commit"]
        if not included(commit, target):
            print("MISSING", commit[:12], row["branch"], row["topic"])
            missing += 1
    print("checked", len(rows), "missing", missing)
    return int(missing != 0)


if __name__ == "__main__":
    raise SystemExit(main())
