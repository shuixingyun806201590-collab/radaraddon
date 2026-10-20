"""Run the production rule schedule. The fighter calls it through DsLearnPilot."""
import subprocess
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
LEARN = ROOT / "src/main/java/com/yourname/radaraddon/deadlystrike/learn"
JAVA = Path(r"C:\Program Files\BellSoft\LibericaJDK-17\bin")
HARNESS = r'''
import com.yourname.radaraddon.deadlystrike.learn.*;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
public class DsScheduleHarness {
  static int n;
  static void check(boolean v, String m) { if (!v) throw new AssertionError(m); n++; }
  public static void main(String[] args) throws Exception {
    DsRuleSchedule schedule = new DsRuleSchedule();
    DsRuleDecision first = schedule.decide(7L, 10L, 1, false, false, true, true, true, true, 300.0);
    check(first.fresh && first.action == DsRuleAction.GUN, "first tick fires");
    check(schedule.taken(7L) == 1, "first tick counts once");
    DsRuleDecision again = schedule.decide(7L, 10L, 1, false, true, true, true, true, true, 10.0);
    check(!again.fresh && again.action == DsRuleAction.GUN, "same tick keeps the stored choice");
    check(schedule.taken(7L) == 1, "replay does not count");
    DsRuleDecision next = schedule.decide(7L, 11L, 1, false, true, true, true, true, true, 10.0);
    check(next.fresh && next.action == DsRuleAction.BREAK_OFF, "next tick can leave");
    check(schedule.taken(7L) == 2, "next tick counts");
    DsRuleDecision replaced = schedule.decide(7L, 11L, 2, false, false, true, true, true, true, 300.0);
    check(replaced.fresh && replaced.action == DsRuleAction.GUN, "new generation replaces the old choice");
    check(schedule.taken(7L) == 3, "generation change counts");
    check(schedule.decide(0L, 11L, 2, false, false, true, true, true, true, 300.0) == null, "missing ship is refused");
    check(schedule.decide(8L, -1L, 1, false, false, true, true, true, true, 300.0) == null, "negative time is refused");
    DsRuleDecision other = schedule.decide(8L, 11L, 1, true, false, true, true, true, true, -5.0);
    check(other.fresh && other.action == DsRuleAction.SWITCH_TARGET, "another ship is separate");
    check(schedule.taken(7L) == 3 && schedule.taken(8L) == 1, "counts stay per ship");
    check(schedule.decide(7L, 11L, 1, true, false, true, true, true, true, 300.0) == null,
        "old generation is rejected in the same tick");
    check(schedule.decide(7L, 12L, 1, true, false, true, true, true, true, 300.0) == null,
        "newer tick cannot revive old generation");
    check(schedule.decide(7L, 10L, 2, true, false, true, true, true, true, 300.0) == null,
        "old tick is rejected");
    check(schedule.decide(7L, 10L, 3, true, false, true, true, true, true, 300.0) == null,
        "newer generation cannot revive old tick");
    DsRuleDecision replay = schedule.decide(7L, 11L, 2, true, false, true, true, true, true, 300.0);
    check(!replay.fresh && replay.action == DsRuleAction.GUN && schedule.taken(7L) == 3,
        "rejected requests leave current choice and count intact");
    check(schedule.decide(9L, 12L, -1, true, false, true, true, true, true, 300.0) == null
        && schedule.taken(9L) == 0, "negative generation creates no state");
    DsRuleDecision zero = schedule.decide(9L, 0L, 0, false, false, true, true, true, true, Double.NaN);
    check(zero.fresh && zero.action == DsRuleAction.CONTINUE, "zero tick and generation are valid");
    check(schedule.decide(9L, 0L, 0, false, false, true, true, true, true, 0.0).action
        == DsRuleAction.CONTINUE, "changed input cannot replace a stored unknown-range choice");
    check(schedule.decide(9L, 1L, 0, false, false, true, true, true, true, 0.0).action
        == DsRuleAction.GUN, "next tick can use newly known range");
    check(schedule.decide(9L, Long.MAX_VALUE, Integer.MAX_VALUE, true, false, true, true, true, true, 0.0).fresh,
        "largest valid coordinates do not overflow");
    check(schedule.decide(9L, Long.MAX_VALUE, 0, true, false, true, true, true, true, 0.0) == null,
        "wrapped generation cannot reset an existing session");
    DsRuleSchedule newSession = new DsRuleSchedule();
    check(newSession.decide(9L, 0L, 0, false, false, true, true, true, true, 0.0).fresh
        && newSession.taken(9L) == 1, "new session does not inherit old world state");

    ExecutorService pool = Executors.newFixedThreadPool(16);
    try {
      DsRuleSchedule concurrent = new DsRuleSchedule();
      for (int round = 0; round < 32; round++) {
        long tick = round;
        CountDownLatch ready = new CountDownLatch(16);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<DsRuleDecision>> futures = new ArrayList<>();
        for (int i = 0; i < 16; i++) {
          boolean lost = i % 2 == 0;
          futures.add(pool.submit(() -> {
            ready.countDown();
            if (!start.await(10, TimeUnit.SECONDS)) throw new AssertionError("start timed out");
            return concurrent.decide(33L, tick, 1, lost, false, true, true, true, true, 300.0);
          }));
        }
        if (!ready.await(10, TimeUnit.SECONDS)) throw new AssertionError("workers timed out");
        start.countDown();
        int fresh = 0;
        DsRuleAction chosen = null;
        for (Future<DsRuleDecision> future : futures) {
          DsRuleDecision d = future.get(10, TimeUnit.SECONDS);
          if (d == null || d.action == null) throw new AssertionError("partial decision observed");
          if (chosen == null) chosen = d.action;
          if (chosen != d.action) throw new AssertionError("mixed actions for the same tuple");
          if (d.fresh) fresh++;
        }
        check(fresh == 1 && concurrent.taken(33L) == round + 1,
            "simultaneous callers receive exactly one fresh decision, round " + round);
      }
    } finally {
      pool.shutdownNow();
    }
    System.out.println("PASS " + n + " ds rule schedule");
  }
}
'''


def main():
    work = Path(tempfile.mkdtemp(prefix="ds-sched-"))
    java = work / "DsScheduleHarness.java"
    java.write_text(HARNESS, encoding="utf-8")
    files = [LEARN / name for name in ("DsRuleAction.java", "DsRuleBaseline.java", "DsRuleDecision.java", "DsRuleSchedule.java")]
    subprocess.run([str(JAVA / "javac.exe"), "-encoding", "UTF-8", "-d", str(work), str(java), *map(str, files)], check=True)
    subprocess.run([str(JAVA / "java.exe"), "-cp", str(work), "DsScheduleHarness"], check=True)


if __name__ == "__main__":
    main()
