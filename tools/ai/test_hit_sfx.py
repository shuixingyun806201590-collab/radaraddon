"""SFX-HIT-1 (docs/ai/tasks/2026-11-17-sfx-hit1-impact-audio.md, acceptance 1a-1g, 2, 4 + review L7 extras): offline tests.

Compiles the REAL pure classes from src/main/java/com/yourname/radaraddon/sfx/hit/ (no Minecraft types) with a Java
test main and runs it.
  (default)  : checks on the working tree + source contract (acceptance 4) -> all must pass
  --mutate   : apply each source mutation to a copy, recompile, run -> every mutation must be KILLED
  --only=NAME: run just the mutation(s) whose name contains NAME and print the failing checks (regression demo)
Offline harness only: "harness passes", never "game verified".
"""
import os
import re
import shutil
import subprocess
import sys
import tempfile

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
SRC = os.path.join(ROOT, "src", "main", "java", "com", "yourname", "radaraddon")
PKG = os.path.join(SRC, "sfx", "hit")
PURE = ["HitSfxKind.java", "HitSfxMaterial.java", "HitSfxCaliber.java", "HitSfxLayer.java", "HitSfxOutcome.java",
        "HitSfxRules.java", "HitSfxEvent.java", "HitSfxThrottle.java", "HitSfxShotGate.java", "HitSfxClientGate.java",
        "HitSfxCallTag.java", "HitSfxMute.java", "HitSfxMuteContext.java", "HitSfxFallback.java", "HitSfxFallbackSound.java"]

HARNESS = r'''
import com.yourname.radaraddon.sfx.hit.*;
import java.util.*;

public class HitSfxChecks {
  static int pass, fail;
  static void ok(boolean c, String m){ if(c) pass++; else { fail++; System.out.println("FAIL " + m); } }
  static HitSfxEvent ev(HitSfxKind k, HitSfxMaterial m, HitSfxCaliber c, double x, double y, double z){ return new HitSfxEvent(k, m, c, 0, 1, x, y, z, 5f); }

  public static void main(String[] a){
    // 1a material
    ok(HitSfxRules.material("METAL", false, false, false) == HitSfxMaterial.STEEL, "1a METAL steel");
    ok(HitSfxRules.material("ANVIL", false, false, false) == HitSfxMaterial.STEEL, "1a ANVIL steel");
    ok(HitSfxRules.material("STONE", false, true, false) == HitSfxMaterial.STEEL, "1a sparkTag steel");
    ok(HitSfxRules.material("WOOD", false, false, false) == HitSfxMaterial.WOOD, "1a WOOD wood");
    ok(HitSfxRules.material("STEM", false, false, false) == HitSfxMaterial.WOOD, "1a STEM wood");
    ok(HitSfxRules.material("OTHER", false, false, true) == HitSfxMaterial.WOOD, "1a logOrPlanks wood");
    for (String e : new String[]{"GRASS","GRAVEL","SAND","MUD","SNOW"}) ok(HitSfxRules.material(e, false, false, false) == HitSfxMaterial.EARTH, "1a " + e + " earth");
    ok(HitSfxRules.material("METAL", true, true, true) == HitSfxMaterial.WATER, "1a water wins");
    ok(HitSfxRules.material("STONE", false, false, false) == HitSfxMaterial.CONCRETE, "1a STONE concrete");
    ok(HitSfxRules.material("DEEPSLATE", false, false, false) == HitSfxMaterial.CONCRETE, "1a DEEPSLATE concrete");
    ok(HitSfxRules.material("SOMETHING_NEW", false, false, false) == HitSfxMaterial.CONCRETE, "1a unknown concrete");
    ok(HitSfxRules.material(null, false, false, false) == HitSfxMaterial.CONCRETE, "1a null concrete");
    // 1b outcome mapping
    ok(HitSfxRules.kind(HitSfxOutcome.BOUNCE, HitSfxMaterial.STEEL) == HitSfxKind.RICOCHET, "1b steel bounce");
    ok(HitSfxRules.kind(HitSfxOutcome.PENETRATE, HitSfxMaterial.STEEL) == HitSfxKind.PENETRATE, "1b steel pen");
    ok(HitSfxRules.kind(HitSfxOutcome.STOP, HitSfxMaterial.STEEL) == HitSfxKind.NONPEN, "1b steel stop");
    for (HitSfxMaterial m : new HitSfxMaterial[]{HitSfxMaterial.WOOD, HitSfxMaterial.EARTH, HitSfxMaterial.WATER, HitSfxMaterial.CONCRETE})
      for (HitSfxOutcome o : HitSfxOutcome.values()) ok(HitSfxRules.kind(o, m) == HitSfxKind.SURFACE, "1b " + m + " " + o + " surface");
    ok(HitSfxOutcome.of("BOUNCE") == HitSfxOutcome.BOUNCE && HitSfxOutcome.of("PENETRATE") == HitSfxOutcome.PENETRATE && HitSfxOutcome.of("x") == HitSfxOutcome.STOP, "1b CBC names");
    ok(HitSfxRules.autocannonOutcome(HitSfxOutcome.STOP, true, true, true) == HitSfxOutcome.PENETRATE, "1b autocannon broke = pen");
    ok(HitSfxRules.autocannonOutcome(HitSfxOutcome.STOP, true, true, false) == HitSfxOutcome.STOP, "1b autocannon intact = stop");
    ok(HitSfxRules.autocannonOutcome(HitSfxOutcome.BOUNCE, true, true, true) == HitSfxOutcome.BOUNCE, "1b autocannon bounce stays");
    ok(HitSfxRules.autocannonOutcome(HitSfxOutcome.STOP, false, true, true) == HitSfxOutcome.STOP, "N1 fuzed (flak) block gone = still stop");
    ok(HitSfxRules.cbcCaliber(true, false) == HitSfxCaliber.LARGE && HitSfxRules.cbcCaliber(false, false) == HitSfxCaliber.MEDIUM
       && HitSfxRules.cbcCaliber(false, true) == HitSfxCaliber.SMALL, "1b calibre classes");
    // 1c layers both sides of every bound, gain never increases with distance
    double[][] imp = {{24,64,128},{48,160,320},{96,320,640}};
    double[][] fly = {{3,8,16},{4,12,24},{6,20,48}};
    HitSfxLayer[] order = {HitSfxLayer.NEAR, HitSfxLayer.MID, HitSfxLayer.FAR, HitSfxLayer.NONE};
    for (HitSfxCaliber c : HitSfxCaliber.values()) {
      for (int i = 0; i < 3; i++) {
        double b = imp[c.ordinal()][i];
        ok(HitSfxRules.layer(HitSfxKind.NONPEN, c, b - 0.1) == order[i], "1c " + c + " impact below " + b);
        ok(HitSfxRules.layer(HitSfxKind.NONPEN, c, b + 0.1) == order[i + 1], "1c " + c + " impact above " + b);
        double f = fly[c.ordinal()][i];
        ok(HitSfxRules.layer(HitSfxKind.FLYBY_SUPER, c, f - 0.05) == order[i], "1c " + c + " flyby below " + f);
        ok(HitSfxRules.layer(HitSfxKind.FLYBY_SUPER, c, f + 0.05) == order[i + 1], "1c " + c + " flyby above " + f);
      }
      for (HitSfxKind k : HitSfxKind.values()) {
        float prev = 2f; boolean mono = true;
        double top = HitSfxRules.maxRange(k, c) + 5;
        for (double d = 0; d <= top; d += top / 400) { float g = HitSfxRules.gain(k, c, d, 1); if (g > prev + 1e-6f) mono = false; prev = g; }
        ok(mono, "1c gain monotone " + k + " " + c);
        ok(HitSfxRules.gain(k, c, top, 1) == 0f, "1c gain 0 beyond range " + k + " " + c);
        ok(HitSfxRules.gain(k, c, 0.5, 1) > 0.3f && HitSfxRules.gain(k, c, 0.5, 255) <= 1f, "1c gain near audible and <= 1 " + k + " " + c);
      }
    }
    ok(HitSfxRules.layer(HitSfxKind.NONPEN, HitSfxCaliber.LARGE, 95.9) == HitSfxLayer.NEAR && HitSfxRules.layer(HitSfxKind.NONPEN, HitSfxCaliber.LARGE, 96.1) == HitSfxLayer.MID
       && HitSfxRules.layer(HitSfxKind.NONPEN, HitSfxCaliber.LARGE, 639.9) == HitSfxLayer.FAR && HitSfxRules.layer(HitSfxKind.NONPEN, HitSfxCaliber.LARGE, 640.1) == HitSfxLayer.NONE, "1c card example LARGE");
    ok(HitSfxRules.layer(HitSfxKind.NONPEN, HitSfxCaliber.LARGE, Double.NaN) == HitSfxLayer.NONE, "1c NaN none");
    // L7 delay boundaries (17 blocks/tick)
    ok(HitSfxRules.delayTicks(0) == 0 && HitSfxRules.delayTicks(8.4) == 0 && HitSfxRules.delayTicks(8.6) == 1 && HitSfxRules.delayTicks(170) == 10, "L7 delayTicks");
    // 1d flyby: speed of sound 5 blocks/tick, far bound, already past
    ok(HitSfxRules.flybyKind(4.99) == HitSfxKind.FLYBY_SUB && HitSfxRules.flybyKind(5.0) == HitSfxKind.FLYBY_SUPER, "1d speed of sound");
    ok(Math.abs(HitSfxRules.passDistance(0,0,3, -5,0,0, 5,0,0) - 3.0) < 1e-9, "1d pass distance 3");
    ok(HitSfxRules.flyby(0,0,3, -5,0,0, 5,0,0, 10, HitSfxCaliber.MEDIUM) == HitSfxLayer.NEAR, "1d medium 3 blocks near");
    ok(HitSfxRules.flyby(0,0,30, -5,0,0, 5,0,0, 10, HitSfxCaliber.MEDIUM) == HitSfxLayer.NONE, "1d medium 30 blocks none");
    ok(HitSfxRules.flyby(0,0,30, -5,0,0, 5,0,0, 10, HitSfxCaliber.LARGE) == HitSfxLayer.FAR, "1d large 30 blocks far");
    ok(HitSfxRules.flyby(0,0,3, 5,0,0, 15,0,0, 10, HitSfxCaliber.MEDIUM) == HitSfxLayer.NONE, "1d already past");
    ok(HitSfxRules.flyby(0,0,3, -15,0,0, -5,0,0, 10, HitSfxCaliber.MEDIUM) == HitSfxLayer.NONE, "1d not yet there");
    ok(HitSfxRules.flyby(0,0,3, 1,0,0, 1,0,0, 10, HitSfxCaliber.MEDIUM) == HitSfxLayer.NONE, "1d empty segment");
    // event names match the asset set
    ok("hit_ricochet_large_near".equals(HitSfxRules.eventName(HitSfxKind.RICOCHET, HitSfxCaliber.LARGE, HitSfxMaterial.STEEL, HitSfxLayer.NEAR)), "name rico");
    ok("hit_surface_small_wood_far".equals(HitSfxRules.eventName(HitSfxKind.SURFACE, HitSfxCaliber.SMALL, HitSfxMaterial.WOOD, HitSfxLayer.FAR)), "name surface");
    ok("flyby_medium_super_mid".equals(HitSfxRules.eventName(HitSfxKind.FLYBY_SUPER, HitSfxCaliber.MEDIUM, HitSfxMaterial.STEEL, HitSfxLayer.MID)), "name flyby");
    ok(HitSfxRules.eventName(HitSfxKind.NONPEN, HitSfxCaliber.MEDIUM, HitSfxMaterial.STEEL, HitSfxLayer.NONE) == null, "name none");
    // Vehicle domains choose independent banks. Generic surfaces and flybys retain their own events.
    Set<String> vehicleKeys = new HashSet<>();
    for (int domain : new int[]{HitSfxRules.GROUND, HitSfxRules.AIRFRAME}) {
      String type = domain == HitSfxRules.GROUND ? "ground" : "air";
      for (HitSfxKind result : new HitSfxKind[]{HitSfxKind.NONPEN, HitSfxKind.RICOCHET, HitSfxKind.PENETRATE})
        for (HitSfxCaliber bore : HitSfxCaliber.values())
          for (HitSfxLayer layer : new HitSfxLayer[]{HitSfxLayer.NEAR, HitSfxLayer.MID, HitSfxLayer.FAR}) {
            String key = HitSfxRules.armorEvent(domain,result,bore,layer);
            String expected = "armor_hit_" + type + "_" + result.name().toLowerCase(Locale.ROOT) + "_" + bore.id() + "_" + layer.id();
            ok(expected.equals(key) && vehicleKeys.add(key), "vehicle route " + expected);
          }
      for (HitSfxKind kind : new HitSfxKind[]{HitSfxKind.SURFACE, HitSfxKind.FLYBY_SUB, HitSfxKind.FLYBY_SUPER})
        ok(HitSfxRules.armorEvent(domain,kind,HitSfxCaliber.SMALL,HitSfxLayer.NEAR)==null, "vehicle excludes " + kind);
    }
    ok(vehicleKeys.size()==54, "two domains x three outcomes x three bores x three layers");
    // 1e throttle
    HitSfxThrottle t = new HitSfxThrottle();
    for (int i = 0; i < 100; i++) t.add(ev(HitSfxKind.NONPEN, HitSfxMaterial.STEEL, HitSfxCaliber.MEDIUM, 10.2, 64.5, 10.7));
    List<HitSfxEvent> out = t.drain();
    ok(out.size() == 1 && out.get(0).count() == 100, "1e 100 same-cell hits -> 1 x100");
    ok(t.drain().isEmpty(), "1e drain empties");
    for (int i = 0; i < 100; i++) t.add(ev(HitSfxKind.SURFACE, HitSfxMaterial.EARTH, HitSfxCaliber.SMALL, i * 3, 64, 0));
    for (int i = 0; i < 100; i++) t.add(ev(HitSfxKind.PENETRATE, HitSfxMaterial.STEEL, HitSfxCaliber.LARGE, i * 3, 70, 0));
    out = t.drain();
    boolean allTop = true; for (HitSfxEvent e : out) allTop &= e.kind == HitSfxKind.PENETRATE && e.caliber == HitSfxCaliber.LARGE;
    ok(out.size() == 48 && allTop, "1e 200 cells -> 48, all highest priority");
    ok(t.pending() == 0, "1e pending 0 after drain");
    t.add(ev(HitSfxKind.NONPEN, HitSfxMaterial.STEEL, HitSfxCaliber.MEDIUM, 10, 64, 10));
    t.add(ev(HitSfxKind.NONPEN, HitSfxMaterial.STEEL, HitSfxCaliber.MEDIUM, 10, 80, 10));
    ok(t.drain().size() == 2, "1e different height = different cell");
    HitSfxEvent big = new HitSfxEvent(HitSfxKind.NONPEN, HitSfxMaterial.STEEL, HitSfxCaliber.MEDIUM, 0, 250, 0, 0, 0, 1f);
    t.add(big); t.add(new HitSfxEvent(HitSfxKind.NONPEN, HitSfxMaterial.STEEL, HitSfxCaliber.MEDIUM, 0, 250, 0, 0, 0, 1f));
    ok(t.drain().get(0).count() == 255, "1e count capped 255");
    for (int domain : new int[]{0,1,2}) {
      int tagged=HitSfxEvent.tag(HitSfxEvent.ORIGIN_TURRET,domain);
      ok(tagged==(domain<<6 | HitSfxEvent.ORIGIN_TURRET), "wire domain " + domain);
      for (int i=0; i<2; i++) t.add(new HitSfxEvent(HitSfxKind.NONPEN,HitSfxMaterial.STEEL,HitSfxCaliber.SMALL,tagged,1,10,20,30,1f));
    }
    out=t.drain();
    ok(out.size()==3 && out.stream().allMatch(e -> e.count()==2 && e.origin==HitSfxEvent.ORIGIN_TURRET), "merge by domain and preserve fallback");
    // 1f client gate
    HitSfxClientGate g = new HitSfxClientGate();
    int played = 0; for (int i = 0; i < 40; i++) if (g.allowPlay(HitSfxKind.NONPEN, i * 10, 0, 0, 100)) played++;
    ok(played == 16, "1f 40 in one tick -> 16 (got " + played + ")");
    g.clear();
    ok(g.allowPlay(HitSfxKind.RICOCHET, 1, 1, 1, 200), "1f first plays");
    ok(!g.allowPlay(HitSfxKind.RICOCHET, 2, 2, 2, 201) && !g.allowPlay(HitSfxKind.RICOCHET, 2, 2, 2, 203), "1f same cell within 3 ticks no");
    ok(g.allowPlay(HitSfxKind.RICOCHET, 2, 2, 2, 204), "1f 4th tick plays");
    ok(g.allowPlay(HitSfxKind.PENETRATE, 2, 2, 2, 204), "1f other kind same cell plays");
    g.clear(); played = 0;
    for (int i = 0; i < 30; i++) if (g.allowPlay(HitSfxKind.NONPEN, i * 10, 0, 0, 500)) played++;   // received over many ticks, all start at 500
    ok(played == 16, "R4 delayed hits starting in one tick capped at 16 (got " + played + ")");
    ok(g.allowPlay(HitSfxKind.NONPEN, 999, 0, 0, 501), "R4 next tick has room");
    ok(g.firstFlyby(7) && !g.firstFlyby(7) && g.firstFlyby(8), "1f flyby once per round");
    for (int i = 0; i < 1000; i++) g.firstFlyby(1000 + i);
    ok(g.flybyTableSize() <= HitSfxClientGate.FLYBY_CAP, "L4 flyby table capped");
    g.forgetEntity(1999); ok(g.firstFlyby(1999), "L4 forget entity");
    g.clear(); played=0;
    for (int i=0;i<24;i++) if(g.allowArmor(i%2+1,HitSfxKind.NONPEN,(i/2)*8,0,0,900)) played++;
    ok(played==6, "vehicle sources share six arrivals");
    ok(!g.allowArmor(2,HitSfxKind.NONPEN,0,0,0,903), "air and ground both admitted in one cell, then quiet");
    ok(g.allowPlay(HitSfxKind.FLYBY_SUPER,1,0,0,900), "other sounds retain space");
    // 1g shot gate
    HitSfxShotGate s = new HitSfxShotGate();
    ok(s.allow("ow", 5, HitSfxKind.PENETRATE, 8, 10), "1g pen reported");
    ok(!s.allow("ow", 5, HitSfxKind.SURFACE, 8, 11) && !s.allow("ow", 5, HitSfxKind.SURFACE, 8, 13), "1g surface 1-3 ticks after pen quiet");
    ok(s.allow("ow", 5, HitSfxKind.SURFACE, 8, 14), "1g 4th tick reported");
    ok(!s.allow("ow", 6, HitSfxKind.SURFACE, 0.9, 20) && s.allow("ow", 6, HitSfxKind.SURFACE, 1.1, 20), "1g speed 0.9 dropped, 1.1 reported");
    ok(s.allow("ow", 9, HitSfxKind.SURFACE, 8, 11), "1g another round unaffected");
    ok(s.allow("nether", 5, HitSfxKind.SURFACE, 8, 15), "1g key has the dimension");
    ok(s.allow("ow", 5, HitSfxKind.RICOCHET, 8, 15), "1g non-surface not gated by the quiet window");
    // r7 (user 11-18): one per round per tick; after a main hit only the first landing; surface-first rounds: hit + first landing
    HitSfxShotGate q = new HitSfxShotGate();
    ok(q.allow("ow", 1, HitSfxKind.PENETRATE, 8, 100) && !q.allow("ow", 1, HitSfxKind.PENETRATE, 8, 100) && !q.allow("ow", 1, HitSfxKind.NONPEN, 8, 100), "r7 one per round per tick");
    ok(q.allow("ow", 1, HitSfxKind.SURFACE, 6, 110), "r7 first landing after penetration kept");
    ok(!q.allow("ow", 1, HitSfxKind.SURFACE, 6, 120) && !q.allow("ow", 1, HitSfxKind.SURFACE, 6, 130), "r7 later skips silent");
    ok(q.allow("ow", 1, HitSfxKind.RICOCHET, 6, 140) && q.allow("ow", 1, HitSfxKind.SURFACE, 6, 150) && !q.allow("ow", 1, HitSfxKind.SURFACE, 6, 160), "r7 new main hit gets its own first landing");
    ok(q.allow("ow", 2, HitSfxKind.SURFACE, 6, 100) && q.allow("ow", 2, HitSfxKind.SURFACE, 6, 110) && !q.allow("ow", 2, HitSfxKind.SURFACE, 6, 120), "r7 dirt wall + first landing, then silent");
    ok(q.allow("ow", 3, HitSfxKind.FLYBY_SUPER, 6, 100) && q.allow("ow", 3, HitSfxKind.PENETRATE, 6, 101), "r7 flyby is not a main hit and does not block one");
    s.prune(1000); ok(s.size() == 0, "1g prune");
    s.allow("ow", 1, HitSfxKind.NONPEN, 5, 1); s.allow("nether", 1, HitSfxKind.NONPEN, 5, 1); s.clearDimension("ow"); ok(s.size() == 1, "1g clear dimension");
    // L7 call tag
    HitSfxCallTag.clear();
    ok(HitSfxCallTag.take(HitSfxOutcome.BOUNCE, HitSfxMaterial.STEEL) == HitSfxKind.RICOCHET, "L7 tag default");
    HitSfxCallTag.skip(); ok(HitSfxCallTag.take(HitSfxOutcome.PENETRATE, HitSfxMaterial.STEEL) == null, "L7 tag skip");
    ok(HitSfxCallTag.state() == HitSfxCallTag.DEFAULT, "L7 tag cleared after take");
    HitSfxCallTag.force(HitSfxKind.PENETRATE); ok(HitSfxCallTag.take(HitSfxOutcome.STOP, HitSfxMaterial.STEEL) == HitSfxKind.PENETRATE, "L7 tag force");
    HitSfxCallTag.force(HitSfxKind.PENETRATE); ok(HitSfxCallTag.take(HitSfxOutcome.STOP, HitSfxMaterial.EARTH) == HitSfxKind.SURFACE, "L7 tag force non-steel surface");
    // L7 mute truth table + context
    ok(HitSfxMute.cbcHitSound(true, true, "createbigcannons") && HitSfxMute.cbcHitSound(true, true, "cbcmoreshells") && HitSfxMute.cbcHitSound(true, true, "radaraddon"), "L7 mute ours");
    ok(!HitSfxMute.cbcHitSound(false, true, "createbigcannons") && !HitSfxMute.cbcHitSound(true, false, "createbigcannons"), "L7 mute needs enabled && replace");
    ok(!HitSfxMute.cbcHitSound(true, true, "othermod") && !HitSfxMute.cbcHitSound(true, true, null), "L7 mute other / unknown no");
    HitSfxMuteContext.enter("createbigcannons", true); ok("createbigcannons".equals(HitSfxMuteContext.namespace()) && HitSfxMuteContext.replaced(), "M8 context set");
    HitSfxMuteContext.exit(); ok(HitSfxMuteContext.namespace() == null && !HitSfxMuteContext.replaced(), "M8 context cleared");
    HitSfxMuteContext.enter("createbigcannons", false); ok(!HitSfxMuteContext.replaced(), "8.8 non-water liquid not replaced"); HitSfxMuteContext.exit();
    // L7 fallback table
    HitSfxFallbackSound fs = HitSfxFallback.of(HitSfxEvent.ORIGIN_TURRET, HitSfxKind.RICOCHET);
    ok(fs != null && fs.id.equals("minecraft:block.anvil.land") && fs.volume == 3.0f && fs.pitch == 1.7f, "L7 fallback turret ricochet");
    fs = HitSfxFallback.of(HitSfxEvent.ORIGIN_TURRET, HitSfxKind.PENETRATE);
    ok(fs != null && fs.volume == 4.0f && fs.pitch == 0.55f, "L7 fallback turret hit");
    ok(HitSfxFallback.of(HitSfxEvent.ORIGIN_SOLDIER, HitSfxKind.FLYBY_SUPER) != null, "L7 fallback soldier flyby");
    ok(HitSfxFallback.of(HitSfxEvent.ORIGIN_GENERIC, HitSfxKind.PENETRATE) == null, "L7 fallback generic none");
    System.out.println("CHECKS pass=" + pass + " fail=" + fail);
    System.exit(fail == 0 ? 0 : 1);
  }
}
'''

MUTATIONS = [
    ("armor-merged-domains", "HitSfxThrottle.java", "e.taggedOrigin()", "e.origin"),
    ("armor-cap-seven", "HitSfxClientGate.java", "ARMOR_PER_TICK = 6;", "ARMOR_PER_TICK = 7;"),
    ("material-gravel-not-earth", "HitSfxRules.java", '"GRASS", "GRAVEL", "SAND"', '"GRASS", "SAND"'),
    ("bounce-maps-to-nonpen", "HitSfxRules.java", "case BOUNCE: return HitSfxKind.RICOCHET;", "case BOUNCE: return HitSfxKind.NONPEN;"),
    ("layer-bound-inclusive", "HitSfxRules.java", "if (distance < b[0]) return HitSfxLayer.NEAR;", "if (distance <= b[0] + 0.2) return HitSfxLayer.NEAR;"),
    ("speed-of-sound-6", "HitSfxRules.java", "SPEED_OF_SOUND_BPT = 5.0;", "SPEED_OF_SOUND_BPT = 6.0;"),
    ("throttle-key-without-y", "HitSfxThrottle.java", '+ (long) Math.floor(e.y / 2.0) + "|"', '+ "|"'),
    ("throttle-max-49", "HitSfxThrottle.java", "MAX_EVENTS_PER_TICK = 48;", "MAX_EVENTS_PER_TICK = 49;"),
    ("throttle-priority-reversed", "HitSfxThrottle.java", "all.sort(Comparator.comparingInt(HitSfxEvent::priority).reversed());", "all.sort(Comparator.comparingInt(HitSfxEvent::priority));"),
    ("client-gate-window-2", "HitSfxClientGate.java", "CELL_QUIET_TICKS = 3;", "CELL_QUIET_TICKS = 2;"),
    ("client-gate-cap-17", "HitSfxClientGate.java", "MAX_PLAY_PER_TICK = 16;", "MAX_PLAY_PER_TICK = 17;"),
    ("client-gate-counts-receive-tick", "HitSfxClientGate.java", "int n = playedAt.getOrDefault(playTick, 0);", "int n = 0;"),
    ("shot-gate-no-speed", "HitSfxShotGate.java", "if (speedBlocksPerTick < MIN_SURFACE_SPEED) return false;", ""),
    ("shot-gate-many-per-tick", "HitSfxShotGate.java", "if (r != null && r[0] == tick) return false;", ""),
    ("shot-gate-every-landing", "HitSfxShotGate.java", "if (r[3] == 1 ? r[2] >= SURFACE_AFTER_MAIN : r[1] >= SURFACE_MAX) return false;", ""),
    ("shot-gate-no-new-landing-after-main", "HitSfxShotGate.java", "\t\t\tr[2] = 0;", ""),
    ("shot-gate-key-no-dimension", "HitSfxShotGate.java", 'return dimension + "#" + entityId;', 'return "#" + entityId;'),
    ("autocannon-never-pen", "HitSfxRules.java", "if (kineticRound && cbc == HitSfxOutcome.STOP && blockWasSolid && blockNowAir) return HitSfxOutcome.PENETRATE;", ""),
    ("fuzed-autocannon-counts-as-pen", "HitSfxRules.java", "if (kineticRound && cbc == HitSfxOutcome.STOP", "if (cbc == HitSfxOutcome.STOP"),
    ("gain-grows-with-distance", "HitSfxRules.java", "double fall = 1.0 - distance / maxRange(kind, c);", "double fall = distance / maxRange(kind, c);"),
    ("delay-wrong-speed", "HitSfxRules.java", "DELAY_BLOCKS_PER_TICK = 17.0;", "DELAY_BLOCKS_PER_TICK = 20.0;"),
    ("calltag-not-cleared", "HitSfxCallTag.java", "\t\t} finally {\n\t\t\tclear();\n\t\t}", "\t\t} finally {\n\t\t}"),
    ("mute-ignores-enabled", "HitSfxMute.java", "if (!enabled || !replaceCbcHitSounds || entityNamespace == null) return false;", "if (!replaceCbcHitSounds || entityNamespace == null) return false;"),
    ("flyby-counts-past-rounds", "HitSfxRules.java", "if (!(t > 0.0) || t > 1.0) return -1;", "if (!(t > -1.0) || t > 2.0) return -1;"),
]


def run(src_dir, label):
    tmp = tempfile.mkdtemp(prefix="hitsfx_")
    try:
        files = [os.path.join(src_dir, f) for f in PURE]
        with open(os.path.join(tmp, "HitSfxChecks.java"), "w") as f:
            f.write(HARNESS)
        env = dict(os.environ, JAVA_TOOL_OPTIONS="")
        r = subprocess.run(["javac", "-nowarn", "-encoding", "UTF-8", "-d", tmp] + files + [os.path.join(tmp, "HitSfxChecks.java")],
                           capture_output=True, text=True, env=env)
        if r.returncode != 0:
            return False, f"[{label}] COMPILE FAIL\n" + r.stderr
        r = subprocess.run(["java", "-cp", tmp, "HitSfxChecks"], capture_output=True, text=True, env=env)
        return r.returncode == 0, f"[{label}]\n" + r.stdout + r.stderr
    finally:
        shutil.rmtree(tmp, ignore_errors=True)


def mutated_copy(mut):
    name, fname, old, new = mut
    d = tempfile.mkdtemp(prefix="hitsfx_mut_")
    for f in PURE:
        shutil.copy(os.path.join(PKG, f), d)
    p = os.path.join(d, fname)
    s = open(p, encoding="utf-8").read()
    if old not in s:
        raise SystemExit(f"mutation {name}: anchor not found in {fname}")
    open(p, "w", encoding="utf-8").write(s.replace(old, new, 1))
    return d


def read(rel):
    with open(os.path.join(SRC, rel), encoding="utf-8") as f:
        return f.read()


def source_contract():
    """Acceptance 4 (supplementary to the tests above, not the only evidence)."""
    out = []
    mixins = ["mixin/cbc/MixinCannonProjectileHitSfx.java", "mixin/cbc/MixinCannonProjectileHitSfxFluid.java",
              "mixin/cbc/MixinBlockHitEffectSfxMute.java", "mixin/cbc/MixinBackupHitEffectSfxMute.java",
              "mixin/cbc/MixinCbcHitEffectContext.java"]
    for m in mixins:
        try:
            s = read(m)
        except FileNotFoundError:
            out.append("missing " + m)
            continue
        if re.search(r"^import\s+com\.yourname\.radaraddon", s, re.M) or "com.yourname.radaraddon.sfx" in s.replace('"com.yourname.radaraddon.sfx', ""):
            out.append(m + " hard-references radaraddon")
    main = read("network/RadarAddonNetwork.java")
    if not re.search(r'PROTOCOL(?:_VERSION)?\s*=\s*"393"', main):
        out.append("main protocol changed")
    regs = len(re.findall(r"\bregisterMessage\s*\(|\.messageBuilder\s*\(", main))
    if regs != 252:
        out.append("main channel message registrations %d != 252" % regs)
    ext = read("network/ExtNetwork.java")
    if 'PROTOCOL = "19"' not in ext:
        out.append("ext protocol changed")
    try:
        net = read("sfx/hit/HitSfxNetwork.java")
        if 'PROTOCOL = "4"' not in net:   # VFX-HIT-1 1 -> 2 (anchor, direction, normal), VFX-HIT-2 2 -> 3 (face, exit), 4 (origin domain bits)
            out.append("hitsfx protocol is not 4")
    except FileNotFoundError:
        out.append("missing sfx/hit/HitSfxNetwork.java")
    for path, version in (("cannon/seat/SeatCannonNetwork.java", "9"), ("tank/TankNetwork.java", "2")):
        if not re.search(r'\bVERSION\s*=\s*"' + version + '"', read(path)):
            out.append(path + " expected protocol " + version)
    for path in ("cannon/CannonImpactFx.java", "tank/client/TankAudio.java"):
        if "HitSfxClient.armor(" not in read(path):
            out.append(path + " bypasses the shared vehicle contact gate")
    # 11-17 real-game finding: two mixins on one target with the same @Unique static names share one field (the water
    # bridge never looked itself up); our mixins' members must not collide with any other mixin on the same target
    targets = {}
    mdir = os.path.join(SRC, "mixin", "cbc")
    for f in os.listdir(mdir):
        s = open(os.path.join(mdir, f), encoding="utf-8").read()
        t = re.search(r"@Mixin\(\s*(?:value\s*=\s*)?([A-Za-z_.]+)\.class", s)
        if t:
            targets.setdefault(t.group(1).split(".")[-1], []).append((f, set(re.findall(r"radar\$[A-Za-z]+", s))))
    for t, lst in targets.items():
        for f, names in lst:
            if f.replace(".java", "") not in [m.split("/")[-1].replace(".java", "") for m in mixins]:
                continue
            for g, other in lst:
                if g != f and names & other:
                    out.append("%s shares %s with %s on %s" % (f, sorted(names & other), g, t))
    for f in PURE:
        s = open(os.path.join(PKG, f), encoding="utf-8").read()
        if re.search(r"^import\s+net\.minecraft", s, re.M):
            out.append(f + " imports Minecraft (must stay pure)")
    # GRP-1 (user 11-18): the grapple hook strikes with a small-calibre sound, checked before the autocannon / LARGE fallback
    bridge = read("sfx/hit/HitSfxBridge.java")
    cal = bridge[bridge.find("static HitSfxCaliber caliber(Entity e)"):]
    hook = cal.find("instanceof com.yourname.radaraddon.grapple.GrappleHookProjectile")
    if hook < 0 or "return HitSfxCaliber.SMALL" not in cal[hook:hook + 200] or hook > cal.find("return HitSfxCaliber.LARGE"):
        out.append("HitSfxBridge.caliber: grapple hook is not SMALL ahead of the LARGE fallback")
    return out


def main():
    args = sys.argv[1:]
    only = next((x.split("=", 1)[1] for x in args if x.startswith("--only=")), None)
    if "--mutate" in args or only:
        killed = 0
        muts = [m for m in MUTATIONS if not only or only in m[0]]
        for m in muts:
            d = mutated_copy(m)
            try:
                good, text = run(d, m[0])
            finally:
                shutil.rmtree(d, ignore_errors=True)
            status = "SURVIVED" if good else "KILLED"
            killed += 0 if good else 1
            print(f"{status} {m[0]}")
            if only:
                print(text)
        print(f"MUTATIONS killed={killed}/{len(muts)}")
        sys.exit(0 if killed == len(muts) else 1)
    good, text = run(PKG, "working tree")
    print(text)
    bad = source_contract()
    print("SOURCE contract (acceptance 4): " + ("; ".join(bad) if bad else "ok"))
    sys.exit(0 if good and not bad else 1)


if __name__ == "__main__":
    main()
