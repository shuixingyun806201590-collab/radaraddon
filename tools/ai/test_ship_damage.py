"""Pile tests for the ship-damage ledger and the production emit points."""
import os
import shutil
import subprocess
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java"
JDK = Path(r"C:\Program Files\BellSoft\LibericaJDK-17\bin")


def tool(name):
    """JAVA_HOME, then the Windows dev box's pinned JDK, then PATH; with or without .exe."""
    homes = [Path(os.environ["JAVA_HOME"]) / "bin"] if os.environ.get("JAVA_HOME") else []
    for home in homes + [JDK]:
        for cand in (name + ".exe", name):
            if (home / cand).is_file():
                return str(home / cand)
    return shutil.which(name) or name
FILES = [
    SRC / "com/yourname/radaraddon/combat/ShipDamageKind.java",
    SRC / "com/yourname/radaraddon/combat/ShipLostReason.java",
    SRC / "com/yourname/radaraddon/combat/ShipDamageAttacker.java",
    SRC / "com/yourname/radaraddon/combat/ShipDamageNote.java",
    SRC / "com/yourname/radaraddon/combat/ShipLostNote.java",
    SRC / "com/yourname/radaraddon/combat/ShipDamageLedger.java",
]
NEEDLES = [
    (ROOT / "src/main/java/com/yourname/radaraddon/munitions/AiCombatMass.java", "ShipDamageEvents.mass"),
    (ROOT / "src/main/java/com/yourname/radaraddon/munitions/AiCombatMass.java", "ShipDamageEvents.sink"),
    (ROOT / "src/main/java/com/yourname/radaraddon/munitions/AiCombatMass.java", "ShipDamageEvents.discarded"),
    (ROOT / "src/main/java/com/yourname/radaraddon/vs2/VS2ShipOps.java", "ShipDamageEvents.lost"),
    (ROOT / "src/main/java/com/yourname/radaraddon/combat/ShipDamageEvents.java", "void blocks"),
    (ROOT / "src/main/java/com/yourname/radaraddon/combat/ShipDamageEvents.java", "ShipDamageAttacker.resolve"),
    (ROOT / "src/main/java/com/yourname/radaraddon/shipyard/ShipYardOps.java", "DELETED_BY_SHIPYARD"),
    (ROOT / "src/main/java/com/yourname/radaraddon/destruction/WeaponDestructionService.java", "job.request.owner()"),
]
ABSENT = ROOT / "src/main/java/com/yourname/radaraddon/bread/procedures/AgmVsBlastHelper.java"

HARNESS = r"""
import com.yourname.radaraddon.combat.*;
public class ShipDamageHarness {
  static int n;
  static void check(boolean ok, String label) { if (!ok) throw new AssertionError(label); n++; }
  public static void main(String[] args) {
    check(ShipDamageAttacker.resolve(0L, 0L) == 0L, "no owner and no launch record stay zero");
    check(ShipDamageAttacker.resolve(-1L, 0L) == 0L, "negative ship id is not an attacker");
    check(ShipDamageAttacker.resolve(0L, 8L) == 8L, "launch record is used when the owner has no ship");
    check(ShipDamageAttacker.resolve(3L, 8L) == 3L, "owner ship wins over the launch record");

    String world = "test:overworld";
    ShipDamageLedger.clearAll();
    ShipDamageLedger.note(world, 10L, 20L, 0L, "", "missile", ShipDamageKind.MASS_FRACTION, 10.0);
    ShipDamageLedger.note(world, 10L, 20L, 0L, "", "missile", ShipDamageKind.MASS_FRACTION, 2.5);
    check(ShipDamageLedger.pending(world) == 1, "same tick same target attacker and kind merge");
    check(Math.abs(ShipDamageLedger.amount(world, 20L, 0L, ShipDamageKind.MASS_FRACTION) - 12.5) < 1e-9,
        "merged mass is the sum actually removed");
    ShipDamageLedger.note(world, 10L, 20L, 0L, "", "missile", ShipDamageKind.BLOCKS, 4.0);
    check(ShipDamageLedger.pending(world) == 2, "block damage does not merge into mass");
    check(ShipDamageLedger.amount(world, 20L, 0L, ShipDamageKind.BLOCKS) == 4.0, "block count is kept");

    ShipDamageLedger.note(world, 10L, 20L, 7L, "", "gun", ShipDamageKind.MASS_FRACTION, 1.0);
    check(ShipDamageLedger.lastAttacker(world, 20L, 10L) == 7L, "known attacker is remembered");
    check(ShipDamageLedger.lastAttacker(world, 20L, 610L) == 7L, "attacker remains inside 30 seconds");
    check(ShipDamageLedger.lastAttacker(world, 20L, 611L) == 0L, "attacker expires after 30 seconds");

    ShipDamageLedger.note(world, 10L, 20L, 0L, "", "", ShipDamageKind.SINK, 5.0);
    check(ShipDamageLedger.amount(world, 20L, 0L, ShipDamageKind.SINK) == 5.0, "sink records the removed mass");
    check(!ShipDamageLedger.lost(world, 10L, 20L, ShipLostReason.DISCARDED), "discard after sink does not invent a second loss");
    check(ShipDamageLedger.lost(world, 10L, 20L, ShipLostReason.SUNK), "sink loss is recorded");
    check(ShipDamageLedger.lostReason(world, 20L) == ShipLostReason.SUNK, "sink reason stays");
    check(ShipDamageLedger.lostCount(world) == 1, "one lost row for the sunk ship");
    check(ShipDamageLedger.lost(world, 10L, 21L, ShipLostReason.DISCARDED), "a discard without a sink is recorded");
    check(!ShipDamageLedger.lost(world, 10L, 21L, ShipLostReason.UNKNOWN), "unknown delete does not replace a discard");
    check(ShipDamageLedger.lostReason(world, 21L) == ShipLostReason.DISCARDED, "discard reason stays");
    ShipDamageLedger.lost(world, 10L, 21L, ShipLostReason.DELETED_BY_SHIPYARD);
    check(ShipDamageLedger.lostReason(world, 21L) == ShipLostReason.DELETED_BY_SHIPYARD, "shipyard reason replaces discard");

    ShipDamageNote[] drained = ShipDamageLedger.drainDamage(world);
    check(drained.length == 4, "drain returns the merged rows");
    check(ShipDamageLedger.pending(world) == 0, "drain clears the pending rows");

    String other = "test:nether";
    for (int i = 0; i < ShipDamageLedger.MAX_POSTS + 1; i++) {
      ShipDamageLedger.note(other, 3L, 1000L + i, 0L, "", "", ShipDamageKind.MASS_FRACTION, 1.0);
    }
    check(ShipDamageLedger.pending(other) == ShipDamageLedger.MAX_POSTS, "post cap stays at 64");
    check(ShipDamageLedger.overflow(other) == 1, "rows past the cap are counted");
    ShipDamageLedger.clearWorld(other);
    check(ShipDamageLedger.pending(other) == 0, "clearing a world drops its rows");
    check(ShipDamageLedger.pending(world) == 0 && ShipDamageLedger.lostCount(world) > 0, "other world clear does not wipe this one");
    ShipDamageLedger.clearAll();
    check(ShipDamageLedger.lostCount(world) == 0 && ShipDamageLedger.lastAttacker(world, 20L, 10L) == 0L,
        "server stop clears every world");
    ShipDamageLedger.note(world, 0L, 9L, 4L, "", "nuke", ShipDamageKind.SINK, 1.0);
    check(ShipDamageLedger.lost(world, 0L, 9L, ShipLostReason.SUNK), "nuke sink records one loss");
    check(!ShipDamageLedger.lost(world, 120L, 9L, ShipLostReason.DISCARDED), "discard 120 ticks after sink adds nothing");
    check(ShipDamageLedger.lostCount(world) == 1, "lost count stays 1 after the late discard");
    check(ShipDamageLedger.lostReason(world, 9L) == ShipLostReason.SUNK, "late discard leaves the sink reason");
    System.out.println("ship-damage checks " + n);
  }
}
"""


def source_checks():
    for path, needle in NEEDLES:
        text = path.read_text(encoding="utf-8")
        if needle not in text:
            raise SystemExit(f"{path.name} missing {needle}")
    blast = ABSENT.read_text(encoding="utf-8")
    if "ShipDamage" in blast:
        raise SystemExit("sphereBlast must not post a second mass event")
    print("source checks ok")


def main():
    source_checks()
    with tempfile.TemporaryDirectory() as tmp:
        harness = Path(tmp) / "ShipDamageHarness.java"
        harness.write_text(HARNESS, encoding="utf-8")
        cmd = [tool("javac"), "-encoding", "UTF-8", "-d", tmp, *[str(p) for p in FILES], str(harness)]
        subprocess.run(cmd, check=True)
        subprocess.run([tool("java"), "-cp", tmp, "ShipDamageHarness"], check=True)


if __name__ == "__main__":
    main()
