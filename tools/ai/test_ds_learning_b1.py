"""B1 fighter nose-gun gate. The hook is what FighterAirPilot calls."""
import subprocess
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
LEARN = ROOT / "src/main/java/com/yourname/radaraddon/deadlystrike/learn"
PILOT = ROOT / "src/main/java/com/yourname/radaraddon/ai/FighterAirPilot.java"
JAVA = Path(r"C:\Program Files\BellSoft\LibericaJDK-17\bin")
HARNESS = r'''
import com.yourname.radaraddon.deadlystrike.learn.*;
public class DsB1Harness {
  static int n;
  static void check(boolean v, String m) { if (!v) throw new AssertionError(m); n++; }
  public static void main(String[] args) throws Exception {
    DsLearnPilot.closeAll();
    int[] calls = new int[1];
    Object world = new Object();
    DsLearnPilot.open(world);
    DsLearnLease lease = DsLearnPilot.attach(world, 7L, 10L);
    int shot = DsLearnPilot.nose(lease, 10L, false, false, true, true, true, 100.0, 1.0, () -> { calls[0]++; return 2; });
    check(shot == 2 && calls[0] == 1, "fresh gun launches once");
    int replay = DsLearnPilot.nose(lease, 10L, false, false, true, true, true, 100.0, 1.0, () -> { calls[0]++; return 2; });
    check(replay < 0 && calls[0] == 1, "same tick does not launch again");
    int stale = DsLearnPilot.nose(lease, 9L, false, false, true, true, true, 100.0, 1.0, () -> { calls[0]++; return 2; });
    check(stale < 0 && calls[0] == 1, "old time does not launch");
    int lost = DsLearnPilot.nose(lease, 11L, true, false, true, true, true, 100.0, 1.0, () -> { calls[0]++; return 2; });
    check(lost < 0 && calls[0] == 1, "lost target does not fire");
    int badRange = DsLearnPilot.nose(lease, 12L, false, false, true, true, true, -1.0, 1.0, () -> { calls[0]++; return 2; });
    check(badRange < 0 && calls[0] == 1, "unknown range does not fire");
    int far = DsLearnPilot.nose(lease, 13L, false, false, true, true, true, 400.1, 1.0, () -> { calls[0]++; return 2; });
    check(far < 0 && calls[0] == 1, "past 400 does not fire");
    int edge = DsLearnPilot.nose(lease, 14L, false, false, true, true, true, 400.0, 1.0, () -> { calls[0]++; return 1; });
    check(edge == 1 && calls[0] == 2, "400 still fires");
    int dry = DsLearnPilot.nose(lease, 15L, false, false, true, true, false, 100.0, 1.0, () -> { calls[0]++; return 2; });
    check(dry < 0 && calls[0] == 2, "no ammo does not invent a gun");
    int lead = DsLearnPilot.nose(lease, 16L, false, false, true, true, true, 100.0, 1.1, () -> { calls[0]++; return 2; });
    check(lead < 0 && calls[0] == 2, "long lead is refused");
    int afterLead = DsLearnPilot.nose(lease, 16L, false, false, true, true, true, 100.0, 1.0, () -> { calls[0]++; return 3; });
    check(afterLead == 3 && calls[0] == 3, "a refused lead does not consume the tick");
    int empty = DsLearnPilot.nose(lease, 17L, false, false, true, true, true, 100.0, 1.0, () -> { calls[0]++; return 0; });
    check(empty == 0 && calls[0] == 4, "launcher ran and spawned nothing");
    DsLearnPilot.retire(lease, 18L);
    int retired = DsLearnPilot.nose(lease, 18L, false, false, true, true, true, 100.0, 1.0, () -> { calls[0]++; return 2; });
    check(retired < 0 && calls[0] == 4, "unload does not fire again this tick");
    int later = DsLearnPilot.nose(lease, 19L, false, false, true, true, true, 100.0, 1.0, () -> { calls[0]++; return 2; });
    check(later < 0 && calls[0] == 4, "old pilot remains revoked on later ticks");
    lease = DsLearnPilot.attach(world, 7L, 19L);
    check(lease != null, "explicit new pilot may reattach next tick");
    int attached = DsLearnPilot.nose(lease, 19L, false, false, true, true, true, 100.0, 1.0, () -> { calls[0]++; return 2; });
    check(attached == 2 && calls[0] == 5, "new lease fires");
    DsLearnPilot.close(world);
    check(DsLearnPilot.attach(world, 7L, 20L) == null, "shot cannot create closed world");
    int reborn = DsLearnPilot.nose(lease, 20L, false, false, true, true, true, 100.0, 1.0, () -> { calls[0]++; return 2; });
    check(reborn < 0 && calls[0] == 5, "closed session cannot fire");
    DsLearnPilot.open(world);
    check(DsLearnPilot.nose(lease, 20L, false, false, true, true, true, 100, 1, () -> 1) < 0, "reopening does not revive old lease");
    lease = DsLearnPilot.attach(world, 7L, 20L);
    check(DsLearnPilot.nose(lease, 20L, false, false, true, true, true, 100, 1, () -> { calls[0]++; return 2; }) == 2, "explicit fresh session can fire");
    int extra = 0;
    Object cap = new Object();
    DsLearnPilot.open(cap);
    DsLearnLease[] fleet = new DsLearnLease[64];
    for (int ship = 1; ship <= 64; ship++) {
      fleet[ship-1] = DsLearnPilot.attach(cap, ship, 1L);
      int got = DsLearnPilot.nose(fleet[ship-1], 1L, false, false, true, true, true, 100.0, 1.0, () -> 1);
      if (got == 1) extra++;
    }
    int overflow = DsLearnPilot.nose(DsLearnPilot.attach(cap, 65L, 1L), 1L, false, false, true, true, true, 100.0, 1.0, () -> { calls[0]++; return 1; });
    check(extra == 64 && overflow < 0 && calls[0] == 6, "the 65th ship is not fired");
    check(!DsLearnMask.gun(true, true, Double.NaN), "mask rejects unknown range");
    check(DsLearnShot.legal(0.0) && DsLearnShot.legal(1.0) && !DsLearnShot.legal(Double.POSITIVE_INFINITY), "lead bound");
    for (DsLearnLease l : fleet) DsLearnPilot.retire(l, 2L);
    check(DsLearnPilot.attach(cap, 1L, 2L) == null, "retired same ship cannot reattach in the same tick");
    check(DsLearnPilot.attach(cap, 65L, 2L) != null, "retire immediately frees active capacity");
    check(DsLearnPilot.attach(cap, 1L, 3L) != null, "old ship may get new owner next tick");
    check(DsLearnPilot.nose(fleet[0], 3L, false, false, true, true, true, 100, 1, () -> 1) < 0, "old owner stays revoked after replacement");
    check(DsLearnPilot.attach(cap, 1L, 3L) == null, "second owner cannot take live ship");
    DsRuleSchedule barrier = new DsRuleSchedule();
    barrier.retire(9L, 20L); barrier.retire(9L, 10L);
    check(barrier.decide(9L, 15L, 1, false, false, true, true, true, true, 100) == null, "older retirement cannot lower barrier");
    Object a = new String("same-dimension"), b = new String("same-dimension");
    DsLearnPilot.open(a); DsLearnPilot.open(b);
    DsLearnLease la = DsLearnPilot.attach(a, 7, 0), lb = DsLearnPilot.attach(b, 7, 0);
    DsLearnPilot.close(a);
    check(DsLearnPilot.nose(lb, 0, false, false, true, true, true, 100, 1, () -> 1) == 1, "equal names do not merge world identities");
    check(DsLearnPilot.nose(la, 0, false, false, true, true, true, 100, 1, () -> 1) < 0, "closed world identity stays dead");
    java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(16);
    try {
      java.util.concurrent.CountDownLatch ready = new java.util.concurrent.CountDownLatch(16);
      java.util.concurrent.CountDownLatch start = new java.util.concurrent.CountDownLatch(1);
      java.util.concurrent.atomic.AtomicInteger launches = new java.util.concurrent.atomic.AtomicInteger();
      java.util.List<java.util.concurrent.Future<Integer>> jobs = new java.util.ArrayList<>();
      for (int i=0; i<16; i++) jobs.add(pool.submit(() -> {
        ready.countDown();
        if (!start.await(10, java.util.concurrent.TimeUnit.SECONDS)) throw new AssertionError("start timeout");
        return DsLearnPilot.nose(lb, 1, false, false, true, true, true, 100, 1, () -> { launches.incrementAndGet(); return 1; });
      }));
      if (!ready.await(10, java.util.concurrent.TimeUnit.SECONDS)) throw new AssertionError("workers timeout");
      start.countDown();
      int fresh=0;
      for (var job:jobs) if(job.get(10, java.util.concurrent.TimeUnit.SECONDS)==1) fresh++;
      check(fresh==1 && launches.get()==1,"concurrent gate callers launch exactly once");
    } finally { pool.shutdownNow(); }
    DsLearnPilot.closeAll();
    check(DsLearnPilot.nose(lb, 1, false, false, true, true, true, 100, 1, () -> 1) < 0, "stop invalidates every world lease");
    System.out.println("PASS " + n + " ds learning b1");
  }
}
'''


def main():
    text = PILOT.read_text(encoding="utf-8")
    # Legacy/V2 composed entries plus the PL-008 ACM entry (tickAcm) all go through the learning adapter.
    if text.count("noseGun.fireLearned(") != 3 or "DsLearnPilot.retire" not in text:
        raise SystemExit("all pilot entries and retirement must use the learning adapter")
    work = Path(tempfile.mkdtemp(prefix="ds-b1-"))
    java = work / "DsB1Harness.java"
    java.write_text(HARNESS, encoding="utf-8")
    files = sorted(LEARN.glob("*.java"))
    subprocess.run([str(JAVA / "javac.exe"), "-encoding", "UTF-8", "-d", str(work), str(java), *map(str, files)], check=True)
    subprocess.run([str(JAVA / "java.exe"), "-cp", str(work), "DsB1Harness"], check=True)


if __name__ == "__main__":
    main()
