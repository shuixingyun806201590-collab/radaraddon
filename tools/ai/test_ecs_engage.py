"""ECS engagement book: station identity is dimension plus block coordinates.
A missing target becomes LOST, never KILL. Runs the real book, then one fault injection.
"""
import os
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon/aps"


def javac():
    env = os.environ.get("RADAR_JAVAC")
    suffix = ".exe" if os.name == "nt" else ""
    if env:
        return env
    home = os.environ.get("JAVA_HOME")
    if home and (Path(home) / "bin" / ("javac" + suffix)).is_file():
        return str(Path(home) / "bin" / ("javac" + suffix))
    found = shutil.which("javac")
    if not found:
        raise SystemExit("no javac")
    return found


def java():
    return str(Path(javac()).with_name("java.exe" if os.name == "nt" else "java"))


CHECKS = r'''
package com.yourname.radaraddon.aps;
public final class EcsEngageChecks {
    static int n;
    static void req(boolean c, String m) { if (!c) throw new AssertionError(m); n++; }
    public static void main(String[] args) {
        EcsEngageBook.clearAll();
        var far = new net.minecraft.core.BlockPos(28000000, 64, 10);
        var alias = new net.minecraft.core.BlockPos(28000000 + 67108864, 64, 10);
        var over = EcsEngageBook.station("minecraft:overworld", far);
        var nether = EcsEngageBook.station("minecraft:the_nether", far);
        var wrapped = EcsEngageBook.station("minecraft:overworld", alias);
        req(!over.equals(nether), "same block in another dimension is another station");
        req(!over.equals(wrapped), "26-bit packed coordinates must not alias the station");
        req(EcsEngageBook.absent(ApsEngStatus.LAUNCHED) == ApsEngStatus.LOST, "launched absence is unconfirmed");
        req(EcsEngageBook.absent(ApsEngStatus.ASSIGNED) == ApsEngStatus.LOST, "assigned absence is unconfirmed");
        req(EcsEngageBook.absent(ApsEngStatus.TRACK) == null, "unlaunched absence drops the row");
        req(EcsEngageBook.absent(ApsEngStatus.LOST) == null, "lost absence drops the row");
        req(EcsEngageBook.absent(ApsEngStatus.KILL) == null, "legacy kill is not refreshed");
        for (ApsEngStatus s : ApsEngStatus.values()) {
            req(EcsEngageBook.absent(s) != ApsEngStatus.KILL, "absence never becomes a kill");
        }
        var id = java.util.UUID.fromString("00000000-0000-0000-0000-00000000007b");
        EcsEngageBook.view(over).put(id, new ApsEngagement(id, ApsEngStatus.LAUNCHED, 9, 1L));
        EcsEngageBook.view(nether).put(id, new ApsEngagement(id, ApsEngStatus.ASSIGNED, 3, 2L));
        req(EcsEngageBook.view(over).get(id).status() == ApsEngStatus.LAUNCHED, "overworld keeps its launch");
        req(EcsEngageBook.view(nether).get(id).interceptorId() == 3, "nether does not see the overworld interceptor");
        EcsEngageBook.clearDimension("minecraft:overworld");
        req(EcsEngageBook.view(over).get(id) == null, "dimension unload drops that station");
        req(EcsEngageBook.view(nether).get(id).status() == ApsEngStatus.ASSIGNED, "other dimension stays");
        EcsEngageBook.clearStation(nether);
        req(EcsEngageBook.view(nether).get(id) == null, "removed console drops its book without touching missiles");
        // Two consoles on one ship: the second must see the first one's live interceptor.
        EcsEngageBook.clearAll();
        var a = EcsEngageBook.station("minecraft:overworld", new net.minecraft.core.BlockPos(28000000, 64, 10));
        var b = EcsEngageBook.station("minecraft:overworld", new net.minecraft.core.BlockPos(28000002, 64, 10));
        EcsEngageBook.view(a).put(id, new ApsEngagement(id, ApsEngStatus.LAUNCHED, 9, 1000L));
        req(a.equals(EcsEngageBook.engagedBy("minecraft:overworld", id, 2000L)), "second console sees the first launch");
        req(EcsEngageBook.engagedBy("minecraft:the_nether", id, 2000L) == null, "other dimension never blocks");
        req(EcsEngageBook.engagedBy("minecraft:overworld", id, 1000L + EcsEngageBook.MAX_FLIGHT_MS + 1) == null, "flight cap ends a stuck row");
        EcsEngageBook.view(a).put(id, new ApsEngagement(id, ApsEngStatus.LOST, 9, 1000L, 50000L));
        req(EcsEngageBook.engagedBy("minecraft:overworld", id, 50001L) == null, "lost row does not block re-engagement");
        var lost = EcsEngageBook.view(a).get(id);
        req(!EcsEngageBook.lostExpired(lost, false, 50000L + EcsEngageBook.LOST_HOLD_MS), "lost hold counts from when LOST was set");
        req(EcsEngageBook.lostExpired(lost, false, 50001L + EcsEngageBook.LOST_HOLD_MS), "lost row expires after the hold");
        req(!EcsEngageBook.lostExpired(lost, true, 99999999L), "lost row stays while its interceptor flies");
        req(EcsEngageBook.view(b).get(id) == null, "ledger stays per console");
        System.out.println("PASS " + n);
    }
}
'''


def compile_and_run(book_text):
    with tempfile.TemporaryDirectory(prefix="ecseng_") as td:
        d = Path(td)
        src = d / "src/com/yourname/radaraddon/aps"
        cls = d / "classes"
        src.mkdir(parents=True)
        cls.mkdir()
        (d / "src/net/minecraft/core").mkdir(parents=True)
        (d / "src/net/minecraft/core/BlockPos.java").write_text(
            "package net.minecraft.core;\n"
            "public record BlockPos(int getX, int getY, int getZ) {}\n",
            encoding="utf-8")
        (src / "ApsEngStatus.java").write_text((SRC / "ApsEngStatus.java").read_text(encoding="utf-8"), encoding="utf-8")
        (src / "ApsEngagement.java").write_text((SRC / "ApsEngagement.java").read_text(encoding="utf-8"), encoding="utf-8")
        (src / "EcsEngageBook.java").write_text(book_text, encoding="utf-8")
        (src / "EcsEngageChecks.java").write_text(CHECKS, encoding="utf-8")
        files = [str(p) for p in (d / "src").rglob("*.java")]
        cmd = [javac(), "-encoding", "UTF-8", "-d", str(cls), *files]
        r = subprocess.run(cmd, capture_output=True, text=True, encoding="utf-8", errors="replace")
        if r.returncode != 0:
            raise SystemExit(r.stdout + r.stderr)
        run = subprocess.run([java(), "-cp", str(cls), "com.yourname.radaraddon.aps.EcsEngageChecks"],
                             capture_output=True, text=True, encoding="utf-8", errors="replace")
        return run.returncode, run.stdout + run.stderr


def source_contract():
    coord = (SRC / "ApsEngagementCoordinator.java").read_text(encoding="utf-8")
    be = (ROOT / "src/main/java/com/yourname/radaraddon/block/entity/MissileWarningBlockEntity.java").read_text(encoding="utf-8")
    screen = (ROOT / "src/main/java/com/yourname/radaraddon/client/screen/MissileWarningScreen.java").read_text(encoding="utf-8")
    if "EcsEngageBook.absent(" not in coord:
        raise SystemExit("coordinator must ask the book before dropping a missing target")
    if "pos.asLong()" in coord or "ApsEngStatus.KILL" in coord:
        raise SystemExit("coordinator still uses a packed position key or writes KILL")
    if "ApsEngagementCoordinator.clear(sl, worldPosition)" not in be:
        raise SystemExit("removing the console must drop its engagement book")
    if "case KILL, LOST -> 4" not in be:
        raise SystemExit("GUI status 4 must stay the unconfirmed result")
    if "击杀" in screen:
        raise SystemExit("screen must not call an unconfirmed result a kill")
    print("source contract ok")


def main():
    source_contract()
    book = (SRC / "EcsEngageBook.java").read_text(encoding="utf-8")
    code, out = compile_and_run(book)
    if code != 0 or "PASS " not in out:
        raise SystemExit(out)
    print(out.strip())
    broken = book.replace("return ApsEngStatus.LOST;", "return ApsEngStatus.KILL;", 1)
    if broken == book:
        raise SystemExit("fault injection could not find the LOST return")
    bcode, bout = compile_and_run(broken)
    if bcode == 0 and "PASS " in bout:
        raise SystemExit("fault injection still passed:\n" + bout)
    print("DEMO absence-as-kill: FAIL as expected")
    print("ALL PASS")


if __name__ == "__main__":
    try:
        main()
    except SystemExit as e:
        if e.code not in (0, None):
            print(e, file=sys.stderr)
        raise
