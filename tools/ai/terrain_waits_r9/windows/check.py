"""Check the R8 launcher integration without opening a game. Supply R8 setup/shared as the argument."""
from pathlib import Path
import shutil
import sys
import tempfile

import flight


def rejects(fn):
    try:
        fn()
    except ValueError:
        return
    raise AssertionError("An invalid arm was accepted")


def test(src):
    with tempfile.TemporaryDirectory() as tmp:
        bench = Path(tmp) / "R8 route"
        bench.mkdir()
        launcher = bench / "dh-ab-1205/launch.py"
        launcher.parent.mkdir()
        shutil.copyfile(src/"launch.py",launcher)
        worker = bench/"route_run_dh_ab.py"
        shutil.copyfile(src/worker.name,worker)
        clean = flight.source(worker,flight.WORKER)
        for label,agent,mode in (("A","r9-ap2-agent.jar","observe"),("B","r9-ap2-agent.jar","reuse"),("DH",None,"reuse")):
            (entry,launch), (runner,modified) = flight.make_scripts(bench,agent,mode)
            assert runner.name in launch and worker.name not in launch and entry.parent == launcher.parent
            if agent:
                assert modified.count("-javaagent:") == 1
                only = modified.split("    jvm.append('-javaagent:",1)[1].split("    (run/'jvm.txt')",1)[0]
                assert modified.index("-javaagent:") > modified.index("'-version'")
                assert f"r9-ap2-agent.jar={mode}" in only
                assert modified.index("-javaagent:") < modified.index("argv=[cfg['java'],*flags")
                assert flight.receipt(f"[R9-AP2] mode={mode} shapeMask=31/31 matched=3 complete={0 if label=='A' else 3} freshlyAllocated={0 if label=='A' else 1} reused={0 if label=='A' else 2} reentrantFallback=0 exceptional=0", mode)
            else:
                assert modified == clean
        receipt = "[R9-AP2] mode=reuse shapeMask=31/31 matched=20 complete=20 freshlyAllocated=1 reused=19 reentrantFallback=0 exceptional=0"
        for bad in ("",receipt.replace("31/31","15/31"),receipt.replace("reused=19","reused=0"),
                    receipt.replace("exceptional=0","exceptional=1"),receipt.replace("mode=reuse","mode=observe")):
            rejects(lambda: flight.receipt(bad,"reuse"))
        worker.write_text(clean+"# drift\n")
        rejects(lambda:flight.make_scripts(bench,None,"observe"))
        case = bench/"coverage.csv"
        header="phase,frontMissing3,landingMissing3,nano,stopped,full13Missing,border14PaddingMissing\n"
        early="".join(f"{p},2,-1,0,0,-1,-1\n{p},0,1,1,0,-1,-1\n" for p in ("high1","high2","approach"))
        def replay(lines):
            case.write_text(header+early+lines)
            return flight.terrain_counts(case)
        good="landing,0,1,100,1,-1,-1\nlanding,0,1,200,1,0,2\nlanding,0,1,300,1,-1,-1\n"
        observed=replay(good)
        sample=observed["phases"]["high1"]
        gate=observed["landingRecovery"]
        assert gate["full13Missing"]["firstCompleteAfterStableSeconds"] == 1e-7
        assert gate["full13Missing"]["lastValidLandingGap"] == 0
        assert gate["border14PaddingMissing"]["status"] == "neverCompleteDuringCapture"
        assert replay("landing,0,1,1,0,0,0\n")["landingRecovery"]["full13Missing"]["status"]=="noStableTouchdown"
        assert replay("landing,0,1,1,1,-1,0\n")["landingRecovery"]["full13Missing"]["status"]=="noValidSampleAfterTouchdown"
        assert replay(good+"landing,0,1,400,1,3,1\n")["landingRecovery"]["full13Missing"]["status"]=="missingAgainAtEnd"
        assert sample["frontMissing3"] == dict(sampleTicks=2,ticksWithMissing=1,missingSum=2,peak=2)
        assert sample["landingMissing3"]["sampleTicks"] == 1
    print("PASS R8 original scripts; both AP2 launch modes; DH-only worker byte-equivalent; drift, mode, missing receipt, zero reuse, exceptions; terrain coverage.")


if __name__ == "__main__":
    test(Path(sys.argv[1]))
