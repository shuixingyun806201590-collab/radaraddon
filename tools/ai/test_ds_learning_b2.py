"""B2 episode log and training bridge. Existing B0/B1 tests stay in their own files."""
import subprocess
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
LEARN = ROOT / "src/main/java/com/yourname/radaraddon/deadlystrike/learn"
PILOT = ROOT / "src/main/java/com/yourname/radaraddon/ai/FighterAirPilot.java"
GATE = LEARN / "DsLearnPilot.java"
JAVA = Path(r"C:\Program Files\BellSoft\LibericaJDK-17\bin")
HARNESS = r'''
import com.yourname.radaraddon.deadlystrike.learn.*;
import java.nio.file.*;
public class DsB2Harness {
  static int n;
  static void check(boolean v, String m) { if (!v) throw new AssertionError(m); n++; }
  public static void main(String[] args) throws Exception {
    DsLearnPilot.closeAll();
    Object world = new Object();
    DsLearnPilot.open(world);
    DsLearnLease lease = DsLearnPilot.attach(world, 7L, 10L);
    int shot = DsLearnPilot.nose(lease, 10L, false, false, true, true, true, 100.0, 1.0, () -> 2);
    DsLearnEpisode episode = DsLearnTrace.of(lease);
    DsLearnTransition row = episode.row(0);
    check(shot == 2 && row.executed && row.spawned == 2 && row.outcome == DsLearnKind.UNKNOWN, "launch receipt is not a hit");
    check(DsLearnTrace.outcome(row.shotId) == DsLearnKind.UNKNOWN, "first round starts unknown");
    check(DsLearnTrace.outcome(row.shotId + 1) == DsLearnKind.UNKNOWN, "second round starts unknown");
    check(!episode.actor().contains("truth="), "actor export hides truth");
    episode.truth = 9;
    check(episode.critic().contains("truth=9.0") || episode.critic().contains("truth=9"), "critic keeps truth");
    check(!DsLearnTrace.report(row.shotId, 1L, DsLearnKind.HIT, 0, 11L), "zero damage is not a hit");
    check(!DsLearnTrace.report(row.shotId, 2L, DsLearnKind.HIT, Double.NaN, 11L), "unknown damage is not a hit");
    check(DsLearnTrace.report(row.shotId, 3L, DsLearnKind.HIT, 4, 11L), "applied damage can be recorded");
    check(DsLearnTrace.outcome(row.shotId) == DsLearnKind.HIT, "hit stays on the original shot");
    check(!DsLearnTrace.report(row.shotId, 3L, DsLearnKind.KILL, 4, 11L), "duplicate event does not upgrade");
    check(!DsLearnTrace.report(row.shotId, 4L, DsLearnKind.HIT, 4, 11L), "same shot does not farm damage");
    check(episode.damageCredit == DsLearnReward.HIT && episode.kills == 0, "damage is capped once");
    DsLearnPilot.retire(lease, 18L);
    check(episode.unload && episode.kills == 0 && DsLearnTrace.outcome(row.shotId) == DsLearnKind.HIT, "unload does not invent or erase a kill");
    check(!DsLearnTrace.report(row.shotId, 5L, DsLearnKind.KILL, 4, 100L) && episode.late == 1, "late result does not change the sealed shot");
    DsLearnLease again = DsLearnPilot.attach(world, 7L, 19L);
    int second = DsLearnPilot.nose(again, 19L, false, false, true, true, true, 80.0, 0.5, () -> 1);
    DsLearnEpisode next = DsLearnTrace.of(again);
    check(second == 1 && next.id != episode.id && next.generation == 2 && next.rows() == 1, "new sortie does not inherit");
    check(next.row(0).outcome == DsLearnKind.UNKNOWN && episode.rows() == 1, "old shot stays on the old sortie");
    DsLearnTrace.rtb(7L);
    check(next.rtb && next.kills == 0 && next.row(0).outcome == DsLearnKind.UNKNOWN, "return home is not a kill");
    int empty = DsLearnPilot.nose(again, 20L, false, false, true, true, true, 80.0, 0.5, () -> 0);
    check(empty == 0 && next.row(1).outcome == DsLearnKind.EMPTY && next.row(1).shotId == 0L, "empty launcher is not a success");
    DsLearnLease dry = DsLearnPilot.attach(world, 8L, 20L);
    check(DsLearnPilot.nose(dry, 20L, false, false, true, true, true, -1.0, 1.0, () -> 1) < 0, "unknown range still does not fire");
    check(DsLearnReward.contribution(DsLearnKind.HIT, 4, Double.NaN, false) == 0, "unknown range is not a hit reward");
    check(DsLearnReward.contribution(DsLearnKind.HIT, 9, 100, true) == 0, "duplicate reward is zero");
    check(DsLearnReward.contribution(DsLearnKind.KILL, 1, 100, false) == 1, "one kill scores once");
    check(DsLearnReward.contribution(DsLearnKind.FRIENDLY, 1, 100, false) == -1, "friendly fire is a cost");
    check(DsLearnReward.contribution(DsLearnKind.UNLOAD, 1, 100, false) == 0, "unload scores nothing");
    check(DsLearnReward.ammo(0) == 0 && Math.abs(DsLearnReward.ammo(2) + 0.1) < 1e-9, "only admitted rounds cost ammo");
    check(Math.abs(DsLearnReward.idle(100) + 1.0) < 1e-9, "never engaging only pays time");
    check(Double.isNaN(DsLearnReward.hitRate(0, 0)) && DsLearnReward.hitRate(1, 2) == 0.5, "no-shot hit rate is not perfect");
    check(Math.abs(DsLearnReward.stage(3) + 0.2) < 1e-9 && DsLearnReward.stage(1) == 0 && DsLearnReward.refill() == 0, "farming and respawn do not pay");
    DsLearnLease pile = DsLearnPilot.attach(world, 9L, 30L);
    for (int t = 0; t < 32; t++) DsLearnPilot.nose(pile, 30L + t, false, false, true, true, true, 50.0, 0.2, () -> 1);
    int extra = DsLearnPilot.nose(pile, 62L, false, false, true, true, true, 50.0, 0.2, () -> 1);
    DsLearnEpisode full = DsLearnTrace.of(pile);
    check(extra == 1 && full.rows() == 32 && full.drops == 1 && full.truncated && !full.trainable(), "overflow marks a gap");
    long dropped = 0L;
    for (long id = 1; id < 80; id++) if (DsLearnTrace.outcome(id) == DsLearnKind.UNKNOWN && id > full.row(31).shotId) { dropped = id; break; }
    check(dropped > 0 && DsLearnTrace.report(dropped, 90L, DsLearnKind.HIT, 1, 63L), "a dropped shot can still be a hit");
    check(DsLearnTrace.outcome(dropped) == DsLearnKind.HIT, "a gap is not stored as a miss");
    Path dir = Files.createTempDirectory("ds-b2-log");
    check(DsLearnLog.save(episode, dir.resolve("one.json")), "episode file is written");
    DsLearnEpisode loaded = DsLearnLog.load(dir.resolve("one.json"));
    check(loaded.id == episode.id && loaded.row(0).spawned == 2 && loaded.row(0).outcome == DsLearnKind.HIT, "saved sortie loads");
    Files.writeString(dir.resolve("cut.json"), "{\"id\":4,\"ship\":7,\"gen\":1,\"sealed\":true,\"truncated\":false,\"rows\":[");
    DsLearnEpisode cut = DsLearnLog.load(dir.resolve("cut.json"));
    check(cut.truncated && cut.kills == 0, "a cut file is not a kill");
    Path blocked = Files.createFile(dir.resolve("blocked"));
    check(!DsLearnLog.save(episode, blocked.resolve("child.json")) && episode.truncated, "disk failure does not throw");
    DsApproxEnv approx = new DsApproxEnv();
    DsLearnEpisode left = approx.reset(4L);
    DsLearnObs picture = new DsLearnObs(false, false, true, true, true, 100, 1);
    DsLearnTransition sim = approx.step(picture, 10L, 2);
    check(sim.proposed == DsRuleAction.GUN && !sim.executed && sim.spawned == 0 && sim.outcome == DsLearnKind.UNKNOWN, "approx step does not invent a launch");
    check(DsApproxEnv.DIFFERENCE.contains("not the game"), "approx difference is stated");
    DsLearnEpisode right = approx.reset(4L);
    check(left.id != right.id && left.rows() == 1 && right.rows() == 0 && right.generation == left.generation + 1, "reset starts a clean sortie");
    DsTrainBridge bridge = new DsTrainBridge();
    String opened = bridge.handle("reset 7 1");
    String stepped = bridge.handle("step 1 10 1 0 0 1 1 1 100 1");
    String replay = bridge.handle("step 1 11 1 0 0 1 1 1 100 1");
    String nextStep = bridge.handle("step 2 11 1 0 0 1 1 1 100 1.1");
    String lost = bridge.handle("step 3 12 1 1 0 1 1 1 100 1");
    String junk = bridge.handle("nope");
    String after = bridge.handle("step 4 13 1 0 0 1 1 1 100 1");
    String closed = bridge.handle("close");
    String denied = bridge.handle("step 5 14 1 0 0 1 1 1 100 1");
    String reopened = bridge.handle("reset 7 1");
    check(opened.contains("episode=") && opened.contains("approx=1"), "bridge reset");
    check(stepped.contains("action=GUN") && stepped.contains("executed=false") && stepped.contains("outcome=UNKNOWN"), "bridge uses the rule and does not fire");
    check(replay.equals("err sequence") && nextStep.contains("outcome=REJECT"), "old sequence is ignored and a long lead is refused");
    check(lost.contains("action=SWITCH_TARGET") && junk.equals("err unknown") && after.contains("ok "), "a bad line leaves the session usable");
    check(closed.contains("close") && denied.equals("err no-session") && !reopened.equals(opened), "close then reset is a new session");
    check(DsGameTrainAdapter.NOT_RUN.contains("not run"), "live world training is marked unrun");
    System.out.println("PASS " + n + " ds learning b2");
  }
}
'''


def main():
    pilot = PILOT.read_text(encoding="utf-8")
    gate = GATE.read_text(encoding="utf-8")
    if "DsGameTrainAdapter.rtb" not in pilot or "DsGameTrainAdapter.fired" not in gate:
        raise SystemExit("production gun path is not recording receipts")
    work = Path(tempfile.mkdtemp(prefix="ds-b2-"))
    java = work / "DsB2Harness.java"
    java.write_text(HARNESS, encoding="utf-8")
    files = sorted(LEARN.glob("*.java"))
    subprocess.run([str(JAVA / "javac.exe"), "-encoding", "UTF-8", "-d", str(work), str(java), *map(str, files)], check=True)
    subprocess.run([str(JAVA / "java.exe"), "-cp", str(work), "DsB2Harness"], check=True)
    proc = subprocess.run(
        [str(JAVA / "java.exe"), "-cp", str(work), "com.yourname.radaraddon.deadlystrike.learn.DsTrainBridge"],
        input="reset 3 1\nstep 1 4 1 0 0 1 1 1 90 0.4\nclose\n",
        text=True, capture_output=True, check=True)
    if "ok episode=" not in proc.stdout or "action=GUN" not in proc.stdout or proc.stdout != proc.stdout.strip() + "\n":
        raise SystemExit(proc.stdout + proc.stderr)
    if "Exception" in proc.stderr:
        raise SystemExit(proc.stderr)


if __name__ == "__main__":
    main()
