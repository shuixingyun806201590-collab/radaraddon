"""Pile tests for the tactical reservation, hysteresis, cursor, and contact table."""
import os
import subprocess
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon/ai"
JAVA = Path(os.environ["JAVA_HOME"]) / "bin" if os.environ.get("JAVA_HOME") else Path(r"C:\Program Files\BellSoft\LibericaJDK-17\bin")
FILES = [
    "TacticalOrder.java",
    "TacticalConfig.java",
    "TacticalSample.java",
    "TacticalChoice.java",
    "TacticalUtility.java",
    "TargetReservations.java",
    "TeamContactTable.java",
    "TacticalBudget.java",
    "ShipBrainCursor.java",
    "WingReassign.java",
    "TacticalBrain.java",
]
COMBAT = ROOT / "src/main/java/com/yourname/radaraddon/combat"
COMBAT_FILES = [
    "ShipDamageKind.java",
    "ShipLostReason.java",
    "ShipDamageNote.java",
    "ShipLostNote.java",
    "ShipDamageFraction.java",
    "ShipDamageLedger.java",
]
NEEDLES = [
    (SRC / "FighterAirPilot.java", "TacticalWing.assess"),
    (SRC / "FighterAirPilot.java", "enterNotch"),
    (SRC / "FighterAirPilot.java", "TacticalWing.claim(sl, myId, id)"),
    (SRC / "TacticalWing.java", "IffRegistry.get"),
    (SRC / "TacticalWing.java", "ShipDamageLedger.damageRatio"),
    (SRC / "TacticalWing.java", "VsShipCache.all"),
    (SRC / "BvrAirPilot.java", "TacticalWing.claim"),
    (SRC / "AiMissileTargeting.java", "TeamContactTable.store"),
    (SRC.parent / "deadlystrike/DsShipBrain.java", "ShipBrainCursor.start"),
    (SRC.parent / "deadlystrike/DsShipBrain.java", "ShipBrainCursor.advance"),
    (SRC.parent / "munitions/AiCombatMass.java", "ShipDamageFraction.posted"),
    (SRC / "TacticalConfig.java", "ENTER_RECENT = 0.12"),
]

HARNESS = r"""
import com.yourname.radaraddon.ai.*;
import com.yourname.radaraddon.combat.*;
public class TacticalHarness {
  static int n;
  static void check(boolean ok, String label) { if (!ok) throw new AssertionError(label); n++; }
  static TacticalSample sample(double damage, int ammo, int friends, double recent) {
    return new TacticalSample(damage, ammo, 1, 400, 0, recent, friends);
  }
  public static void main(String[] args) {
    TacticalBrain.clearAll();
    String world = "test:overworld";
    check(TacticalBrain.assess(world, 1, 0, sample(0.8, 4, 2, 0), 0) == TacticalOrder.DISENGAGE,
        "heavy damage breaks off");
    check(TacticalBrain.assess(world, 1, 50, sample(0.1, 4, 2, 0), 0) == TacticalOrder.DISENGAGE,
        "break off holds for five seconds");
    check(TacticalBrain.assess(world, 1, 100, sample(0.1, 4, 2, 0), 0) == TacticalOrder.CONTINUE,
        "break off releases after the hold when damage is low");
    check(TacticalBrain.assess(world, 2, 0, sample(0.3, 4, 0, 0), 0) == TacticalOrder.REGROUP,
        "a hurt lone aircraft regroups");
    check(TacticalBrain.assess(world, 2, 50, sample(0.0, 4, 3, 0), 0) == TacticalOrder.REGROUP,
        "regroup holds");
    check(TacticalBrain.assess(world, 2, 100, sample(0.0, 4, 3, 0), 0) == TacticalOrder.CONTINUE,
        "regroup ends when friends are back and damage is gone");

    check(TacticalBrain.claim(world, 1, 10, 80, false, 0) == 80, "first aircraft takes a small target");
    check(TacticalBrain.claim(world, 1, 11, 80, false, 0) == 80, "second aircraft can share a small target");
    check(TacticalBrain.claim(world, 1, 12, 80, false, 0) == 0, "third aircraft does not pile on");
    check(TargetReservations.holders(world, 1, 80, 0) == 2, "small cap stays at two");
    check(TacticalBrain.claim(world, 2, 12, 80, false, 0) == 80, "another team has its own cap");
    WingReassign.onLost(world, 80);
    check(TargetReservations.holders(world, 1, 80, 0) == 0, "a lost target releases every reservation");
    check(TacticalBrain.claim(world, 1, 10, 81, false, 0) == 81, "released aircraft can take a new target");
    check(TacticalBrain.claim(world, 1, 30, 82, false, 0) == 82, "fill the alternate target");
    check(TacticalBrain.claim(world, 1, 31, 82, false, 0) == 82, "the alternate target is full");
    check(TacticalBrain.claim(world, 1, 10, 82, false, 0) == 0, "a full target does not drop the aircraft's current one");
    check(TargetReservations.holders(world, 1, 81, 0) == 1, "the current target is still held");

    check(TacticalBrain.claim(world, 1, 20, 90, true, 0) == 90, "large target accepts the first");
    check(TacticalBrain.claim(world, 1, 21, 90, true, 0) == 90, "large target accepts the second");
    check(TacticalBrain.claim(world, 1, 22, 90, true, 0) == 90, "large target accepts the third");
    check(TacticalBrain.claim(world, 1, 23, 90, true, 0) == 90, "large target accepts the fourth");
    check(TacticalBrain.claim(world, 1, 24, 90, true, 0) == 0, "large target stops at four");
    check(TargetReservations.holders(world, 1, 90, TacticalConfig.RESERVE_TICKS) == 0,
        "reservations expire");

    check(TacticalBudget.allow(world, 10), "budget starts open");
    TacticalBudget.note(world, 10, TacticalConfig.BUDGET_NANOS + 1);
    check(!TacticalBudget.allow(world, 11), "over budget slows the next ticks");
    check(!TacticalBudget.allow(world, 13), "the slow period lasts three ticks");
    check(TacticalBudget.allow(world, 14), "evaluation returns on the fourth tick");
    TacticalBrain.assess(world, 3, 20, sample(0, 4, 2, 0), TacticalConfig.BUDGET_NANOS + 1);
    check(!TacticalBudget.allow(world, 21), "an injected clock is counted after the decision");

    check(ShipBrainCursor.start(40, 30) == 30, "cursor starts where it stopped");
    check(ShipBrainCursor.advance(40, 30, 32) == 22, "cursor wraps after a full batch");
    check(ShipBrainCursor.start(10, 10) == 0, "a full lap returns to the first ship");
    check(ShipBrainCursor.advance(10, 0, 10) == 0, "processing every ship lands back at zero");

    TeamContactTable.store(world, 1, 5, new long[]{80, 81});
    TeamContactTable.store(world, 1, 5, new long[]{1});
    check(TeamContactTable.builds(world, 1) == 1, "a team builds the contact table once per tick");
    check(TeamContactTable.contains(world, 1, 5, 80) && !TeamContactTable.contains(world, 1, 5, 1),
        "the second store in the same tick is ignored");
    TeamContactTable.store(world, 1, 6, new long[]{81});
    check(TeamContactTable.builds(world, 1) == 2, "the next tick may build again");
    TacticalBrain.clearAll();
    check(TeamContactTable.builds(world, 1) == 0 && TargetReservations.holders(world, 1, 90, 0) == 0,
        "clearing the world drops the table and the reservations");

    ShipDamageLedger.clearAll();
    TacticalBrain.clearAll();
    double one = ShipDamageFraction.posted(10.0, 5000.0);
    check(Math.abs(one - 0.002) < 1e-12, "10 of 5000 is 0.002");
    ShipDamageLedger.note(world, 0L, 9L, 0L, "", "missile", ShipDamageKind.MASS_FRACTION, one);
    check(Math.abs(ShipDamageLedger.damageRatio(world, 9L, 0L) - 0.002) < 1e-12, "one hit stays a fraction");
    check(TacticalBrain.assess(world, 9L, 0L, fromLedger(world, 9L, 0L), 0) == TacticalOrder.CONTINUE,
        "a 0.002 hit keeps fighting");
    ShipDamageLedger.clearAll();
    TacticalBrain.clearAll();
    ShipDamageLedger.note(world, 0L, 9L, 0L, "", "missile", ShipDamageKind.MASS_FRACTION, 0.20);
    check(TacticalBrain.assess(world, 9L, 0L, fromLedger(world, 9L, 0L), 0) == TacticalOrder.DISENGAGE,
        "recent 0.20 breaks off");
    ShipDamageLedger.clearAll();
    TacticalBrain.clearAll();
    ShipDamageLedger.note(world, 0L, 9L, 0L, "", "missile", ShipDamageKind.MASS_FRACTION, 0.30);
    ShipDamageLedger.note(world, 0L, 9L, 0L, "", "missile", ShipDamageKind.MASS_FRACTION, 0.30);
    check(Math.abs(ShipDamageLedger.damageRatio(world, 9L, 601L) - 0.60) < 1e-12, "0.60 stays after the window");
    check(ShipDamageLedger.recentMass(world, 9L, 601L) < 0.04, "the recent window has dropped");
    check(TacticalBrain.assess(world, 9L, 601L, fromLedger(world, 9L, 601L), 0) == TacticalOrder.DISENGAGE,
        "cumulative 0.60 still breaks off");
    System.out.println("tactical checks " + n);
  }
  static TacticalSample fromLedger(String world, long ship, long tick) {
    return new TacticalSample(ShipDamageLedger.damageRatio(world, ship, tick), 4, 1.0, 400, 0,
        ShipDamageLedger.recentMass(world, ship, tick), 2);
  }
}
"""


def source_checks():
    for path, needle in NEEDLES:
        text = path.read_text(encoding="utf-8")
        if needle not in text:
            raise SystemExit(f"{path.name} missing {needle}")
    print("source checks ok")


def main():
    source_checks()
    with tempfile.TemporaryDirectory() as tmp:
        harness = Path(tmp) / "TacticalHarness.java"
        harness.write_text(HARNESS, encoding="utf-8")
        cmd = [str(JAVA / "javac.exe"), "-encoding", "UTF-8", "-d", tmp,
               *[str(SRC / name) for name in FILES],
               *[str(COMBAT / name) for name in COMBAT_FILES], str(harness)]
        subprocess.run(cmd, check=True)
        subprocess.run([str(JAVA / "java.exe"), "-cp", tmp, "TacticalHarness"], check=True)


if __name__ == "__main__":
    main()
