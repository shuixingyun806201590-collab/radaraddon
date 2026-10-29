"""VSR-1 ship render heal: offline schedule / fallback / source-contract checks. No Minecraft.

Covers: three heals at 1 s / 3 s / 10 s and two verify steps per new ship, only new ships (server baseline:
ships present at start are skipped), per-tick and per-ship caps, manual radius filter, verify-only marking,
Embeddium probe (stubbed Sodium classes) incl. the no-Embeddium and changed-signature fallbacks, the
rebuild-order backport, and source contracts (client classes client-only; server resend uses the vanilla chunk
packet to VS watchers, no mod channel; heal iterates VS active chunks, not the frozen client AABB; VS via
VsPhysics; no swallowed exceptions). Each group is re-run on mutated sources that must fail.

Run: python tools/ai/test_vs_render_heal.py [--jdk <JDK directory>]
"""
import argparse
import os
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
JAVA_ROOT = ROOT / "src/main/java/com/yourname/radaraddon"
VSR = JAVA_ROOT / "client/vsr"
COMMON = JAVA_ROOT / "vsr"
SERVER = JAVA_ROOT / "server/vsr"
PKG = "com.yourname.radaraddon.client.vsr"
PLAN_PKG = "com.yourname.radaraddon.vsr"

PLAN_PROBE = r'''
package com.yourname.radaraddon.vsr;
public class PlanProbe {
 static int fails;
 static void check(String n, boolean ok) { if (!ok) { fails++; System.out.println("FAIL " + n); } else System.out.println("OK " + n); }
 static long[] ids(long... v) { return v; }
 public static void main(String[] a) {
  ShipRenderHealPlan p = new ShipRenderHealPlan();
  long[] o = new long[8]; int[] st = new int[8];
  // ship 7 first seen at tick 100
  check("new ship counted", p.observe(100, ids(7), 1) == 1);
  check("nothing due before 1 s", p.due(119, o, st) == 0);
  check("heal 1 at 1 s", p.due(120, o, st) == 1 && o[0] == 7 && st[0] == 0);
  check("not twice in same window", p.due(121, o, st) == 0);
  check("heal 2 at 3 s", p.due(160, o, st) == 1 && st[0] == 1);
  check("heal 3 at 10 s", p.due(299, o, st) == 0 && p.due(300, o, st) == 1 && st[0] == 2);
  check("step 2 is a heal", !ShipRenderHealPlan.isVerify(2));
  check("verify at 20 s", p.due(500, o, st) == 1 && st[0] == 3 && ShipRenderHealPlan.isVerify(3));
  check("verify at 40 s", p.due(900, o, st) == 1 && st[0] == 4 && ShipRenderHealPlan.isVerify(4));
  check("done after 5 steps", p.due(100000, o, st) == 0);
  int heals = 0;
  for (int k = 0; k < ShipRenderHealPlan.STEP_TICKS.length; k++) if (!ShipRenderHealPlan.isVerify(k)) heals++;
  check("exactly three unconditional heals", heals == 3);
  check("verify heals capped at two", ShipRenderHealPlan.STEP_TICKS.length - heals == 2);
  // only new ships: 7 stays known and done, 9 arrives later
  check("known ship not re-added", p.observe(1000, ids(7, 9), 2) == 1);
  check("only the new ship is due", p.due(1020, o, st) == 1 && o[0] == 9 && st[0] == 0);
  check("old ship never due again", p.due(1060, o, st) == 1 && o[0] == 9);
  // leaving and returning is new again (chunks were resent)
  p.observe(1100, ids(9), 1);
  check("departed ship forgotten", !p.isKnown(7));
  check("returning ship is new", p.observe(1200, ids(7, 9), 2) == 1);
  int dn = p.due(1220, o, st); boolean back = false;
  for (int i = 0; i < dn; i++) if (o[i] == 7 && st[i] == 0) back = true;
  check("returning ship restarts at heal 1", back);
  // 8 AI ships at once: at most 2 per tick, all get heal 1 within 4 ticks
  ShipRenderHealPlan q = new ShipRenderHealPlan();
  q.observe(0, ids(1, 2, 3, 4, 5, 6, 7, 8), 8);
  int got = 0, maxPerTick = 0; java.util.HashSet<Long> seen = new java.util.HashSet<>();
  for (long t = 20; t < 24; t++) { int n = q.due(t, o, st); maxPerTick = Math.max(maxPerTick, n); got += n; for (int i = 0; i < n; i++) seen.add(o[i]); }
  check("8 ships healed within 4 ticks", got == 8 && seen.size() == 8);
  check("per-tick ship cap", maxPerTick <= ShipRenderHealPlan.MAX_SHIPS_PER_TICK && ShipRenderHealPlan.MAX_SHIPS_PER_TICK == 2);
  check("section scan cap", ShipRenderHealPlan.MAX_SECTIONS_PER_SHIP == 1024);
  check("chunk resend cap", ShipRenderHealPlan.MAX_CHUNKS_PER_SHIP == 64);
  // server baseline: ships already present when the server starts are never resent
  ShipRenderHealPlan srv = new ShipRenderHealPlan();
  srv.markKnown(ids(11, 12), 2);
  check("baseline ships known", srv.isKnown(11) && srv.isKnown(12));
  check("baseline not re-added", srv.observe(100, ids(11, 12, 13), 3) == 1);
  boolean onlyNew = true; int got13 = 0;
  for (long t = 100; t < 2000; t++) { int dn2 = srv.due(t, o, st); for (int i = 0; i < dn2; i++) { if (o[i] != 13) onlyNew = false; else got13++; } }
  check("only the post-start ship is scheduled", onlyNew && got13 == ShipRenderHealPlan.STEP_TICKS.length);
  // tracked-table bound and id 0 ignored
  ShipRenderHealPlan r = new ShipRenderHealPlan();
  long[] many = new long[400]; for (int i = 0; i < 400; i++) many[i] = i + 1;
  r.observe(0, many, 400);
  check("tracked table bounded", r.size() == ShipRenderHealPlan.MAX_TRACKED);
  check("id 0 ignored", new ShipRenderHealPlan().observe(0, ids(0), 1) == 0);
  // manual radius filter (distance to world box)
  check("inside box", ShipRenderHealPlan.withinRadius(5, 5, 5, 0, 0, 0, 10, 10, 10, 1));
  check("128 from box edge", ShipRenderHealPlan.withinRadius(138, 5, 5, 0, 0, 0, 10, 10, 10, 128));
  check("129 from box edge excluded", !ShipRenderHealPlan.withinRadius(139, 5, 5, 0, 0, 0, 10, 10, 10, 128));
  check("diagonal uses true distance", !ShipRenderHealPlan.withinRadius(100, 100, 5, 0, 0, 0, 10, 10, 10, 120));
  check("NaN box excluded", !ShipRenderHealPlan.withinRadius(0, 0, 0, Double.NaN, 0, 0, 1, 1, 1, 128));
  // verify steps only mark stale sections; heal steps mark all non-empty
  check("heal marks OK section", ShipRenderHealPlan.shouldMark(false, ShipRenderHealPlan.STATE_OK));
  check("heal marks without Embeddium", ShipRenderHealPlan.shouldMark(false, ShipRenderHealPlan.STATE_UNKNOWN));
  check("verify skips OK", !ShipRenderHealPlan.shouldMark(true, ShipRenderHealPlan.STATE_OK));
  check("verify skips unknown (no Embeddium)", !ShipRenderHealPlan.shouldMark(true, ShipRenderHealPlan.STATE_UNKNOWN));
  check("verify marks empty mesh", ShipRenderHealPlan.shouldMark(true, ShipRenderHealPlan.STATE_EMPTY_MESH));
  check("verify marks missing", ShipRenderHealPlan.shouldMark(true, ShipRenderHealPlan.STATE_MISSING));
  check("verify marks not-ready", ShipRenderHealPlan.shouldMark(true, ShipRenderHealPlan.STATE_NOT_READY));
  if (fails != 0) { System.out.println("FAILED " + fails); System.exit(1); }
  System.out.println("ALL PASSED");
 }
}
'''

# Minimal stand-ins so the real EmbeddiumSectionProbe compiles and runs without Minecraft.
MC_STUBS = {
    "javax/annotation/Nullable.java":
        "package javax.annotation; public @interface Nullable {}",
    "net/minecraft/world/level/Level.java":
        "package net.minecraft.world.level; public class Level {}",
    "net/minecraft/world/level/ChunkPos.java":
        "package net.minecraft.world.level; public class ChunkPos { public static long asLong(int x, int z)"
        " { return (long) x & 4294967295L | ((long) z & 4294967295L) << 32; } }",
    "com/yourname/radaraddon/RadarAddonLog.java":
        "package com.yourname.radaraddon; public final class RadarAddonLog {"
        " public static int infos, warns, warnsWithThrowable;"
        " public static void info(String m) { infos++; System.out.println(\"INFO \" + m); }"
        " public static void warn(String m) { warns++; System.out.println(\"WARN \" + m); }"
        " public static void warn(String m, Throwable t) { warns++; if (t != null) warnsWithThrowable++;"
        " System.out.println(\"WARN \" + m + \" / \" + t); } }",
}

SODIUM = "me/jellysquid/mods/sodium/client/render"
SODIUM_STUBS = {
    f"{SODIUM}/SodiumWorldRenderer.java":
        "package me.jellysquid.mods.sodium.client.render;"
        " import me.jellysquid.mods.sodium.client.render.chunk.RenderSectionManager;"
        " public class SodiumWorldRenderer { public static SodiumWorldRenderer INSTANCE;"
        " private RenderSectionManager renderSectionManager = new RenderSectionManager();"
        " public static SodiumWorldRenderer instanceNullable() { return INSTANCE; }"
        " public RenderSectionManager mgr() { return renderSectionManager; } }",
    f"{SODIUM}/chunk/RenderSection.java":
        "package me.jellysquid.mods.sodium.client.render.chunk; public class RenderSection {"
        " public boolean built; public int flags; public Object pending, token;"
        " public boolean isBuilt() { return built; } public int getFlags() { return flags; }"
        " public Object getPendingUpdate() { return pending; } public Object getBuildCancellationToken() { return token; } }",
    f"{SODIUM}/chunk/RenderSectionManager.java":
        "package me.jellysquid.mods.sodium.client.render.chunk; import java.util.*;"
        " public class RenderSectionManager { public final Map<String, RenderSection> sections = new HashMap<>();"
        " public final List<String> added = new ArrayList<>();"
        " private RenderSection getRenderSection(int x, int y, int z) { return sections.get(x + \",\" + y + \",\" + z); }"
        " public void onChunkAdded(int x, int z) { added.add(x + \",\" + z); } }",
    f"{SODIUM}/chunk/map/ChunkTracker.java":
        "package me.jellysquid.mods.sodium.client.render.chunk.map; import java.util.*;"
        " public class ChunkTracker { public final Set<Long> ready = new HashSet<>(); public final Set<Long> flagsAll = new HashSet<>();"
        " public final List<Long> merged = new ArrayList<>();"
        " public Collection<Long> getReadyChunks() { return Collections.unmodifiableSet(ready); }"
        " private void updateMerged(int x, int z) { long k = net.minecraft.world.level.ChunkPos.asLong(x, z);"
        " merged.add(k); if (flagsAll.contains(k)) ready.add(k); } }",
    f"{SODIUM}/chunk/map/ChunkTrackerHolder.java":
        "package me.jellysquid.mods.sodium.client.render.chunk.map;"
        " public class ChunkTrackerHolder { public static ChunkTracker TRACKER = new ChunkTracker();"
        " public static ChunkTracker get(net.minecraft.world.level.Level l) { return TRACKER; } }",
}

PROBE_ABSENT = r'''
package com.yourname.radaraddon.client.vsr;
import com.yourname.radaraddon.RadarAddonLog;
import com.yourname.radaraddon.vsr.ShipRenderHealPlan;
public class ProbeAbsent {
 public static void main(String[] a) {
  net.minecraft.world.level.Level l = new net.minecraft.world.level.Level();
  boolean ok = !EmbeddiumSectionProbe.available()
   && EmbeddiumSectionProbe.state(l, 0, 0, 0) == EmbeddiumSectionProbe.UNKNOWN
   && !EmbeddiumSectionProbe.ensureChunkSections(l, 0, 0)
   && RadarAddonLog.infos == 1 && RadarAddonLog.warns == 0
   && ShipRenderHealPlan.shouldMark(false, EmbeddiumSectionProbe.state(l, 1, 1, 1));
  System.out.println(ok ? "ALL PASSED" : "FAILED absent fallback");
  System.exit(ok ? 0 : 1);
 }
}
'''

PROBE_PRESENT = r'''
package com.yourname.radaraddon.client.vsr;
import com.yourname.radaraddon.RadarAddonLog;
import com.yourname.radaraddon.vsr.ShipRenderHealPlan;
import me.jellysquid.mods.sodium.client.render.SodiumWorldRenderer;
import me.jellysquid.mods.sodium.client.render.chunk.RenderSection;
import me.jellysquid.mods.sodium.client.render.chunk.map.ChunkTrackerHolder;
import net.minecraft.world.level.ChunkPos;
public class ProbePresent {
 static int fails;
 static void check(String n, boolean ok) { if (!ok) { fails++; System.out.println("FAIL " + n); } else System.out.println("OK " + n); }
 public static void main(String[] a) {
  net.minecraft.world.level.Level l = new net.minecraft.world.level.Level();
  check("no renderer yet -> unknown", EmbeddiumSectionProbe.state(l, 0, 0, 0) == EmbeddiumSectionProbe.UNKNOWN);
  SodiumWorldRenderer.INSTANCE = new SodiumWorldRenderer();
  var mgr = SodiumWorldRenderer.INSTANCE.mgr();
  var tr = ChunkTrackerHolder.TRACKER;
  check("probe available", EmbeddiumSectionProbe.available());
  RenderSection built = new RenderSection(); built.built = true; built.flags = 1; mgr.sections.put("1,2,3", built);
  check("built with geometry -> OK", EmbeddiumSectionProbe.state(l, 1, 2, 3) == EmbeddiumSectionProbe.OK);
  RenderSection empty = new RenderSection(); empty.built = true; empty.flags = 0; mgr.sections.put("1,3,3", empty);
  check("built empty, nothing pending -> EMPTY_MESH", EmbeddiumSectionProbe.state(l, 1, 3, 3) == EmbeddiumSectionProbe.EMPTY_MESH);
  empty.pending = "REBUILD";
  check("queued without job -> PENDING", EmbeddiumSectionProbe.state(l, 1, 3, 3) == EmbeddiumSectionProbe.PENDING);
  check("pending is not marked on verify", !ShipRenderHealPlan.shouldMark(true, EmbeddiumSectionProbe.PENDING));
  empty.token = new Object();
  check("empty but building -> OK", EmbeddiumSectionProbe.state(l, 1, 3, 3) == EmbeddiumSectionProbe.OK);
  RenderSection fresh = new RenderSection(); mgr.sections.put("1,4,3", fresh);
  check("not yet built -> OK", EmbeddiumSectionProbe.state(l, 1, 4, 3) == EmbeddiumSectionProbe.OK);
  tr.ready.add(ChunkPos.asLong(5, 6));
  check("ready chunk without section -> MISSING", EmbeddiumSectionProbe.state(l, 5, 0, 6) == EmbeddiumSectionProbe.MISSING);
  check("unready chunk without section -> NOT_READY", EmbeddiumSectionProbe.state(l, 7, 0, 8) == EmbeddiumSectionProbe.NOT_READY);
  check("ready chunk -> onChunkAdded", EmbeddiumSectionProbe.ensureChunkSections(l, 5, 6) && mgr.added.contains("5,6") && tr.merged.isEmpty());
  check("unready, flags missing -> merge only, false", !EmbeddiumSectionProbe.ensureChunkSections(l, 7, 8)
    && tr.merged.size() == 1 && !mgr.added.contains("7,8"));
  tr.flagsAll.add(ChunkPos.asLong(7, 8));
  check("unready, flags present -> merge makes ready", EmbeddiumSectionProbe.ensureChunkSections(l, 7, 8)
    && tr.ready.contains(ChunkPos.asLong(7, 8)) && !mgr.added.contains("7,8"));
  check("no warnings", RadarAddonLog.warns == 0);
  if (fails != 0) { System.out.println("FAILED " + fails); System.exit(1); }
  System.out.println("ALL PASSED");
 }
}
'''

ORDER_STUBS = {
    "com/yourname/radaraddon/client/vsr/ShipRenderHealConfig.java":
        "package com.yourname.radaraddon.client.vsr; public final class ShipRenderHealConfig {"
        " public static boolean on = true; public static boolean rebuildOrderEnabled() { return on; } }",
}

ORDER_PROBE = r'''
package com.yourname.radaraddon.client.embeddium;
import java.util.*;
public class OrderProbe {
 static int fails;
 static void check(String n, boolean ok) { if (!ok) { fails++; System.out.println("FAIL " + n); } else System.out.println("OK " + n); }
 static ArrayDeque<String> q(String... v) { return new ArrayDeque<>(Arrays.asList(v)); }
 public static void main(String[] a) {
  // VS 2.3 beta.10: world sections first (BFS order), ship sections ("S*") appended at the tail by addAll
  Map<String, ArrayDeque<String>> lists = new LinkedHashMap<>();
  lists.put("INITIAL_BUILD", q("w1", "w2", "w3", "S1", "S2"));
  lists.put("REBUILD", q("w9", "S3"));
  lists.put("SORT", q("w4"));
  int moved = ShipRebuildOrder.shipFirst(lists, x -> x.startsWith("S"));
  check("ship sections first, order kept", String.join(",", lists.get("INITIAL_BUILD")).equals("S1,S2,w1,w2,w3"));
  check("every queue reordered", String.join(",", lists.get("REBUILD")).equals("S3,w9"));
  check("world-only queue untouched", String.join(",", lists.get("SORT")).equals("w4"));
  check("moved count", moved == 3);
  check("already ordered is a no-op", ShipRebuildOrder.shipFirst(lists, x -> x.startsWith("S")) == 0);
  // budget model: per frame 2 jobs from the head of the queue; the world refills 2 sections every frame
  ArrayDeque<String> plain = q("w1", "w2", "S1"), fixed = q("w1", "w2", "S1");
  boolean plainBuilt = false, fixedBuilt = false; int n = 3;
  for (int frame = 0; frame < 200; frame++) {
   for (ArrayDeque<String> qq : List.of(plain, fixed)) {
    if (qq == fixed) ShipRebuildOrder.shipFirst(Map.of("I", qq), x -> x.startsWith("S"));
    for (int k = 0; k < 2 && !qq.isEmpty(); k++) { String s = qq.poll(); if (s.equals("S1")) { if (qq == plain) plainBuilt = true; else fixedBuilt = true; } }
    // VS re-appends the still-pending ship section after the world's refill (tail merge)
    boolean shipLeft = qq.remove("S1");
    qq.add("w" + (n++)); qq.add("w" + (n++));
    if (shipLeft) qq.add("S1");
   }
  }
  check("starvation reproduced without backport", !plainBuilt);
  check("backport builds the ship section", fixedBuilt);
  ShipRebuildOrder.apply(null, x -> true);
  com.yourname.radaraddon.client.vsr.ShipRenderHealConfig.on = false;
  Map<String, ArrayDeque<String>> off = new LinkedHashMap<>(); off.put("I", q("w1", "S1"));
  ShipRebuildOrder.apply(off, x -> x.startsWith("S"));
  check("config off leaves order", String.join(",", off.get("I")).equals("w1,S1"));
  com.yourname.radaraddon.client.vsr.ShipRenderHealConfig.on = true;
  ShipRebuildOrder.apply(off, x -> { throw new IllegalStateException("boom"); });
  check("failure logged once with stack", com.yourname.radaraddon.RadarAddonLog.warnsWithThrowable == 1);
  ShipRebuildOrder.apply(off, x -> { throw new IllegalStateException("boom"); });
  check("not logged twice", com.yourname.radaraddon.RadarAddonLog.warns == 1 && String.join(",", off.get("I")).equals("w1,S1"));
  if (fails != 0) { System.out.println("FAILED " + fails); System.exit(1); }
  System.out.println("ALL PASSED");
 }
}
'''

READER_PROBE = r'''
package com.yourname.radaraddon.vs2;
import java.util.*;
public class ReaderProbe {
 public interface IntBinaryConsumer { void accept(int a, int b); }
 public static class FakeSet { final int[][] cells; FakeSet(int[][] c) { cells = c; }
  public void forEach(IntBinaryConsumer f) { for (int[] c : cells) f.accept(c[0], c[1]); } }
 public static class BrokenSet { public void forEach(IntBinaryConsumer f) { throw new IllegalStateException("boom"); } }
 public static class NoForEach { public int size() { return 1; } }
 public static class Ship { final Object set; Ship(Object s) { set = s; } public Object getActiveChunksSet() { return set; } }
 static int fails;
 static void check(String n, boolean ok) { if (!ok) { fails++; System.out.println("FAIL " + n); } else System.out.println("OK " + n); }
 public static void main(String[] a) {
  int[][] cells = new int[40][]; for (int i = 0; i < 40; i++) cells[i] = new int[]{-1800000 + i, 900000 - i};
  long[] keys = ShipActiveChunksReader.read(new Ship(new FakeSet(cells)));
  boolean same = keys.length == 40;
  for (int i = 0; same && i < 40; i++) same = keys[i] == net.minecraft.world.level.ChunkPos.asLong(cells[i][0], cells[i][1]);
  check("all chunks read as ChunkPos keys (grows past 16)", same);
  check("null ship empty", ShipActiveChunksReader.read(null).length == 0);
  check("no set empty", ShipActiveChunksReader.read(new Ship(null)).length == 0);
  check("no getter empty", ShipActiveChunksReader.read(new Object()).length == 0);
  check("throwing forEach empty, warned once with stack", ShipActiveChunksReader.read(new Ship(new BrokenSet())).length == 0
    && com.yourname.radaraddon.RadarAddonLog.warnsWithThrowable == 1);
  check("set without forEach empty, no second warn", ShipActiveChunksReader.read(new Ship(new NoForEach())).length == 0
    && com.yourname.radaraddon.RadarAddonLog.warns == 1);
  if (fails != 0) { System.out.println("FAILED " + fails); System.exit(1); }
  System.out.println("ALL PASSED");
 }
}
'''

PROBE_CHANGED = r'''
package com.yourname.radaraddon.client.vsr;
import com.yourname.radaraddon.RadarAddonLog;
public class ProbeChanged {
 public static void main(String[] a) {
  net.minecraft.world.level.Level l = new net.minecraft.world.level.Level();
  boolean ok = !EmbeddiumSectionProbe.available() && RadarAddonLog.warnsWithThrowable == 1
   && EmbeddiumSectionProbe.state(l, 0, 0, 0) == EmbeddiumSectionProbe.UNKNOWN
   && !EmbeddiumSectionProbe.available() && RadarAddonLog.warns == 1;
  System.out.println(ok ? "ALL PASSED" : "FAILED changed-signature fallback");
  System.exit(ok ? 0 : 1);
 }
}
'''


def run(cmd, quiet=False):
    r = subprocess.run(cmd, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
    if not quiet:
        sys.stdout.write(r.stdout)
    return r.returncode == 0, r.stdout


def write_tree(base, files):
    for rel, text in files.items():
        p = Path(base) / rel
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(text, encoding="utf-8")


def java_group(javac, java, sources, quiet=False):
    """sources: {relative name: text}. Returns True when every probe passes."""
    with tempfile.TemporaryDirectory(prefix="radar-vsr-") as d:
        d = Path(d)
        src = d / "src"
        write_tree(src, MC_STUBS)
        vsr_rel = "com/yourname/radaraddon/client/vsr/"
        common_rel = "com/yourname/radaraddon/vsr/"
        write_tree(src, {common_rel + "ShipRenderHealPlan.java": sources["ShipRenderHealPlan.java"],
                         vsr_rel + "EmbeddiumSectionProbe.java": sources["EmbeddiumSectionProbe.java"],
                         common_rel + "PlanProbe.java": PLAN_PROBE,
                         vsr_rel + "ProbeAbsent.java": PROBE_ABSENT,
                         vsr_rel + "ProbeChanged.java": PROBE_CHANGED})
        base_out = d / "base"
        files = [str(p) for p in src.rglob("*.java")]
        ok, out = run([javac, "--release", "17", "-encoding", "UTF-8", "-d", str(base_out), *files], quiet)
        if not ok:
            if quiet:
                return False
            raise SystemExit("javac failed (base)\n" + out)
        sod = d / "sodsrc"
        write_tree(sod, SODIUM_STUBS)
        write_tree(sod, {vsr_rel + "ProbePresent.java": PROBE_PRESENT})
        sod_out = d / "sodium"
        ok, out = run([javac, "--release", "17", "-encoding", "UTF-8", "-cp", str(base_out), "-d", str(sod_out),
                       *[str(p) for p in sod.rglob("*.java")]], quiet)
        if not ok:
            if quiet:
                return False
            raise SystemExit("javac failed (sodium stubs)\n" + out)
        # changed signatures: drop getRenderSection from the stubbed manager
        chg = d / "chgsrc"
        changed = dict(SODIUM_STUBS)
        key = f"{SODIUM}/chunk/RenderSectionManager.java"
        changed[key] = changed[key].replace("getRenderSection(int x, int y, int z)", "lookup(int x, int y, int z)")
        write_tree(chg, changed)
        chg_out = d / "changed"
        ok, out = run([javac, "--release", "17", "-encoding", "UTF-8", "-cp", str(base_out), "-d", str(chg_out),
                       *[str(p) for p in chg.rglob("*.java")]], quiet)
        if not ok:
            if quiet:
                return False
            raise SystemExit("javac failed (changed stubs)\n" + out)
        ordsrc = d / "ordsrc"
        write_tree(ordsrc, MC_STUBS)
        write_tree(ordsrc, ORDER_STUBS)
        write_tree(ordsrc, {"com/yourname/radaraddon/client/embeddium/ShipRebuildOrder.java": sources["ShipRebuildOrder.java"],
                            "com/yourname/radaraddon/client/embeddium/OrderProbe.java": ORDER_PROBE})
        ord_out = d / "order"
        ok, out = run([javac, "--release", "17", "-encoding", "UTF-8", "-d", str(ord_out),
                       *[str(p) for p in ordsrc.rglob("*.java")]], quiet)
        if not ok:
            if quiet:
                return False
            raise SystemExit("javac failed (order)\n" + out)
        rdsrc = d / "rdsrc"
        write_tree(rdsrc, MC_STUBS)
        write_tree(rdsrc, {"com/yourname/radaraddon/vs2/ShipActiveChunksReader.java": sources["ShipActiveChunksReader.java"],
                           "com/yourname/radaraddon/vs2/ReflectCache.java": REFLECT_CACHE.read_text(encoding="utf-8"),
                           "com/yourname/radaraddon/vs2/ReaderProbe.java": READER_PROBE})
        rd_out = d / "reader"
        ok, out = run([javac, "--release", "17", "-encoding", "UTF-8", "-d", str(rd_out),
                       *[str(p) for p in rdsrc.rglob("*.java")]], quiet)
        if not ok:
            if quiet:
                return False
            raise SystemExit("javac failed (reader)\n" + out)
        sep = os.pathsep
        results = [
            run([java, "-cp", str(rd_out), "com.yourname.radaraddon.vs2.ReaderProbe"], quiet)[0],
            run([java, "-cp", str(ord_out), "com.yourname.radaraddon.client.embeddium.OrderProbe"], quiet)[0],
            run([java, "-cp", str(base_out), f"{PLAN_PKG}.PlanProbe"], quiet)[0],
            run([java, "-cp", str(base_out), f"{PKG}.ProbeAbsent"], quiet)[0],
            run([java, "-cp", f"{base_out}{sep}{sod_out}", f"{PKG}.ProbePresent"], quiet)[0],
            run([java, "-cp", f"{base_out}{sep}{chg_out}", f"{PKG}.ProbeChanged"], quiet)[0],
        ]
        return all(results)


# ---------------------------------------------------------------- source contracts
def strip_comments(text):
    text = re.sub(r"/\*.*?\*/", "", text, flags=re.S)
    return re.sub(r"//[^\n]*", "", text)


def contract_errors(vsr_sources, other_sources):
    """vsr_sources / other_sources: {path: text}. Returns a list of violations."""
    errs = []
    extras = ("RadarMixinPlugin.java", "mixins.radaraddon.json", "MixinEmbeddiumShipRebuildOrder.java", "VsPhysics.java")
    for name in SERVER_SIDE:
        code = strip_comments(vsr_sources.get(name, ""))
        if not code:
            errs.append(f"{name}: missing")
            continue
        if len(re.findall(r"\b(class|record|interface|enum)\s+\w+", code)) != 1:
            errs.append(f"{name}: not a single top-level type")
        if re.search(r"net\.minecraft\.client|radaraddon\.client\.|Dist\.CLIENT|@OnlyIn", code):
            errs.append(f"{name}: server/common class references client code")
        if re.search(r"RadarAddonNetwork|SimpleChannel|PacketDistributor|registerMessage|DeferredRegister|SavedData", code):
            errs.append(f"{name}: mod channel / registry / saved data")
        if re.search(r"^\s*import\s+(org\.valkyrienskies|me\.jellysquid)", code, re.M):
            errs.append(f"{name}: hard link to VS/Embeddium (use VsPhysics)")
        for m in re.finditer(r"catch\s*\(([^)]*)\)\s*\{(.*?)\n\s*\}", code, re.S):
            if "RadarAddonLog.warn" not in m.group(2):
                errs.append(f"{name}: catch ({m.group(1).strip()}) without warn")
    srv = strip_comments(vsr_sources.get("ShipChunkResendServer.java", ""))
    resend = srv[srv.find("static int[] resend"):]
    for need, why in (("new ClientboundLevelChunkWithLightPacket(", "vanilla chunk packet"),
                      ("VsPhysics.playersWatchingShipChunk(", "only VS watchers"),
                      ("player.serverLevel() != level", "same-level guard"),
                      ("VsPhysics.activeChunks(ship)", "ship's active chunks"),
                      ("isEmpty(chunk)", "skip empty chunks"),
                      ("chunkCap", "per-ship chunk cap")):
        if need not in resend:
            errs.append(f"ShipChunkResendServer.resend: missing {why}")
    tick_s = srv[srv.find("void tickInner"):srv.find("static boolean isEmpty")]
    if "plan.markKnown(" not in tick_s or "ShipRenderHealPlan.isVerify(" not in tick_s or "VsPhysics.isLiveLevel(level)" not in tick_s:
        errs.append("ShipChunkResendServer: start baseline / verify skip / FakeLevel guard missing")
    if "ServerStoppedEvent" not in srv or "PLANS.clear()" not in srv:
        errs.append("ShipChunkResendServer: static state not cleared on server stop")
    cmds = strip_comments(vsr_sources.get("ShipChunkResendCommands.java", ""))
    res_node = cmds[cmds.find('literal("resend")'):cmds.find('literal("probe")')]
    if "requires(" in res_node:
        errs.append("radar_vsr resend must be usable without OP")
    res_fn = cmds[cmds.find("private static int resend"):cmds.find("private static int probe")]
    if "src.getPlayer()" not in res_fn or "COOLDOWN_TICKS" not in res_fn or ", player," not in res_fn:
        errs.append("radar_vsr resend: not caller-only / not rate-limited")
    for lit in ('literal("probe")', 'literal("auto")'):
        node = cmds[cmds.find(lit):][:120]
        if "requires(s -> s.hasPermission(2))" not in node:
            errs.append(f"radar_vsr {lit}: not OP-only")
    vsp = strip_comments(vsr_sources.get("VsPhysics.java", ""))
    if "return ShipActiveChunksReader.read(ship);" not in vsp[vsp.find("public static long[] activeChunks"):][:200]:
        errs.append("VsPhysics.activeChunks must delegate to ShipActiveChunksReader")
    for name, raw in vsr_sources.items():
        if name in extras or name in SERVER_SIDE:
            continue
        code = strip_comments(raw)
        decls = re.findall(r"\b(class|record|interface|enum)\s+\w+", code)
        if len(decls) != 1:
            errs.append(f"{name}: {len(decls)} type declarations (top-level classes only)")
        if re.search(r"^\s*import\s+(org\.valkyrienskies|me\.jellysquid|org\.embeddedt)", code, re.M):
            errs.append(f"{name}: hard link to VS/Embeddium (use VsPhysics / reflection)")
        if re.search(r"RadarAddonNetwork|SimpleChannel|PacketDistributor|ServerLevel|ServerPlayer|SavedData|ForgeRegistries|DeferredRegister", code):
            errs.append(f"{name}: server/network/registry reference")
        if "allChanged" in code:
            errs.append(f"{name}: global allChanged")
        for m in re.finditer(r"catch\s*\(([^)]*)\)\s*\{(.*?)\n\s*\}", code, re.S):
            body = m.group(2)
            caught = m.group(1)
            if "RadarAddonLog.warn" in body or "disable(" in body:
                continue
            if re.search(r"\b(absent|notLoaded)\b", caught) and ("RadarAddonLog.info" in body or "return" in body):
                continue
            errs.append(f"{name}: catch ({caught.strip()}) without warn/disable")
        if "@Mod.EventBusSubscriber" in code and "Dist.CLIENT" not in code:
            errs.append(f"{name}: event subscriber not Dist.CLIENT")
    client = strip_comments(vsr_sources.get("ShipRenderHealClient.java", ""))
    if "setSectionDirty(" not in client:
        errs.append("ShipRenderHealClient: does not mark sections dirty")
    tick = client[client.find("void tickInner"):]
    live, ships = tick.find("VsPhysics.isLiveLevel(level)"), tick.find("VsPhysics.allShips(level)")
    if live < 0 or ships < 0 or live > ships:
        errs.append("ShipRenderHealClient: allShips before isLiveLevel (FakeLevel guard)")
    if "AUTO_HEAL" not in tick[:max(ships, 0)]:
        errs.append("ShipRenderHealClient: config switch not checked before work")
    if "MAX_SECTIONS_PER_SHIP" not in client:
        errs.append("ShipRenderHealClient: no per-ship section cap")
    heal = client[client.find("static ShipRenderHealResult heal"):client.find("public static int[] redrawNear")]
    chunks_fn = heal[heal.find("static long[] shipChunks"):]
    if "shipChunks(ship)" not in heal or "VsPhysics.activeChunks(ship)" not in chunks_fn \
            or chunks_fn.find("VsPhysics.activeChunks(ship)") > chunks_fn.find("VsPhysics.localBounds(ship)"):
        errs.append("ShipRenderHealClient: heal must iterate VS active chunks first (client AABB is frozen at creation)")
    mix = strip_comments(vsr_sources.get("MixinEmbeddiumShipRebuildOrder.java", ""))
    if not re.search(r"priority\s*=\s*(\d+)", mix) or int(re.search(r"priority\s*=\s*(\d+)", mix).group(1)) <= 1000:
        errs.append("rebuild-order mixin must apply after VS (priority > 1000)")
    if '@At("TAIL")' not in mix or 'method = "createTerrainRenderList"' not in mix or "ShipRebuildOrder.apply(" not in mix:
        errs.append("rebuild-order mixin: not a TAIL hook on createTerrainRenderList calling ShipRebuildOrder.apply")
    plug = strip_comments(vsr_sources.get("RadarMixinPlugin.java", ""))
    gate = plug[plug.find('contains("MixinEmbeddiumShipRebuildOrder")'):][:600]
    if "MixinEmbeddiumShipRebuildOrder" not in plug or '!resourceHasUtf8(vsMixin, "getSquaredDistance")' not in gate:
        errs.append("plugin: backport not skipped when VS already sorts (2.4+)")
    if plug.find('contains("MixinEmbeddiumShipRebuildOrder")') > plug.find('contains(".embeddium.")'):
        errs.append("plugin: backport gate must precede the generic .embeddium. gate")
    if '"embeddium.MixinEmbeddiumShipRebuildOrder"' not in vsr_sources.get("mixins.radaraddon.json", ""):
        errs.append("mixins json: backport not registered")
    order = strip_comments(vsr_sources.get("ShipRebuildOrder.java", ""))
    if re.search(r"^\s*import\s+me\.jellysquid", order, re.M):
        errs.append("ShipRebuildOrder: Sodium types outside the mixin")
    cmd = strip_comments(vsr_sources.get("ShipRenderHealCommands.java", ""))
    if "RegisterClientCommandsEvent" not in cmd or "requires(" in cmd:
        errs.append("ShipRenderHealCommands: not a no-OP client command")
    req = cmd[cmd.find("static boolean requestServerResend"):]
    if 'getChild("radar_vsr") == null' not in req or 'sendCommand("radar_vsr resend "' not in req:
        errs.append("ship_redraw: server resend must go through the advertised vanilla command")
    if 'literal("ship_probe")' not in cmd:
        errs.append("ShipRenderHealCommands: ship_probe missing")
    for name, raw in other_sources.items():
        code = strip_comments(raw)
        if "client.vsr" not in code:
            continue
        if name.endswith("RadarAddonMod.java"):
            for m in re.finditer(r"client\.vsr\.", code):
                window = code[max(0, m.start() - 1500):m.start()]
                if "dist.isClient()" not in window:
                    errs.append("RadarAddonMod: client.vsr referenced outside the client-only branch")
            continue
        if "/client/" not in name.replace("\\", "/"):
            errs.append(f"{name}: non-client file references client.vsr")
    return errs


ORDER = JAVA_ROOT / "client/embeddium/ShipRebuildOrder.java"
ORDER_MIXIN = JAVA_ROOT / "mixin/embeddium/MixinEmbeddiumShipRebuildOrder.java"
PLUGIN = JAVA_ROOT / "mixin/RadarMixinPlugin.java"
MIXIN_JSON = ROOT / "src/main/resources/mixins.radaraddon.json"


VS_PHYSICS = JAVA_ROOT / "vs2/VsPhysics.java"
READER = JAVA_ROOT / "vs2/ShipActiveChunksReader.java"
REFLECT_CACHE = JAVA_ROOT / "vs2/ReflectCache.java"
SERVER_SIDE = ("ShipRenderHealPlan.java", "ShipChunkStats.java", "ShipChunkResendServer.java", "ShipChunkResendCommands.java",
               "ShipActiveChunksReader.java")


def load_sources():
    vsr = {p.name: p.read_text(encoding="utf-8") for p in sorted(VSR.glob("*.java"))}
    for folder in (COMMON, SERVER):
        for p in sorted(folder.glob("*.java")):
            vsr[p.name] = p.read_text(encoding="utf-8")
    vsr["VsPhysics.java"] = VS_PHYSICS.read_text(encoding="utf-8")
    vsr["ShipActiveChunksReader.java"] = READER.read_text(encoding="utf-8")
    vsr["ShipRebuildOrder.java"] = ORDER.read_text(encoding="utf-8")
    vsr["MixinEmbeddiumShipRebuildOrder.java"] = ORDER_MIXIN.read_text(encoding="utf-8")
    vsr["RadarMixinPlugin.java"] = PLUGIN.read_text(encoding="utf-8")
    vsr["mixins.radaraddon.json"] = MIXIN_JSON.read_text(encoding="utf-8")
    others = {}
    for p in JAVA_ROOT.rglob("*.java"):
        if p.parent in (VSR, COMMON, SERVER) or p in (ORDER, ORDER_MIXIN, PLUGIN, VS_PHYSICS, READER):
            continue
        text = p.read_text(encoding="utf-8", errors="replace")
        if "client.vsr" in text:
            others[str(p)] = text
    return vsr, others


JAVA_MUTANTS = [
    ("first heal moved to 2 s", "ShipRenderHealPlan.java", "{20, 60, 200, 400, 800}", "{40, 60, 200, 400, 800}"),
    ("fourth unconditional heal", "ShipRenderHealPlan.java", "HEAL_STEPS = 3", "HEAL_STEPS = 4"),
    ("no per-tick cap", "ShipRenderHealPlan.java", "MAX_SHIPS_PER_TICK = 2", "MAX_SHIPS_PER_TICK = 8"),
    ("departed ships kept", "ShipRenderHealPlan.java", "ships.keySet().removeIf(id -> !live.contains(id));", ""),
    ("known ship rescheduled", "ShipRenderHealPlan.java", "if (!ships.containsKey(id) && ships.size() < MAX_TRACKED)",
     "if (ships.size() < MAX_TRACKED)"),
    ("step not advanced", "ShipRenderHealPlan.java", "s[1] = step + 1;", ""),
    ("radius squared wrong", "ShipRenderHealPlan.java", "<= radius * radius", "<= radius * radius * 2"),
    ("baseline ships rescheduled", "ShipRenderHealPlan.java", "ships.put(id, new long[]{0L, STEP_TICKS.length});",
     "ships.put(id, new long[]{0L, 0});"),
    ("verify marks everything", "ShipRenderHealPlan.java", "return !verifyOnly || isMissing(state)", "return true || isMissing(state)"),
    ("empty-mesh not detected", "EmbeddiumSectionProbe.java", "f == 0 ? EMPTY_MESH : OK", "f == 0 ? OK : OK"),
    ("building section called stale", "EmbeddiumSectionProbe.java", "if (getBuildToken.invoke(section) != null) return OK;", ""),
    ("not-ready repair dropped", "EmbeddiumSectionProbe.java", "updateMerged.invoke(tracker, cx, cz);", ""),
    ("reader stops at 16 chunks", "ShipActiveChunksReader.java", "out[0] = Arrays.copyOf(out[0], n[0] * 2);", "return null;"),
    ("reader decodes VS keys raw", "ShipActiveChunksReader.java", "ChunkPos.asLong((Integer) args[0], (Integer) args[1])",
     "((long) (Integer) args[0] << 32) | (Integer) args[1]"),
    ("reader swallows failure", "ShipActiveChunksReader.java",
     'RadarAddonLog.warn("[VSR] reading VS active chunks failed (logged once); callers fall back", e);', ""),
    ("pending reported as OK", "EmbeddiumSectionProbe.java", "if (getPendingUpdate.invoke(section) != null) return PENDING;", ""),
    ("backport leaves ships at tail", "ShipRebuildOrder.java", "queue.addAll(ships);\n            queue.addAll(rest);",
     "queue.addAll(rest);\n            queue.addAll(ships);"),
    ("backport ignores config", "ShipRebuildOrder.java", "if (!ShipRenderHealConfig.rebuildOrderEnabled()) return;", ""),
    ("backport failure unlogged", "ShipRebuildOrder.java", "if (!warned) {", "if (false) {"),
    ("changed signature swallowed", "EmbeddiumSectionProbe.java",
     'RadarAddonLog.warn("[VSR] Embeddium present but section probe signatures differ; heal uses setSectionDirty only", e);', ""),
]

CONTRACT_MUTANTS = [
    ("heal back on frozen AABB", "ShipRenderHealClient.java", "long[] active = VsPhysics.activeChunks(ship);", "long[] active = new long[0];"),
    ("resend to every player", "ShipChunkResendServer.java", ": VsPhysics.playersWatchingShipChunk(level, cx, cz);",
     ": level.players();"),
    ("resend across levels", "ShipChunkResendServer.java", "if (player.serverLevel() != level || player.connection == null) continue;",
     "if (player.connection == null) continue;"),
    ("resend at server start", "ShipChunkResendServer.java", "if (BASELINED.add(key)) plan.markKnown(IDS, n);\n                else plan.observe(tick, IDS, n);",
     "plan.observe(tick, IDS, n);"),
    ("resend via mod channel", "ShipChunkResendServer.java", "player.connection.send(packet);",
     "RadarAddonNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);"),
    ("server touches client code", "ShipChunkResendCommands.java", "import com.yourname.radaraddon.vsr.ShipChunkStats;",
     "import com.yourname.radaraddon.vsr.ShipChunkStats;\nimport net.minecraft.client.Minecraft;"),
    ("resend OP-gated", "ShipChunkResendCommands.java", '.then(Commands.literal("resend")',
     '.then(Commands.literal("resend").requires(s -> s.hasPermission(2))'),
    ("resend without cooldown", "ShipChunkResendCommands.java", "if (last != null && now - last >= 0 && now - last < COOLDOWN_TICKS) {",
     "if (false) {"),
    ("probe open to all", "ShipChunkResendCommands.java", '.then(Commands.literal("probe")\n                        .requires(s -> s.hasPermission(2))',
     '.then(Commands.literal("probe")'),
    ("redraw asks blindly", "ShipRenderHealCommands.java", 'if (connection == null || connection.getCommands().getRoot().getChild("radar_vsr") == null) return false;',
     "if (connection == null) return false;"),
    ("activeChunks not delegated", "VsPhysics.java", "return ShipActiveChunksReader.read(ship);", "return new long[0];"),
    ("backport also on VS 2.4", "RadarMixinPlugin.java", '&& !resourceHasUtf8(vsMixin, "getSquaredDistance")', ""),
    ("backport before VS merge", "MixinEmbeddiumShipRebuildOrder.java", "priority = 2000", "priority = 500"),
    ("backport unregistered", "mixins.radaraddon.json", '"embeddium.MixinEmbeddiumShipRebuildOrder",', ""),
    ("hard VS import", "ShipRenderHealClient.java", "import com.yourname.radaraddon.vs2.VsPhysics;",
     "import com.yourname.radaraddon.vs2.VsPhysics;\nimport org.valkyrienskies.mod.common.VSGameUtilsKt;"),
    ("nested data type", "ShipRenderHealClient.java", "    private ShipRenderHealClient() {}",
     "    private ShipRenderHealClient() {}\n    record Tmp(int a) {}"),
    ("global allChanged", "ShipRenderHealClient.java", "renderer.setSectionDirty(cx, sy, cz);", "renderer.allChanged();"),
    ("FakeLevel guard after ship list", "ShipRenderHealClient.java", "if (!VsPhysics.isLiveLevel(level)) return;\n", ""),
    ("swallowed tick exception", "ShipRenderHealClient.java",
     'RadarAddonLog.warn("[VSR] ship render heal tick failed (logged once)", t);', ""),
    ("server-side subscriber", "ShipRenderHealClient.java", "value = Dist.CLIENT)", ")"),
    ("network send", "ShipRenderHealCommands.java", "int[] r = ShipRenderHealClient.redrawNear(radius);",
     "int[] r = ShipRenderHealClient.redrawNear(radius); RadarAddonNetwork.CHANNEL.sendToServer(null);"),
    ("OP-gated command", "ShipRenderHealCommands.java", '.then(Commands.literal("ship_redraw")',
     '.requires(s -> s.hasPermission(2)).then(Commands.literal("ship_redraw")'),
]


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--jdk")
    args = ap.parse_args()
    jdk = args.jdk or os.environ.get("JAVA_HOME")
    suffix = ".exe" if os.name == "nt" else ""
    javac = str(Path(jdk) / "bin" / ("javac" + suffix)) if jdk else shutil.which("javac")
    if not javac or not Path(javac).is_file():
        ap.error("No javac found; supply --jdk pointing to JDK 17 or newer")
    java = str(Path(javac).with_name("java" + suffix))

    vsr, others = load_sources()
    failures = 0

    print("== java: schedule, caps, radius, probe fallbacks")
    if not java_group(javac, java, vsr):
        print("FAIL java group")
        failures += 1

    print("== source contracts")
    errs = contract_errors(vsr, others)
    for e in errs:
        print("FAIL", e)
    failures += len(errs)
    if not errs:
        print("OK contracts (%d vsr files, %d other referencing files)" % (len(vsr), len(others)))

    print("== mutation checks (each must be caught)")
    for label, fname, old, new in JAVA_MUTANTS:
        if old not in vsr[fname]:
            print("FAIL mutant anchor missing:", label)
            failures += 1
            continue
        mutated = dict(vsr)
        mutated[fname] = vsr[fname].replace(old, new, 1)
        caught = not java_group(javac, java, mutated, quiet=True)
        print(("OK caught " if caught else "FAIL survived ") + label)
        failures += 0 if caught else 1
    for label, fname, old, new in CONTRACT_MUTANTS:
        if old not in vsr[fname]:
            print("FAIL mutant anchor missing:", label)
            failures += 1
            continue
        mutated = dict(vsr)
        mutated[fname] = vsr[fname].replace(old, new, 1)
        caught = bool(contract_errors(mutated, others))
        print(("OK caught " if caught else "FAIL survived ") + label)
        failures += 0 if caught else 1

    if failures:
        print("FAILED", failures)
        sys.exit(1)
    print("ALL PASSED")


if __name__ == "__main__":
    main()
