"""Verify evidence captured by the V6 controlled shipyard fixture; visual acceptance is separate."""
from pathlib import Path
import hashlib
import json
import re
import sys
from PIL import Image

def archive(directory, sha):
    root = Path(directory).resolve()
    receipt = json.loads((root / "receipt.json").read_text(encoding="utf-8"))
    assert receipt["task_id"] == root.name and receipt["ok"] and not receipt["deployed"], receipt
    assert receipt["jar_sha256"].lower() == sha.lower(), "unexpected candidate"
    notes = (root / "checks.txt").read_text(encoding="utf-8")
    assert "CAPTURE_OK" in notes and "FAIL" not in notes and "REVIEW_REQUIRED" not in notes
    wing, mount = (int(re.search(pattern, notes)[1]) for pattern in
                   (r"built VS=\d+ dynamic=(\d+)", r"parked Create=(\d+)"))
    assert wing != mount
    assert "CREATE tick=132 present=true" in notes, "wingman did not survive the idle missile timeout"
    assert "LEAVE " not in notes and "dynamic=false" not in notes, "stationary structure discarded"
    photos = re.findall(r"^PHOTO (\S+) (.*)$",notes,re.M)
    shots = {}
    for label, detail in photos:
        assert "gl=0 " in detail and "SAVED "+label in notes, (label,detail)
        f = root / "screenshots" / (label+".png")
        with Image.open(f) as im:
            im.load()
            assert im.width>=640 and im.height>=360 and im.getcolors(16) is None
        print(label, im.size, hashlib.sha256(f.read_bytes()).hexdigest()[:12], re.findall(r"\[(\S+) id=",detail))
        stage = int(label[:2])
        assert stage not in shots
        shots[stage] = detail
        if stage in (10,13):
            assert "count=0" in detail
        else:
            entities = [int(i) & 0xffffffff for i in re.findall(r"\[create id=(-?\d+) gpu=true",detail)]
            assert sorted(entities)==sorted((wing,mount)), (label,detail)
            assert re.search(r"\[vs id=[^\]]*gpu=true",detail), (label,detail)
    return notes, shots

if not __debug__:
    sys.exit("Run without -O to keep evidence checks enabled")
notes, photos = archive(sys.argv[1], sys.argv[2])
assert "HIT T72 flags=" in notes and "PROMOTE vs=" in notes and "hit id=" in notes
assert "RESTORED holes=" in notes and "DEMOTE preserved=" in notes
promoted = re.search(r"PROMOTE vs=(\d+)", notes)[1]
assert f"COLD_OK ship={promoted} " in notes and f"RELOAD_OK ship={promoted} " in notes
assert re.search(r"NATIVE queuedWing=true queuedMount=\w+ localWing=true localMount=true", notes)
assert sorted(photos)==list(range(1,12))
for stage, detail in photos.items():
    label = str(stage)
    if stage==3:
        assert f"[vs id={promoted} gpu=true" in detail and "[T72 id=" not in detail, (label,detail)
    elif stage>=4:
        assert f"[vs id={promoted} " not in detail, "retired VS still visible"
    if stage==9:
        assert "section=BlockPos" in detail, "VS not compiled"
    if stage in (1,2,4,7,8):
        for kind in ("T72","ground"):
            assert re.search(r"\["+kind+r" id=[^\]]*gpu=true",detail), (label,detail)
    if stage in (2,4):
        assert re.search(r"\[T72 id=[^\]]*lost="+str(2 if stage==2 else 3)+r" [^\]]*own=true",detail), (label,detail)
    if stage in (6,10):
        assert "[T72 id=" not in detail and "[ground id=" not in detail
print("OK pool + 11 scenes + GL + packets + impact + VS roundtrip. Inspect pixels independently.")
handoff = "NATIVE queuedWing=true queuedMount=true localWing=true localMount=true"
if handoff not in notes:
    print("Main shot lacks simultaneous handoff. Separate rail control required.")
if len(sys.argv)>3:
    low, controls = archive(sys.argv[3],sys.argv[2])
    assert sorted(controls)==[1,6,7,12,13,14,15]
    assert "d=2499 " in low and "d=2501 " in low
    assert all("count=3 " in controls[i] for i in [1,6,7,12])
    for camera in ("14-cart", "15-passenger"):
        samples = [line for line in low.splitlines()
                   if line.startswith("NATIVE ") and f"stage={camera} " in line]
        assert [int(re.search(r"frames=(\d+)", line)[1]) for line in samples] == list(range(6,37,6))
        assert all(handoff in line and "aboard=true init=true alive=true payload=true" in line
                   for line in samples), ("incomplete native handoff on rail", camera)
    print("OK rail handoff and 2499/2501 boundary. Check cloud cover and silhouettes manually.")
else:
    assert handoff in notes, "native handoff not demonstrated"
