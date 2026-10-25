"""Verify these exact dependency archives, not Minecraft behavior. Stdlib only."""
import hashlib
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[5]
BASE = ROOT / "docs/ai/reference/decompiled"
EXPECTED = {"taov-0.7.21": (2273, 1844), "controlcraft-2.25.6": (1176, 807)}


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def verify(name, counts):
    base = BASE / name
    manifest = json.loads((base / "manifest.json").read_text(encoding="utf-8"))
    files = manifest["files"]
    expected_paths = {entry["path"] for entry in files}
    actual_paths = {p.relative_to(base).as_posix() for p in base.rglob("*") if p.is_file()
                    and p.name not in {"manifest.json", "SHA256SUMS"}}
    assert len(expected_paths) == len(files), f"{name}: duplicate manifest path"
    assert expected_paths == actual_paths, f"{name}: file set changed"
    for entry in files:
        path = base / entry["path"]
        assert path.is_relative_to(base) and ".." not in Path(entry["path"]).parts
        assert path.stat().st_size == entry["bytes"], str(path)
        assert digest(path) == entry["sha256"], str(path)
    sums = "".join(f'{entry["sha256"]}  {entry["path"]}\n' for entry in files)
    assert (base / "SHA256SUMS").read_text(encoding="utf-8") == sums
    inventory = json.loads((base / "jar-inventory.json").read_text(encoding="utf-8"))
    classes = {entry["path"] for entry in inventory if entry["path"].endswith(".class")}
    java = {p.relative_to(base / "src").as_posix() for p in (base / "src").rglob("*.java")}
    coverage = json.loads((base / "coverage.json").read_text(encoding="utf-8"))
    assert len(classes) == counts[0] and len(java) == counts[1]
    assert set(coverage["classToJava"]) == classes
    assert set(coverage["classToJava"].values()) == java
    for source in java:
        text = (base / "src" / source).read_text(encoding="utf-8")
        assert "$VF: Couldn't be decompiled" not in text
        assert "$VF: Could not be decompiled" not in text
    print(f"PASS {name}: {len(files)} files hashed; {len(classes)} classes -> {len(java)} Java; full mapped coverage")


if __name__ == "__main__":
    for archive, expected_counts in EXPECTED.items():
        verify(archive, expected_counts)
