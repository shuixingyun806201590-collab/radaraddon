"""PL-002 R4 / UI-002: compile the real RCWS screen rules, slew curve, text, tones and preferences.

Pure classes under client/rcws are compiled as-is with javac against a ForgeConfigSpec stub (in-memory
file), then each guard is shown to bite by patching the real source (mutation demos).
Usage: python tools/ai/test_rcws_screen_feel.py [--jdk <JDK 17+>]
"""
import os
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
RCWS = ROOT / 'src/main/java/com/yourname/radaraddon/client/rcws'
SCREEN = ROOT / 'src/main/java/com/yourname/radaraddon/client/screen/RcwsStationScreen.java'
REAL = ['RcwsStationKind', 'RcwsElement', 'RcwsAction', 'RcwsScreenRules', 'RcwsFeel', 'RcwsText',
        'RcwsCueLogic', 'RcwsPrefs', 'RcwsClientConfig']


def tool(name: str) -> str:
    """--jdk, then JAVA_HOME, then PATH; with or without .exe (W1/EW-10 convention)."""
    jdk = None
    if '--jdk' in sys.argv:
        jdk = sys.argv[sys.argv.index('--jdk') + 1]
    jdk = jdk or os.environ.get('JAVA_HOME')
    if jdk:
        for cand in (name, name + '.exe'):
            path = Path(jdk) / 'bin' / cand
            if path.exists():
                return str(path)
    found = shutil.which(name)
    if found:
        return found
    raise SystemExit('No ' + name + ' found; pass --jdk <JDK 17> or set JAVA_HOME')


FORGE_STUB = r'''
package net.minecraftforge.common;
import java.util.*;
/** In-memory stand-in: FILE plays the toml file; SETS counts writes. */
public class ForgeConfigSpec {
  public static boolean LOADED = false;
  public static final Map<String, Object> FILE = new LinkedHashMap<>();
  public static final Map<String, Object[]> DEFS = new LinkedHashMap<>();
  public static int SETS = 0;
  public boolean isLoaded() { return LOADED; }
  public static class ConfigValue<T> {
    final String path; final T def;
    ConfigValue(String path, T def) { this.path = path; this.def = def; }
    @SuppressWarnings("unchecked") public T get() { Object v = FILE.get(path); return v == null ? def : (T) v; }
    public void set(T value) { FILE.put(path, value); SETS++; }
  }
  public static class BooleanValue extends ConfigValue<Boolean> { BooleanValue(String p, Boolean d) { super(p, d); } }
  public static class IntValue extends ConfigValue<Integer> { IntValue(String p, Integer d) { super(p, d); } }
  public static class DoubleValue extends ConfigValue<Double> { DoubleValue(String p, Double d) { super(p, d); } }
  public static class Builder {
    private final Deque<String> stack = new ArrayDeque<>();
    private String path(String key) { List<String> parts = new ArrayList<>(stack); Collections.reverse(parts); parts.add(key); return String.join(".", parts); }
    public Builder push(String s) { stack.push(s); return this; }
    public Builder pop() { stack.pop(); return this; }
    public Builder comment(String c) { return this; }
    public BooleanValue define(String key, boolean def) { DEFS.put(path(key), new Object[]{def}); return new BooleanValue(path(key), def); }
    public IntValue defineInRange(String key, int def, int min, int max) { DEFS.put(path(key), new Object[]{def, min, max}); return new IntValue(path(key), def); }
    public DoubleValue defineInRange(String key, double def, double min, double max) { DEFS.put(path(key), new Object[]{def, min, max}); return new DoubleValue(path(key), def); }
    public ForgeConfigSpec build() { return new ForgeConfigSpec(); }
  }
}
'''

HARNESS = r'''
package com.yourname.radaraddon.client.rcws;
import java.util.*;
import net.minecraftforge.common.ForgeConfigSpec;
import static com.yourname.radaraddon.client.rcws.RcwsElement.*;
import static com.yourname.radaraddon.client.rcws.RcwsStationKind.*;

public class RcwsScreenFeelChecks {
  static int n;
  static void check(boolean c, String m) { if (!c) throw new AssertionError(m); n++; }
  static void eq(Object a, Object b, String m) { check(Objects.equals(a, b), m + ": " + a + " vs " + b); }
  static void near(double a, double b, double eps, String m) { check(Math.abs(a - b) <= eps, m + ": " + a + " vs " + b); }

  public static void main(String[] args) {
    table();
    rail();
    keys();
    slew();
    fov();
    text();
    cues();
    prefs();
    System.out.println("PASS " + n + " rcws screen feel checks");
  }

  // ---- per-station element table (UI-002 section 3 "三站差异") ----
  static void table() {
    // {element, MG, HEAVY, POD}; rail blocks are the same in both display modes.
    Object[][] rail = {
      {AMMO_BLOCK, true, true, true}, {MISSILE_BLOCK, false, true, false}, {MODE_BLOCK, false, true, true},
      {IFF_BLOCK, false, true, true}, {FOV_BLOCK, true, true, true}, {TRACK_BOX, false, true, true}, {LEAD, false, true, true}};
    RcwsStationKind[] kinds = {MG, HEAVY, POD};
    for (Object[] row : rail) for (int k = 0; k < 3; k++) for (boolean full : new boolean[]{true, false})
      eq(RcwsScreenRules.visible(kinds[k], (RcwsElement) row[0], full), row[k + 1], "station table " + row[0] + " " + kinds[k] + " full=" + full);
    for (RcwsElement e : new RcwsElement[]{AZIMUTH_LABELS, PITCH_LABELS, RANGE_MARKS, HULL_TEXT}) for (RcwsStationKind k : kinds) {
      check(RcwsScreenRules.visible(k, e, true), "full shows " + e);
      check(!RcwsScreenRules.visible(k, e, false), "compact hides " + e);
    }
    check(RcwsScreenRules.visible(MG, AMMO_BLOCK, false), "compact keeps the rail");
    check(!RcwsScreenRules.visible(null, AMMO_BLOCK, true), "null kind draws nothing");
    // actions per station: MG has no lock/laser/prox/missile; pod no missile.
    for (RcwsAction a : RcwsAction.values()) {
      boolean lockish = a == RcwsAction.LOCK || a == RcwsAction.LASER || a == RcwsAction.PROX;
      eq(RcwsScreenRules.has(MG, a), !(lockish || a == RcwsAction.MISSILE), "station table MG action " + a);
      eq(RcwsScreenRules.has(HEAVY, a), true, "station table HEAVY action " + a);
      eq(RcwsScreenRules.has(POD, a), a != RcwsAction.MISSILE, "station table POD action " + a);
    }
    eq(RcwsStationKind.of(false, false), MG, "kind mg");
    eq(RcwsStationKind.of(true, false), HEAVY, "kind heavy");
    eq(RcwsStationKind.of(true, true), POD, "kind pod");
    eq(RcwsStationKind.of(false, true), POD, "pod block wins");
    eq(MG.intervalTicks, 2, "mg interval");
    eq(HEAVY.intervalTicks, 10, "cannon interval");
    eq(MG.code + HEAVY.code + POD.code, "RCWS-MGRCWS-HPOD-C", "type codes");
  }

  // ---- right rail fits the feed height ----
  static void rail() {
    for (RcwsStationKind k : RcwsStationKind.values()) {
      int[] roomy = RcwsScreenRules.railHeights(k, 1000);
      int prev = -1;
      for (int avail = 40; avail <= 400; avail++) {
        int[] h = RcwsScreenRules.railHeights(k, avail);
        int total = RcwsScreenRules.railTotal(h);
        int minTotal = RcwsScreenRules.railTotal(RcwsScreenRules.railHeights(k, 0));
        if (avail >= minTotal) check(total <= avail, "rail fits " + k + " avail=" + avail + " total=" + total);
        check(total >= prev, "rail grows with room " + k + " " + avail);
        prev = total;
        for (int i = 0; i < h.length; i++) {
          boolean shown = RcwsScreenRules.visible(k, RcwsScreenRules.RAIL[i], true);
          if (!shown) eq(h[i], 0, "absent block takes no space " + k + " " + RcwsScreenRules.RAIL[i]);
          else check(h[i] >= RcwsScreenRules.RAIL_MIN[i] && h[i] <= RcwsScreenRules.RAIL_PREF[i], "block in [min,pref] " + k + " " + i + "=" + h[i]);
        }
      }
      for (int i = 0; i < roomy.length; i++)
        if (roomy[i] > 0) eq(roomy[i], RcwsScreenRules.RAIL_PREF[i], "roomy uses preferred " + k + " " + i);
    }
    // Smallest window (fitWindow minimum 360x220): title 14, two key lines, 2 px gap.
    int feedH = 220 - 14 - RcwsScreenRules.keyRowHeight(2) - 2;
    for (RcwsStationKind k : RcwsStationKind.values()) {
      int minTotal = RcwsScreenRules.railTotal(RcwsScreenRules.railHeights(k, 0));
      check(minTotal <= feedH, "rail fits the smallest window " + k + " " + minTotal + " > " + feedH);
    }
  }

  // ---- bottom key row ----
  static void keys() {
    eq(RcwsScreenRules.keyRow(MG, true).toString(), "[SLEW, FIRE, FOV, STAB, THERMAL, DISPLAY]", "mg key row");
    eq(RcwsScreenRules.keyRow(POD, true).toString(), "[SLEW, FIRE, FOV, LOCK, LASER, PROX, STAB, THERMAL, DISPLAY]", "pod key row");
    eq(RcwsScreenRules.keyRow(HEAVY, true).size(), RcwsAction.values().length, "heavy lists every key");
    for (RcwsStationKind k : RcwsStationKind.values())
      eq(RcwsScreenRules.keyRow(k, false).toString(), "[DISPLAY]", "compact key row " + k);
    eq(RcwsScreenRules.displayLabel(true), "精简显示", "display label full");
    eq(RcwsScreenRules.displayLabel(false), "完整显示", "display label compact");
    Random r = new Random(7);
    for (int t = 0; t < 400; t++) {
      int[] w = new int[2 + r.nextInt(10)];
      for (int i = 0; i < w.length; i++) w[i] = 20 + r.nextInt(60);
      int maxW = 90 + r.nextInt(300);
      int[][] at = RcwsScreenRules.wrapKeys(w, maxW);
      for (int i = 0; i < w.length; i++) {
        check(at[i][0] + w[i] <= maxW, "key row never cut " + i + " x=" + at[i][0] + " w=" + w[i] + " max=" + maxW);
        if (i > 0) check(at[i][1] > at[i - 1][1] || at[i][0] >= at[i - 1][0] + w[i - 1] + RcwsScreenRules.KEY_GAP, "key order / no overlap");
        if (i > 0 && at[i][1] > at[i - 1][1]) { eq(at[i][0], 0, "wrapped entry starts the line"); check(at[i - 1][0] + w[i - 1] + RcwsScreenRules.KEY_GAP + w[i] > maxW, "wrap only when needed"); }
      }
    }
    int[][] wide = RcwsScreenRules.wrapKeys(new int[]{500, 20}, 100);
    eq(wide[0][0], 0, "oversized entry alone at x=0");
    eq(wide[1][1], 1, "next entry on a new line");
    eq(RcwsScreenRules.keyLines(RcwsScreenRules.wrapKeys(new int[]{30, 30, 30}, 1000)), 1, "one line");
    eq(RcwsScreenRules.keyRowHeight(2), 28, "two-line row height");
  }

  // ---- WASD curve: accelerate while held, stop on release ----
  static void slew() {
    eq(RcwsFeel.axis(false, false), 0, "axis none");
    eq(RcwsFeel.axis(true, true), 0, "axis both cancel");
    eq(RcwsFeel.axis(true, false), -1, "axis neg");
    eq(RcwsFeel.axis(false, true), 1, "axis pos");
    int held = 0;
    for (int t = 1; t <= 5; t++) { held = RcwsFeel.nextHeld(held, 1); eq(held, t, "hold counts up"); }
    eq(RcwsFeel.nextHeld(held, -1), -1, "reversal restarts the ramp");
    eq(RcwsFeel.nextHeld(held, 0), 0, "release stops at once");
    eq(RcwsFeel.step(RcwsFeel.nextHeld(held, 0), 1.0F, 40.0F), 0.0F, "release stops: no coasting");
    eq(RcwsFeel.nextHeld(RcwsFeel.HELD_CAP, 1), RcwsFeel.HELD_CAP, "hold counter capped");
    eq(RcwsFeel.ramp(0), 0.0F, "ramp idle");
    near(RcwsFeel.ramp(1), RcwsFeel.RAMP_START, 1e-6, "tap is a fine nudge");
    near(RcwsFeel.ramp(RcwsFeel.RAMP_TICKS + 1), RcwsFeel.RAMP_TOP, 1e-6, "full rate after ramp");
    near(RcwsFeel.ramp(500), RcwsFeel.RAMP_TOP, 1e-6, "rate stays at top");
    for (int t = 1; t < 40; t++) check(RcwsFeel.ramp(t + 1) >= RcwsFeel.ramp(t), "ramp monotone " + t);
    check(RcwsFeel.ramp(-3) == RcwsFeel.ramp(3), "ramp symmetric in sign");
    // sign and size
    near(RcwsFeel.step(1, 1.0F, 40.0F), RcwsFeel.BASE_DEG_PER_TICK * RcwsFeel.RAMP_START, 1e-5, "first tick wide");
    near(RcwsFeel.step(-1, 1.0F, 40.0F), -RcwsFeel.BASE_DEG_PER_TICK * RcwsFeel.RAMP_START, 1e-5, "first tick negative");
    check(Math.abs(RcwsFeel.step(30, 0.4F, 4.0F)) < Math.abs(RcwsFeel.step(30, 0.4F, 40.0F)), "narrow view slews slower");
    check(Math.abs(RcwsFeel.step(30, 2.0F, 12.0F)) > Math.abs(RcwsFeel.step(30, 0.4F, 12.0F)), "sensitivity scales rate");
    near(RcwsFeel.fovScale(40.0F), 1.0, 1e-6, "wide scale 1");
    near(RcwsFeel.fovScale(4.0F), Math.sqrt(0.1), 1e-5, "nfov scale sqrt");
    near(RcwsFeel.fovScale(0.1F), RcwsFeel.FOV_SCALE_MIN, 1e-6, "scale floor");
    near(RcwsFeel.fovScale(Float.NaN), 1.0, 1e-6, "bad fov scale 1");
    // one second held at default sens, wide view: more than the old 0.5 s, bounded.
    float deg = 0; int h = 0;
    for (int t = 0; t < 20; t++) { h = RcwsFeel.nextHeld(h, 1); deg += RcwsFeel.step(h, RcwsFeel.SENS_DEFAULT, 40.0F); }
    check(deg > 20.0F && deg < 48.0F, "one second sweep " + deg);
    // sensitivity
    eq(RcwsFeel.sanitizeSens(Float.NaN), RcwsFeel.SENS_DEFAULT, "nan sens");
    eq(RcwsFeel.sanitizeSens(99.0F), RcwsFeel.SENS_MAX, "sens clamp hi");
    eq(RcwsFeel.sanitizeSens(-1.0F), RcwsFeel.SENS_MIN, "sens clamp lo");
    float s = 0.4F;
    for (int i = 0; i < 24; i++) s = RcwsFeel.nudgeSens(s, 1);
    near(s, 1.6, 1e-5, "24 notches up from 0.40 is 1.60 (no drift)");
    eq(RcwsFeel.nudgeSens(RcwsFeel.SENS_MAX, 3), RcwsFeel.SENS_MAX, "sens top");
    eq(RcwsFeel.nudgeSens(RcwsFeel.SENS_MIN, -3), RcwsFeel.SENS_MIN, "sens bottom");
    near(RcwsFeel.sensFraction(RcwsFeel.SENS_MIN), 0, 1e-6, "bar empty");
    near(RcwsFeel.sensFraction(RcwsFeel.SENS_MAX), 1, 1e-6, "bar full");
  }

  static void fov() {
    eq(RcwsFeel.FOV_DEG.length, 3, "three FOV steps");
    eq(RcwsFeel.FOV_NAME[0] + RcwsFeel.FOV_NAME[1] + RcwsFeel.FOV_NAME[2], "WFOVMFOVNFOV", "fov names");
    for (int i = 1; i < 3; i++) check(RcwsFeel.FOV_DEG[i] < RcwsFeel.FOV_DEG[i - 1], "fov narrows " + i);
    for (int i = 0; i < 3; i++) near(70.0 / RcwsFeel.zoomFor(i), RcwsFeel.FOV_DEG[i], 1e-4, "zoom gives fov " + i);
    check(RcwsFeel.zoomFor(0) >= 1.5F, "feed zoom floor 1.5 respected");
    eq(RcwsFeel.fovAfterScroll(0, 1), 1, "wheel up narrows");
    eq(RcwsFeel.fovAfterScroll(2, 1), 2, "clamp narrow");
    eq(RcwsFeel.fovAfterScroll(0, -1), 0, "clamp wide");
    eq(RcwsFeel.fovAfterScroll(9, -1), 1, "bad step clamped first");
    eq(RcwsFeel.fovDeg(-4), RcwsFeel.FOV_DEG[0], "fovDeg clamps");
    double acc = 0; int notches = 0;
    for (int i = 0; i < 10; i++) { acc += 0.25; int k = RcwsFeel.wholeNotches(acc); acc -= k; notches += k; }
    eq(notches, 2, "touch pad fractions accumulate");
    eq(RcwsFeel.wholeNotches(-1.7), -1, "toward zero");
    eq(RcwsFeel.wholeNotches(Double.NaN), 0, "nan wheel");
    eq(RcwsFeel.nextChannel(0), 1, "TV -> WHOT");
    eq(RcwsFeel.nextChannel(1), 2, "WHOT -> BHOT");
    eq(RcwsFeel.nextChannel(2), 0, "BHOT -> TV");
    eq(RcwsFeel.channel(false, true), 0, "TV regardless of polarity");
    eq(RcwsFeel.channel(true, true), 2, "black-hot channel");
    // range marks: flat fire (RcwsBallistics gravity 0) = even reference spacing; gravity = drop position.
    for (int i = 0; i < 3; i++) eq(RcwsFeel.rangeMarkOffset(i, 0.0, 400.0, 4.0, 180), 6 + i * 10, "flat-fire mark " + i);
    int a = RcwsFeel.rangeMarkOffset(0, 9.8, 100.0, 4.0, 180), b = RcwsFeel.rangeMarkOffset(1, 9.8, 100.0, 4.0, 180), c = RcwsFeel.rangeMarkOffset(2, 9.8, 100.0, 4.0, 180);
    check(a < b && b < c, "drop marks ordered");
    check(c > 26, "drop pushes far mark down");
  }

  static void text() {
    eq(RcwsText.bearing(47.2F), "047", "bearing");
    eq(RcwsText.bearing(-13F), "347", "negative bearing wraps");
    eq(RcwsText.bearing(359.6F), "000", "rounds to 360 -> 000");
    eq(RcwsText.bearing(Float.NaN), "---", "nan bearing");
    eq(RcwsText.elevation(2.4F), -2.4F, "minecraft pitch down is negative elevation");
    eq(RcwsText.elevation(0.0F), 0.0F, "no -0");
    eq(RcwsText.elevationLine(2.4F), "俯仰 -2.4°", "elevation line");
    eq(RcwsText.elevationLine(-30F), "俯仰 +30.0°", "elevation up");
    eq(RcwsText.relativeLine(47F), "相对船头 047°", "relative line");
    eq(RcwsText.scaleLabel(60), "+60", "scale +");
    eq(RcwsText.scaleLabel(0), "0", "scale 0");
    eq(RcwsText.scaleLabel(-90), "-90", "scale -");
    eq(RcwsText.lrf(1840), "LRF 1 840 m", "lrf grouped");
    eq(RcwsText.lrf(12), "LRF 12 m", "lrf short");
    eq(RcwsText.lrf(0), "LRF 0 m", "lrf zero");
    eq(RcwsText.lrf(1234567), "LRF 1 234 567 m", "lrf millions");
    eq(RcwsText.lrf(-1), "LRF ----", "lrf none");
    eq(RcwsText.channel(false, true), "TV", "tv");
    eq(RcwsText.channel(true, false), "WHOT", "whot");
    eq(RcwsText.channel(true, true), "BHOT", "bhot");
    eq(RcwsText.fov(2), "NFOV 4.0°", "fov line");
    eq(RcwsText.fov(0), "WFOV 40.0°", "wide line");
    eq(RcwsText.seconds(10), "0.5 s", "seconds");
    eq(RcwsText.seconds(-5), "0.0 s", "seconds floor");
    eq(RcwsText.reload(64), "装填 3.2 s", "reload");
    eq(RcwsText.gunReady(73, 0), "就绪", "ready");
    eq(RcwsText.gunReady(73, 6), "0.3 s", "cycling");
    eq(RcwsText.gunReady(0, 0), "无弹", "empty");
    eq(RcwsText.gunStatus(0, 4), "NO AMMO", "no ammo wins");
    eq(RcwsText.gunStatus(5, 4), "0.2 s", "reload status");
    eq(RcwsText.gunStatus(5, 0), "RDY", "rdy");
    eq(RcwsText.ofCap(100), "/ 100", "cap");
    eq(RcwsText.count(6, 8), "6 / 8", "count");
    eq(RcwsText.track(null, 7.2), "TRK 船 · 14 kn", "track fallback name");
    eq(RcwsText.track("驱逐舰03", -7.2), "TRK 驱逐舰03 · 14 kn", "track named");
    eq(RcwsText.track("x", Double.NaN), "TRK x · 0 kn", "track nan speed");
    eq(RcwsText.noSolution(true), "超射程", "out of range");
    eq(RcwsText.noSolution(false), "无解", "no solution");
    eq(RcwsText.subtitle(HEAVY, "驱逐舰 03"), "RCWS-H · 本船 驱逐舰 03", "heavy subtitle");
    eq(RcwsText.subtitle(MG, ""), "RCWS-MG", "mg subtitle no ship");
    eq(RcwsText.subtitle(POD, null), "POD-C · 从雷达座进入", "pod subtitle");
    eq(RcwsText.mode(RcwsAction.LOCK, true, false), "锁定 船", "mode lock");
    eq(RcwsText.mode(RcwsAction.LASER, true, false), "激光 照射", "mode laser");
    eq(RcwsText.mode(RcwsAction.PROX, false, false), "近炸 关", "mode prox off");
    eq(RcwsText.mode(RcwsAction.THERMAL, true, false), "热像 白热", "mode whot");
    eq(RcwsText.mode(RcwsAction.THERMAL, true, true), "热像 黑热", "mode bhot");
    eq(RcwsText.mode(null, true, true), "", "mode null");
    eq(new String(RcwsText.iffCells("", 421, false)), "0421", "iff set code");
    eq(new String(RcwsText.iffCells("", 0, false)), "----", "iff none");
    eq(new String(RcwsText.iffCells("42", 421, true)), "42--", "iff typing");
    eq(new String(RcwsText.iffCells("4x", 0, true)), "4---", "iff junk");
    eq(RcwsText.parseIff(" 0421 "), 421, "parse iff");
    eq(RcwsText.parseIff(""), 0, "parse blank");
    eq(RcwsText.parseIff("12a"), 0, "parse junk");
    eq(RcwsText.parseIff("12345"), 0, "parse too long");
    eq(RcwsText.sens(1.6F), "1.60", "sens text");
    eq(RcwsText.slewCap("W", "A", "S", "D"), "WASD", "slew cap default");
    eq(RcwsText.slewCap("Up", "Left", "Down", "Right"), "Up/Left/Down/Right", "slew cap long");
    eq(RcwsText.slewCap("W", null, "S", "D"), "W/?/S/D", "slew cap unbound");
  }

  static void cues() {
    RcwsCueLogic c = new RcwsCueLogic();
    eq(c.tick(77L, true).toString(), "[]", "opening on a live lock is silent");
    eq(c.tick(77L, true).toString(), "[]", "same state does not repeat");
    eq(c.tick(88L, true).toString(), "[LOCK]", "new target locks");
    eq(c.tick(0L, true).toString(), "[LOST]", "dropped lock is lost");
    eq(c.tick(5L, false).toString(), "[LOCK, LASER_OFF]", "lock + laser off same tick");
    c.userLock();
    eq(c.tick(0L, false).toString(), "[]", "operator unlock is silent");
    eq(c.tick(0L, true).toString(), "[LASER_ON]", "laser on");
    eq(c.tick(9L, true).toString(), "[LOCK]", "lock after unlock");
    c.userLock();
    for (int i = 0; i <= RcwsCueLogic.USER_WINDOW_TICKS; i++) c.tick(9L, true);
    eq(c.tick(0L, true).toString(), "[LOST]", "drop long after F is a loss");
    c.reset();
    eq(c.tick(0L, false).toString(), "[]", "reset primes again");
    eq(c.tick(-4L, false).toString(), "[]", "negative id is no lock");
  }

  static void prefs() {
    ForgeConfigSpec.FILE.clear(); ForgeConfigSpec.SETS = 0; ForgeConfigSpec.LOADED = false;
    eq(RcwsClientConfig.FILE, "radaraddon-rcws-client.toml", "config file name");
    check(RcwsClientConfig.SPEC != null, "spec built");
    eq(new TreeSet<>(ForgeConfigSpec.DEFS.keySet()).toString(),
        "[rcws.blackHot, rcws.cues, rcws.fovStep, rcws.fullHud, rcws.slewSens, rcws.thermal]", "config keys");
    eq(Arrays.toString(ForgeConfigSpec.DEFS.get("rcws.slewSens")), "[0.4, 0.05, 4.0]", "sens range literal");
    eq(Arrays.toString(ForgeConfigSpec.DEFS.get("rcws.fovStep")), "[0, 0, 2]", "fov range");
    near(RcwsPrefs.DEFAULT.sens(), 0.4, 1e-6, "default sens");
    eq(RcwsClientConfig.load(), RcwsPrefs.DEFAULT, "not loaded -> defaults");
    RcwsClientConfig.save(new RcwsPrefs(false, true, true, 2, 1.6F, false));
    eq(ForgeConfigSpec.SETS, 0, "not loaded -> no write");
    ForgeConfigSpec.LOADED = true;
    eq(RcwsClientConfig.load(), RcwsPrefs.DEFAULT, "empty file -> defaults");
    RcwsPrefs mine = new RcwsPrefs(false, true, true, 2, 1.6F, false);
    RcwsClientConfig.save(mine);
    RcwsPrefs back = RcwsClientConfig.load();
    eq(back.fullHud(), false, "round trip fullHud");
    eq(back.thermal(), true, "round trip thermal");
    eq(back.blackHot(), true, "round trip blackHot");
    eq(back.fovStep(), 2, "round trip fovStep");
    near(back.sens(), 1.6, 1e-6, "round trip sens");
    eq(back.cues(), false, "round trip cues");
    eq(ForgeConfigSpec.FILE.get("rcws.slewSens"), 1.6, "sens stored as two decimals");
    int sets = ForgeConfigSpec.SETS;
    RcwsClientConfig.save(back);
    eq(ForgeConfigSpec.SETS, sets, "unchanged prefs write nothing");
    RcwsClientConfig.save(back.withFovStep(0));
    eq(ForgeConfigSpec.SETS, sets + 1, "one change one write");
    eq(RcwsClientConfig.load().fovStep(), 0, "fov change saved");
    RcwsClientConfig.save(RcwsPrefs.DEFAULT.withSens(0.4F));
    eq(ForgeConfigSpec.FILE.get("rcws.slewSens"), 0.4, "0.4f stored as 0.4");
    // hand-edited junk is pulled back
    ForgeConfigSpec.FILE.put("rcws.fovStep", 7);
    ForgeConfigSpec.FILE.put("rcws.slewSens", 99.0);
    RcwsPrefs junk = RcwsClientConfig.load();
    eq(junk.fovStep(), 2, "fov junk clamped");
    eq(junk.sens(), RcwsFeel.SENS_MAX, "sens junk clamped");
    // channel helpers
    RcwsPrefs p = RcwsPrefs.DEFAULT;
    eq(p.withChannel(1).channel(), 1, "prefs whot");
    eq(p.withChannel(2).channel(), 2, "prefs bhot");
    RcwsPrefs tv = p.withChannel(2).withChannel(0);
    eq(tv.thermal(), false, "prefs tv");
    eq(tv.blackHot(), true, "tv keeps the chosen polarity");
    eq(p.withFovStep(-3).fovStep(), 0, "prefs fov clamp");
    eq(p.withFullHud(false).fullHud(), false, "prefs compact");
    eq(new RcwsPrefs(true, false, false, 5, Float.NaN, true).sanitized(), RcwsPrefs.DEFAULT.withFovStep(2), "sanitize");
  }
}
'''


def run_java(patches: dict) -> subprocess.CompletedProcess:
    with tempfile.TemporaryDirectory() as tmp:
        root = Path(tmp)
        sources = []
        stub = root / 'stub/net/minecraftforge/common/ForgeConfigSpec.java'
        stub.parent.mkdir(parents=True)
        stub.write_text(FORGE_STUB, encoding='utf-8')
        sources.append(stub)
        pkg = root / 'src/com/yourname/radaraddon/client/rcws'
        pkg.mkdir(parents=True)
        for name in REAL:
            text = (RCWS / (name + '.java')).read_text(encoding='utf-8')
            for old, new in patches.get(name, []):
                if old not in text:
                    raise SystemExit(f'demo patch did not match in {name}: {old}')
                text = text.replace(old, new, 1)
            path = pkg / (name + '.java')
            path.write_text(text, encoding='utf-8')
            sources.append(path)
        harness = pkg / 'RcwsScreenFeelChecks.java'
        harness.write_text(HARNESS, encoding='utf-8')
        sources.append(harness)
        out = root / 'out'
        javac = [tool('javac'), '-encoding', 'UTF-8', '-d', str(out), *[str(p) for p in sources]]
        compiled = subprocess.run(javac, capture_output=True, text=True, encoding='utf-8')
        if compiled.returncode != 0:
            return compiled
        return subprocess.run([tool('java'), '-Dfile.encoding=UTF-8', '-cp', str(out),
                               'com.yourname.radaraddon.client.rcws.RcwsScreenFeelChecks'],
                              capture_output=True, text=True, encoding='utf-8')


def expect_ok(result: subprocess.CompletedProcess):
    if result.returncode != 0 or 'PASS ' not in result.stdout:
        raise SystemExit(result.stdout + result.stderr)
    print(result.stdout.strip())


def expect_fail(result: subprocess.CompletedProcess, label: str, patches: dict):
    text = result.stdout + result.stderr
    if result.returncode == 0 or label not in text:
        raise SystemExit(f'demo did not fail {label}\n{text}')
    print(f'demo fail {label}  ({", ".join(patches)})')


def source_contracts():
    """The screen must route through the tested rules, keys and prefs (no literal-key bypass)."""
    screen = SCREEN.read_text(encoding='utf-8')
    for need in ('RcwsScreenRules.railHeights', 'RcwsScreenRules.keyRow', 'RcwsFeel.step(', 'RcwsFeel.nextHeld(',
                 'RcwsClientConfig.load()', 'RcwsClientConfig.save(', 'RcwsCues.tick(', 'RcwsKeys.SLEW_UP',
                 'RcwsFeel.zoomFor(', 'LaserPodFlirEffects.setBlackHot(savedBlackHot)', 'title.getString()'):
        if need not in screen:
            raise SystemExit('screen lost ' + need)
    for key in 'WASDFLRGTNH':
        if re.search(r'GLFW\.GLFW_KEY_' + key + r'\b', screen):
            raise SystemExit('screen still hard-codes key ' + key)
    # R2: WASD feeds the world-direction send; turret angles (op 0) are never sent; T drives server STB.
    for need in ('sendWorldAim(RcwsActionPacket.AIM_SLEW)', 'sendWorldAim(RcwsActionPacket.AIM_SETTLE)',
                 'send(RcwsActionPacket.STAB, stab ? 1.0F : 0.0F, 0.0F);\n        if (stab) {'):
        if need not in screen:
            raise SystemExit('screen lost R2 path ' + need)
    if re.search(r'send\(0\s*,', screen):
        raise SystemExit('screen sends obsolete op 0')
    for banned in ('zoom * factor', 'sens * 4.0F'):
        if banned in screen:
            raise SystemExit('screen still hard-codes ' + banned)
    mod = (ROOT / 'src/main/java/com/yourname/radaraddon/RadarAddonMod.java').read_text(encoding='utf-8')
    if 'RcwsClientConfig.SPEC' not in mod:
        raise SystemExit('RcwsClientConfig is not registered')
    keys = (RCWS / 'RcwsKeys.java').read_text(encoding='utf-8')
    if 'RegisterKeyMappingsEvent' not in keys or 'KeyConflictContext.GUI' not in keys:
        raise SystemExit('RcwsKeys registration changed')
    for field in ('SLEW_UP', 'SLEW_DOWN', 'SLEW_LEFT', 'SLEW_RIGHT', 'LOCK', 'LASER', 'MISSILE', 'PROX', 'STAB',
                  'THERMAL', 'DISPLAY'):
        if keys.count(field) < 2:
            raise SystemExit('key not registered: ' + field)
    print('source contracts ok')


DEMOS = [
    ('station table POD action MISSILE', {'RcwsScreenRules': [('case MISSILE -> kind.hasMissiles();', 'case MISSILE -> kind.canLock();')]}),
    ('station table MISSILE_BLOCK POD', {'RcwsScreenRules': [('case MISSILE_BLOCK -> kind.hasMissiles();', 'case MISSILE_BLOCK -> kind.canLock();')]}),
    ('reversal restarts the ramp', {'RcwsFeel': [('if (Integer.signum(held) != axis) return axis;', 'if (held == 0) return axis;')]}),
    ('release stops at once', {'RcwsFeel': [('if (axis == 0) return 0;', 'if (axis == 0) return held;')]}),
    ('tap is a fine nudge', {'RcwsFeel': [('float u = Math.min(1.0F, (t - 1) / (float) RAMP_TICKS);', 'float u = 1.0F;')]}),
    ('narrow view slews slower', {'RcwsFeel': [('* ramp(held) * fovScale(fovDeg);', '* ramp(held);')]}),
    ('operator unlock is silent', {'RcwsCueLogic': [('sinceUser > USER_WINDOW_TICKS', 'true')]}),
    ('opening on a live lock is silent', {'RcwsCueLogic': [('primed = true;\n        } else {', 'primed = true;\n        }\n        {')]}),
    ('round trip fovStep', {'RcwsClientConfig': [('if (FOV_STEP.get() != p.fovStep()) FOV_STEP.set(p.fovStep());', '')]}),
    ('sens stored as two decimals', {'RcwsClientConfig': [('return Math.round(RcwsFeel.sanitizeSens(sens) * 100.0) / 100.0;', 'return (double) RcwsFeel.sanitizeSens(sens);')]}),
    ('minecraft pitch down is negative elevation', {'RcwsText': [('float e = -mcPitch;', 'float e = mcPitch;')]}),
    ('key row never cut', {'RcwsScreenRules': [('if (x > 0 && x + w > maxW) {', 'if (x > maxW) {')]}),
    ('rail fits', {'RcwsScreenRules': [('if (deficit <= 0 || n == 0) return out;', 'if (n >= 0) return out;')]}),
    ('compact hides', {'RcwsScreenRules': [('case AZIMUTH_LABELS, PITCH_LABELS, RANGE_MARKS, HULL_TEXT -> full;', 'case AZIMUTH_LABELS, PITCH_LABELS, RANGE_MARKS, HULL_TEXT -> true;')]}),
]


def main():
    source_contracts()
    expect_ok(run_java({}))
    for label, patches in DEMOS:
        expect_fail(run_java(patches), label, patches)
    print(f'{len(DEMOS)} broken-production demos failed as required')


if __name__ == '__main__':
    main()
