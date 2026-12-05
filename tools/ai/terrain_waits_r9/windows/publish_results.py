"""Publish one completed, isolated R9 flight batch to a new GitHub evidence branch."""
import argparse
import gzip
import hashlib
import json
import os
from pathlib import Path, PurePosixPath
import re
import subprocess
import sys
import tempfile

REPO = "shuixingyun806201590-collab/radaraddon"
REMOTE = "https://github.com/" + REPO + ".git"
BASE = "verify/terrain-waits-r9-20261205"
LABELS = {"A1", "B1", "A2", "B2", "A3", "B3"}
CHUNK = 1024 * 1024
PART_BYTES = 24 * CHUNK
RAW_FILES = {
    "whole-frame.jfr", "whole-frame.csv", "whole-scopes.csv", "frames.csv", "ticks.csv",
    "chunk-client.csv", "chunk-server.csv", "dh-waits.tsv", "dh-jfr.tsv",
    "slow-segments.json", "whole-summary.txt", "session.txt",
}


def validate(spec):
    if not isinstance(spec, list):
        raise ValueError("Expected a JSON list in evidence-files.json")
    found = {}
    pairs = {"Av": set(), "Bv": set()}
    for row in spec:
        dest = row["path"]
        parts = PurePosixPath(dest).parts
        if dest in found or dest != "/".join(parts) or "\\" in dest:
            raise ValueError(f"Invalid or duplicate destination: {dest!r}")
        if len(parts) == 3 and parts[0] == "raw" and parts[1] in LABELS and parts[2] in RAW_FILES:
            pass
        elif (len(parts) == 3 and parts[0] == "visual" and parts[1] in pairs and
              re.fullmatch(r"[\w.-]{1,125}\.png", parts[2], re.IGNORECASE)):
            pairs[parts[1]].add(parts[2])
        elif dest not in {"report.md", "comparison.json"}:
            raise ValueError(f"Unrecognized evidence path: {dest!r}")
        source = Path(row["source"])
        if not source.is_absolute():
            raise ValueError(f"Expected absolute source for {dest}")
        compress = row.get("gzip", dest.endswith((".csv", ".tsv", ".jfr")))
        if not isinstance(compress, bool) or (compress and not dest.startswith("raw/")):
            raise ValueError(f"Invalid gzip selection for {dest}")
        found[dest] = (source, compress)
    required = {"report.md", "comparison.json"}
    for label in LABELS:
        required.update(f"raw/{label}/{f}" for f in ("whole-frame.jfr", "whole-frame.csv"))
    if missing := required - found.keys():
        raise ValueError(f"Missing evidence: {sorted(missing)}")
    if not pairs["Av"] or pairs["Av"] != pairs["Bv"]:
        raise ValueError("Paired visual evidence required for both Av and Bv")
    if len({s.casefold() for s in found}) != len(found):
        raise ValueError("Windows evidence path collision")
    return found


def dump(path, data):
    path.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def checksum(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def archive_one(source, path, compress, staging, part_bytes):
    name = path + (".gz" if compress else "")
    working = staging / name
    working.parent.mkdir(parents=True, exist_ok=True)
    digest = hashlib.sha256()
    size = 0
    with source.open("rb") as reader, working.open("xb") as sink:
        header = reader.read(8)
        if not header or (path.endswith(".jfr") and not header.startswith(b"FLR\x00")) or (
                path.endswith(".png") and header != b"\x89PNG\r\n\x1a\n"):
            raise ValueError(f"Missing, empty or unexpected evidence format: {path}")
        reader.seek(0)
        writer = gzip.GzipFile(filename="", mode="wb", fileobj=sink, compresslevel=6, mtime=0) if compress else sink
        try:
            while block := reader.read(CHUNK):
                size += len(block)
                digest.update(block)
                writer.write(block)
        finally:
            if compress:
                writer.close()
    raw = {"path": path, "bytes": size, "sha256": digest.hexdigest(), "gzip": compress}
    stored_size = working.stat().st_size
    if not path.startswith("raw/") and stored_size >= 100*CHUNK:
        raise ValueError(f"Standalone result exceeds GitHub's file limit: {path}")
    if not path.startswith("raw/") or stored_size <= part_bytes:
        stored = [working]
    else:
        stored = []
        with working.open("rb") as reader:
            while block := reader.read(part_bytes):
                part = working.with_name(working.name + f".part{len(stored)+1:04}")
                part.write_bytes(block)
                stored.append(part)
        working.unlink()
    raw["stored"] = [{"path": p.relative_to(staging).as_posix(), "bytes": p.stat().st_size,
                      "sha256": checksum(p)} for p in stored]
    return raw


def stage(root, part_bytes):
    src = root / "evidence-files.json"
    spec_hash = checksum(src)
    entries = validate(json.loads(src.read_text(encoding="utf-8-sig")))
    final = root / "publish-r9"
    if not final.exists():
        with tempfile.TemporaryDirectory(dir=root, prefix="stage-r9-") as temp:
            new = Path(temp) / "publish-r9"
            new.mkdir()
            artifacts = new / "files"
            records = [archive_one(source, dest, gz, artifacts, part_bytes)
                       for dest, (source, gz) in sorted(entries.items())]
            identity = [[r["path"], r["bytes"], r["sha256"]] for r in records]
            batch = hashlib.sha256(json.dumps(identity, ensure_ascii=False, separators=(",", ":")).encode()).hexdigest()[:20]
            dump(artifacts/"manifest.json", {"format": 1, "batch": batch, "files": records})
            dump(new/"local.json", {"evidenceFilesSha256": spec_hash, "manifestSha256": checksum(artifacts/"manifest.json")})
            new.rename(final)
    files = final / "files"
    info = json.loads((final/"local.json").read_text(encoding="utf-8"))
    if spec_hash != info["evidenceFilesSha256"] or checksum(files/"manifest.json") != info["manifestSha256"]:
        raise ValueError("Publication inputs or staged manifest changed. Original proof retained.")
    manifest = json.loads((files/"manifest.json").read_text(encoding="utf-8"))
    expected = {record["path"]: record["sha256"] for r in manifest["files"] for record in r["stored"]}
    for name, sha in expected.items():
        if checksum(files/name) != sha:
            raise ValueError(f"Damaged staged evidence: {name}")
    return final, manifest["batch"], sorted([*expected, "manifest.json"])


def git(repo, *args, input_bytes=None, check=True):
    env = dict(os.environ, GIT_TERMINAL_PROMPT="0", GCM_INTERACTIVE="never")
    # The launcher may itself have been invoked from a git hook or a worktree.
    for key in ("GIT_DIR", "GIT_WORK_TREE", "GIT_INDEX_FILE", "GIT_OBJECT_DIRECTORY",
                "GIT_ALTERNATE_OBJECT_DIRECTORIES", "GIT_COMMON_DIR"):
        env.pop(key, None)
    command = ["git", "-c", "core.hooksPath=" + str(repo.parent/"empty-hooks"),
               "-c", "gc.auto=0", "--git-dir=" + str(repo), *args]
    r = subprocess.run(command, input=input_bytes, capture_output=True, env=env)
    if check and r.returncode:
        raise RuntimeError(r.stderr.decode("utf8", errors="replace").strip() or f"git {args[0]} failed")
    return r.stdout.decode("utf8").strip()


def publish(root, remote=REMOTE, part_bytes=PART_BYTES):
    root = root.resolve(strict=True)
    staged, batch, files = stage(root, part_bytes)
    branch = "verify/terrain-waits-r9-flight-" + batch
    ref = "refs/heads/" + branch
    prefix = "docs/ai/evidence/terrain-waits-r9-realgame-" + batch
    repo = staged / "git"
    git(repo, "init", "--bare")
    def fetch(source, target):
        git(repo, "fetch", "--no-tags", "--depth=1", "--filter=blob:none", remote, f"{source}:{target}")
    def tip():
        row = git(repo, "ls-remote", "--heads", remote, ref)
        return row.split()[0] if row else None
    head = git(repo, "rev-parse", "--verify", "--quiet", "refs/local/flight", check=False)
    if not head:
        fetch("refs/heads/"+BASE, "refs/local/base")
        base = git(repo, "rev-parse", "refs/local/base")
        git(repo, "read-tree", base)
        if git(repo, "ls-tree", base, "--", prefix):
            raise ValueError("Batch directory already exists on the base branch")
        rows = []
        for f in files:
            blob = git(repo, "hash-object", "-w", "--no-filters", "--", str(staged/"files"/f))
            rows.append(f"100644 {blob}\t{prefix}/{f}".encode("utf-8") + b"\0")
        git(repo, "update-index", "-z", "--index-info", input_bytes=b"".join(rows))
        tree = git(repo, "write-tree")
        head = git(repo, "-c", "user.name=R9 flight bench", "-c", "user.email=bench@localhost",
                   "commit-tree", tree, "-p", base, "-m", f"test: record R9 Windows flight evidence {batch}")
        git(repo, "update-ref", "refs/local/flight", head)
    remote_head = tip()
    if not remote_head:
        # An explicitly empty lease permits branch creation only, including a racing publisher.
        try:
            git(repo, "push", "--force-with-lease="+ref+":", remote, head+":"+ref)
        except RuntimeError:
            if not tip():
                raise
        remote_head = tip()
    if remote_head != head:
        if not remote_head:
            raise RuntimeError("No remote evidence branch after push")
        fetch(ref, "refs/local/remote-proof")
        existing = git(repo, "rev-parse", f"{remote_head}:{prefix}")
        local = git(repo, "rev-parse", f"{head}:{prefix}")
        if existing != local:
            raise RuntimeError("Existing remote evidence differs; no changes pushed to that branch.")
    if tip() != remote_head:
        raise RuntimeError("Remote changed during verification; rerun publication.")
    link = f"https://github.com/{REPO}/blob/{remote_head}/{prefix}/report.md"
    receipt = {"branch": branch, "commit": remote_head, "batch": batch, "report": link}
    dump(root/"publication.json", receipt)
    print(link)
    return receipt


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("resultroot", type=Path)
    args = parser.parse_args()
    try:
        publish(args.resultroot)
    except (ValueError, KeyError, OSError, RuntimeError) as exc:
        print(f"Publication incomplete: {exc}", file=sys.stderr)
        print("Correct the reported issue and rerun this command. The flight results are retained.", file=sys.stderr)
        sys.exit(1)
