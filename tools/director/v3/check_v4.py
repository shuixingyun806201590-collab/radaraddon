"""Regression checks on approved shots. Never edit the source footage or evidence."""
from pathlib import Path
import json
import sys
import tempfile

from cut_v4 import edit, validate, coverage
from mix_v4 import schedule, preflight, digest
from release import require


def refuses(fn, reason):
    try:
        fn()
    except ValueError as exc:
        require(reason in str(exc), str(exc))
        return
    raise AssertionError("Expected rejection for " + reason)


def check(path):
    with tempfile.TemporaryDirectory() as tmp:
        edit(Path(tmp))
        expected = json.loads((Path(tmp) / "director_plan.json").read_text(encoding="utf8"))
    actual = json.loads((path / "director_plan.json").read_text(encoding="utf8"))
    require(expected['cuts'] == actual['cuts'], "Trims differ from witnessed footage")
    _, shots, _, _ = preflight(actual)
    grid = json.loads((path / "beats.json").read_text(encoding="utf8"))
    cuts = [dict(row) for row in actual["cuts"]]
    cuts[0]["frames"] += 1
    cuts[1]["frames"] -= 1
    refuses(lambda: schedule(cuts, grid), "Off-grid")
    print("PASS rejected one-frame cut drift")
    scenes = {}
    for shot in shots:
        if not shot["eventTicks"]:
            continue
        tag = Path(shot["dir"]).parents[6].parent.name.removeprefix("run-promov3")
        if tag not in scenes:
            scenes[tag] = validate(tag)
        def check_trim(first, count):
            return coverage(shot["camId"], scenes[tag], shot, first, count)
        require(check_trim(shot["first"], shot["count"]) == shot["eventTicks"], "Mismatched events")
        refuses(lambda: check_trim(0, 1), "misses its action")
        print("PASS", shot["camId"], shot["eventTicks"], "and rejected trim without event")
    report = json.loads((path / "review_v4.json").read_text(encoding="utf8"))
    require(digest(path / report["file"]) == report["sha256"], "Master file changed")
    require(len(report["cuts"]) == len(shots), "Incomplete cut report")
    for original, rendered in zip(shots, report["cuts"]):
        require(all(rendered[k] == v for k,v in original.items()), "Mismatched rendered segment")
    print("PASS approved trims and decoded master match")


if __name__ == "__main__":
    check(Path(sys.argv[1]).resolve())
