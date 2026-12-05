"""Exercise evidence archiving and retry against local Git fixtures, no network."""
import contextlib
import gzip
import io
import json
from pathlib import Path
import subprocess
import tempfile
from publish_results import BASE, LABELS, publish, validate


def cli(*args, cwd=None):
    return subprocess.check_output(["git", *map(str, args)], cwd=cwd, stderr=subprocess.STDOUT).decode().strip()


def setup_remote(folder):
    remote = folder/"remote.git"
    cli("init", "--bare", remote)
    cli("--git-dir="+str(remote), "config", "uploadpack.allowFilter", "true")
    cli("init", "-b", BASE, folder/"original")
    work = folder/"original"
    (work/"untouched").write_text("baseline\n")
    cli("add", ".", cwd=work)
    cli("-c", "user.name=fixture", "-c", "user.email=fixture@localhost", "commit", "-m", "initial", cwd=work)
    cli("push", str(remote), "HEAD:refs/heads/"+BASE, cwd=work)
    return remote, cli("rev-parse", "HEAD", cwd=work)


def check(folder):
    root = folder/"batch"
    root.mkdir()
    remote, baseline = setup_remote(folder)
    paths = ["report.md", "comparison.json", "visual/Av/high.png", "visual/Bv/high.png"]
    paths += [f"raw/{label}/{name}" for label in sorted(LABELS) for name in ("whole-frame.jfr","whole-frame.csv")]
    manifest = []
    for name in paths:
        src = root/name
        src.parent.mkdir(exist_ok=True, parents=True)
        data = name.encode()+bytes(range(237))
        if name.endswith(".jfr"): data = b"FLR\0"+data
        if name.endswith(".png"): data = b"\x89PNG\r\n\x1a\n"+data[:10]
        src.write_bytes(data)
        manifest.append({"source":str(src),"path":name})
    for bad in ([*manifest, {"source":str(root/"secret"),"path":"raw/A1/launcher.json"}],
                [r for r in manifest if r["path"] != "visual/Av/high.png"],
                [dict(r, path="visual/Av/different.png") if r["path"] == "visual/Av/high.png" else r for r in manifest],
                [*manifest, manifest[0]]):
        try: validate(bad)
        except ValueError: pass
        else: raise AssertionError("Unexpected manifest accepted")
    (root/"evidence-files.json").write_text(json.dumps(manifest))
    # First attempt encounters an offline local destination after preparing evidence.
    try: publish(root, remote=(folder/"absent.git").as_uri(), part_bytes=120)
    except RuntimeError: pass
    else: raise AssertionError("Nonexistent test remote accepted")
    all_raw = {r["path"]:Path(r["source"]).read_bytes() for r in manifest}
    # Prove retries only use prepared bytes, without touching the six flight outputs.
    for r in manifest: Path(r["source"]).unlink()
    result = publish(root, remote=remote.as_uri(), part_bytes=120)
    assert cli("--git-dir="+str(remote), "rev-parse", "refs/heads/"+BASE) == baseline
    assert cli("status", "--porcelain", cwd=folder/"original") == ""
    assert cli("--git-dir="+str(remote), "rev-parse", "refs/heads/"+result["branch"]) == result["commit"]
    assert json.loads((root/"publication.json").read_text()) == result
    prefix = "docs/ai/evidence/terrain-waits-r9-realgame-"+result["batch"]
    index = json.loads(cli("--git-dir="+str(remote), "show", f"{result['commit']}:{prefix}/manifest.json"))
    def blob(name):
        return subprocess.check_output(["git","--git-dir="+str(remote),"show",f"{result['commit']}:{prefix}/{name}"])
    assert blob("report.md") == all_raw["report.md"]
    for entry in index["files"]:
        proof = b"".join(blob(part["path"]) for part in entry["stored"])
        if entry["gzip"]: proof = gzip.decompress(proof)
        assert proof == all_raw[entry["path"]]
    assert any(len(x["stored"])>1 for x in index["files"])
    assert publish(root, remote=remote.as_uri(), part_bytes=120) == result
    # Pre-existing different result branch may never be overwritten.
    branch = "refs/heads/"+result["branch"]
    cli("--git-dir="+str(remote), "update-ref", branch, baseline)
    try: publish(root, remote=remote.as_uri(), part_bytes=120)
    except RuntimeError: pass
    else: raise AssertionError("Existing branch with different content accepted")
    assert cli("--git-dir="+str(remote), "rev-parse", branch) == baseline


if __name__ == "__main__":
    with tempfile.TemporaryDirectory() as temp, contextlib.redirect_stdout(io.StringIO()):
        check(Path(temp))
    print("PASS local Git: six flights + photos archived, raw bytes recovered after split/gzip, offline retry, idempotent push, wrong branch protected, originals untouched.")
