#!/usr/bin/env python3
"""Show 158780c / integrate DsAgmLock / eed529e SensorIdlePower failing EW-09 acceptance cases."""
import os
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
JAVA_BIN = Path(os.environ.get("JAVA_HOME", r"C:\Program Files\BellSoft\LibericaJDK-17")) / "bin"
JAVAC = str(JAVA_BIN / "javac.exe") if (JAVA_BIN / "javac.exe").exists() else "javac"
JAVA = str(JAVA_BIN / "java.exe") if (JAVA_BIN / "java.exe").exists() else "java"

from test_ew09_c10 import STUBS, write_stubs  # noqa: E402


def git_show(rev_path: str) -> str:
    r = subprocess.run(
        ["git", "show", rev_path],
        cwd=ROOT,
        capture_output=True,
        text=True,
        encoding="utf-8",
    )
    if r.returncode != 0:
        raise SystemExit(r.stderr or ("git show failed: " + rev_path))
    return r.stdout


def compile_run(work: Path, sources: list[Path], main: str, expect_fail: str) -> str:
    files = write_stubs(work) if any("Sensor" in p.name for p in sources) else []
    files.extend(sources)
    r = subprocess.run([JAVAC, "-encoding", "UTF-8", "-d", str(work), *[str(p) for p in files]], cwd=work, capture_output=True, text=True)
    if r.returncode != 0:
        sys.stderr.write(r.stdout + r.stderr)
        raise SystemExit("javac failed for " + main)
    r = subprocess.run([JAVA, "-cp", str(work), main], cwd=work, capture_output=True, text=True)
    out = (r.stdout or "") + (r.stderr or "")
    if r.returncode == 0:
        raise SystemExit(main + " unexpectedly passed:\n" + out)
    if expect_fail not in out:
        raise SystemExit(main + " failed for the wrong reason:\n" + out)
    return out.strip()


ACC1 = r"""
import com.yourname.radaraddon.deadlystrike.DsAgmLock;
public class OldAcc1 {
  public static void main(String[] a){
    for(int i=0;i<60;i++) DsAgmLock.tick(1,2,0, 0f,0f,45f,3f,75f);
    if(!DsAgmLock.held(1)) throw new AssertionError("acc1 ordinary 0/0 must lock in 60 ticks");
    System.out.println("unexpected lock");
  }
}
"""

ACC2 = r"""
import com.yourname.radaraddon.deadlystrike.DsAgmLock;
public class OldAcc2 {
  public static void main(String[] a){
    for(int i=0;i<400;i++) DsAgmLock.tick(1,2,0, 0f,0f,45f,3f,75f);
    if(DsAgmLock.held(1)) throw new AssertionError("acc2 coated 0/0 must not lock in 400 ticks");
    System.out.println("unexpected freeze");
  }
}
"""

ACC6 = r"""
import com.yourname.radaraddon.block.entity.SearchRadarBlockEntity;
import com.yourname.radaraddon.radar.SensorAiLease;
import com.yourname.radaraddon.radar.SensorIdlePower;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
public class OldAcc6 {
  public static void main(String[] a){
    ServerLevel sl=new ServerLevel();
    BlockPos pos=new BlockPos(8,64,8);
    SearchRadarBlockEntity be=new SearchRadarBlockEntity();
    sl.be=be;
    for(long t=0;t<=12000;t++){
      sl.tick=t;
      SensorAiLease.grant(7, t);
      SensorIdlePower.tickIdle(sl, pos, be, false);
    }
    if(!be.isPowered()) throw new AssertionError("acc6 lease must keep radar on at 12000 ticks");
    System.out.println("unexpected stay-on");
  }
}
"""


def main():
    lock158 = git_show("158780c:src/main/java/com/yourname/radaraddon/deadlystrike/DsAgmLock.java")
    lockInt = git_show("68c31a9:src/main/java/com/yourname/radaraddon/deadlystrike/DsAgmLock.java")
    idleOld = git_show("eed529e:src/main/java/com/yourname/radaraddon/radar/SensorIdlePower.java")
    leaseOld = git_show("eed529e:src/main/java/com/yourname/radaraddon/radar/SensorAiLease.java")

    with tempfile.TemporaryDirectory(prefix="ew09-old1-") as tmp:
        work = Path(tmp)
        src = work / "com/yourname/radaraddon/deadlystrike/DsAgmLock.java"
        src.parent.mkdir(parents=True, exist_ok=True)
        src.write_text(lock158, encoding="utf-8")
        h = work / "OldAcc1.java"
        h.write_text(ACC1, encoding="utf-8")
        out = compile_run(work, [src, h], "OldAcc1", "acc1 ordinary 0/0 must lock in 60 ticks")
        print("OLD FAIL acc1 158780c:\n" + out)

    with tempfile.TemporaryDirectory(prefix="ew09-old2-") as tmp:
        work = Path(tmp)
        src = work / "com/yourname/radaraddon/deadlystrike/DsAgmLock.java"
        src.parent.mkdir(parents=True, exist_ok=True)
        src.write_text(lockInt, encoding="utf-8")
        h = work / "OldAcc2.java"
        h.write_text(ACC2, encoding="utf-8")
        out = compile_run(work, [src, h], "OldAcc2", "acc2 coated 0/0 must not lock in 400 ticks")
        print("OLD FAIL acc2 68c31a9 DsAgmLock:\n" + out)

    with tempfile.TemporaryDirectory(prefix="ew09-old6-") as tmp:
        work = Path(tmp)
        idle = work / "com/yourname/radaraddon/radar/SensorIdlePower.java"
        lease = work / "com/yourname/radaraddon/radar/SensorAiLease.java"
        idle.parent.mkdir(parents=True, exist_ok=True)
        idle.write_text(idleOld, encoding="utf-8")
        lease.write_text(leaseOld, encoding="utf-8")
        h = work / "OldAcc6.java"
        h.write_text(ACC6, encoding="utf-8")
        out = compile_run(work, [idle, lease, h], "OldAcc6", "acc6 lease must keep radar on at 12000 ticks")
        print("OLD FAIL acc6 eed529e SensorIdlePower:\n" + out)

    print("PASS old-code counterexamples (1,2,6)")


if __name__ == "__main__":
    main()
