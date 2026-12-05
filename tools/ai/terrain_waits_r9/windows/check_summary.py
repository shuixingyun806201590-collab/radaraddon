"""Check the timed/visual handoff and the evidence list without starting the game."""
import json
from pathlib import Path
from tempfile import TemporaryDirectory

import publish_results
import summarize


def dump(path, value):
    path.write_text(json.dumps(value), encoding="utf8")


def verify(root):
    (root / "flight").mkdir()
    visual = root / "visual"
    visual.mkdir()
    peers = {"hse-bench-probe.jar": "timing-probe", "other.jar": "fixed"}
    gap = {"firstCompleteAfterStableSeconds": 7.0, "lastGapAfterStable": 0}
    for i,label in enumerate(summarize.LABELS):
        run = root / label
        run.mkdir()
        for filename in summarize.RAW:
            (run / filename).write_text("fixture\n")
        (run / "session.txt").write_text("result=END\n")
        (run / "whole-frame.csv").write_text("row,phase,marker,nano\n1,3,runBegin,0\n2,3,runBegin,15000000\n3,7,runBegin,30000000\n4,7,runBegin,52000000\n")
        frame = {"low": 36.2+i, "frames": 2000+i, "maxMs": 60, "over50": 1}
        waits = {"longFrames":[{"renderWaits":[{"stack":"flywheel.await"}],"allocationStalls":[]}],
                 "measuredRenderWaitMs":29, "measuredZAllocationStallThreadMs":0}
        dump(root / "flight" / f"{label}.json", {"run": str(run), "flight": frame,
             "terrain":{"landingRecovery":{"full13Missing": gap}}, "waits":waits,
             "ap2":None, "peers":peers, "dhSha256":label[0]})
    arms = {arm: {"dhSha256":arm,"peers":dict(peers, **{"hse-bench-probe.jar":"visual-probe"})} for arm in "AB"}
    pair = {"name":"high.png","positionDeltaBlocks":0.75,"yawDeltaDegrees":1.0,"pitchDeltaDegrees":0.5,
            "comparableDimensions":True}
    for arm in "AB":
        dest = visual / (arm+".png")
        dest.write_bytes(b"\x89PNG\r\n\x1a\nfixture")
        pair["relative"+arm] = dest.name
    manifest = {"capturesComplete":True,"pairs":[pair],"glErrors":[],"arms":arms}
    dump(visual/"manifest.json", manifest)
    summarize.main(root)
    report = (root/"report.md").read_text(encoding="utf8")
    assert "[B](visual/Bv/high.png)" in report
    res = json.loads((root / "comparison.json").read_text(encoding="utf8"))
    assert res["pixelReview"]=="pending" and len(res["runs"])==6
    assert res["runs"]["A1"]["acceleration"]["frames"]==2
    assert res["runs"]["B2"]["longFramesWithFlywheelRenderWait"]==1
    publish_results.validate(json.loads((root/"evidence-files.json").read_text(encoding="utf8")))
    arms["B"]["dhSha256"] = "A"
    dump(visual/"manifest.json", manifest)
    try:
        summarize.main(root)
    except ValueError as err:
        assert "Visual and timed" in str(err)
    else:
        raise AssertionError("Cross-arm identity mismatch accepted")


if __name__ == "__main__":
    with TemporaryDirectory() as temp:
        verify(Path(temp))
    print("Six-arm evidence handoff, phase boundaries, paired camera links and identity checks passed.")
