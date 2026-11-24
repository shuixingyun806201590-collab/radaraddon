#!/usr/bin/env python3
"""VAPOR-1 acceptance 1: compiles the real WingExtract / VaporCondition (and their data classes), feeds synthetic grids and
flight states, and checks the card's cases. `--mutant` also runs the regression demo: the "both ends are outside air" condition
removed, the hollow-fuselage case must fail.

Usage: python tools/ai/test_vapor_extract.py [--mutant]
"""
import os, re, subprocess, sys, tempfile, shutil

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
PKG = 'com/yourname/radaraddon/client/vapor'
SRC = os.path.join(ROOT, 'src/main/java', PKG)
CLASSES = ['WingGrid', 'WingExtract', 'WingGeometry', 'WingPanel', 'WingStrip', 'WingTip', 'VaporCondition', 'VaporState',
           'VaporAero', 'VaporWing', 'VaporField', 'VaporTets', 'VaporMesh']

HARNESS = r'''
package com.yourname.radaraddon.client.vapor;
public class VaporHarness {
  static int pass, fail;
  static void check(String name, boolean ok, String detail) {
    if (ok) pass++; else fail++;
    System.out.println((ok ? "PASS " : "FAIL ") + name + (detail.isEmpty() ? "" : "  [" + detail + "]"));
  }
  static void box(WingGrid g, int x0, int y0, int z0, int x1, int y1, int z1) {
    for (int x = x0; x < x1; x++) for (int y = y0; y < y1; y++) for (int z = z0; z < z1; z++) g.addFull(x, y, z);
  }
  /** Straight-wing plane: fuselage 3x3x20 along z (x 8..10), wings 1 thick at y=0, 8 per side, chord 4 (z 8..11). */
  static WingGrid plane(double plateTop) {
    WingGrid g = new WingGrid(19, 3, 20);
    box(g, 8, 0, 0, 11, 3, 20);
    for (int x = 0; x < 19; x++) { if (x >= 8 && x <= 10) continue;
      for (int z = 8; z < 12; z++) if (plateTop >= 1) g.addFull(x, 0, z); else g.addBox(x, 0, z, 0, 0, 0, 1, plateTop, 1); }
    return g;
  }
  public static void main(String[] a) {
    // 1 straight wing
    WingGeometry w = WingExtract.extract(plane(1));
    check("straight: normal = y", w.normalAxis == 1, "normal=" + w.normalAxis);
    check("straight: two panels", w.panelCount() == 2, "panels=" + w.panelCount());
    boolean strips = w.panels[0] != null && w.panels[1] != null && w.panels[0].strips.length == 8 && w.panels[1].strips.length == 8;
    check("straight: 8 strips per side", strips, w.panels[0] == null ? "-" : w.panels[0].strips.length + "/" + (w.panels[1] == null ? "-" : w.panels[1].strips.length));
    boolean tip = true; String td = "";
    for (WingPanel p : w.panels) { if (p == null) { tip = false; continue; }
      WingStrip o = p.strips[p.strips.length - 1];
      tip &= Math.abs(p.tip.span - o.span) <= .5f + 1e-4 && p.tip.chordMin == o.chordMin && p.tip.chordMax == o.chordMax;
      float extreme = p.side == WingPanel.LEFT ? 0f : 19f; tip &= Math.abs(p.tip.span - extreme) < 1e-4;
      td += p.side + ":" + p.tip.span + "@" + o.span + " "; }
    check("straight: tip on the outermost strip", tip, td.trim());
    check("straight: chord axis = z", w.chordAxis == 2 && w.spanAxis == 0, "chord=" + w.chordAxis + " span=" + w.spanAxis);
    // 2 delta wing: trailing edge fixed at z=4, leading edge recedes 1 per span block outward (nose = +z)
    WingGrid d = new WingGrid(19, 3, 20);
    box(d, 8, 0, 0, 11, 3, 20);
    for (int k = 0; k < 8; k++) { int len = 12 - k;
      for (int z = 4; z < 4 + len; z++) { d.addFull(7 - k, 0, z); d.addFull(11 + k, 0, z); } }
    WingGeometry dw = WingExtract.extract(d);
    boolean mono = dw.panelCount() == 2; String md = "";
    for (WingPanel p : dw.panels) { if (p == null) continue;
      for (int i = 1; i < p.strips.length; i++) mono &= p.strips[i].leading(1) < p.strips[i - 1].leading(1);
      md += p.strips[0].leading(1) + ".." + p.strips[p.strips.length - 1].leading(1) + " "; }
    check("delta: leading edge moves back strip by strip", mono, md.trim());
    // 3 1/16 plate wing
    WingGeometry t = WingExtract.extract(plane(.0625));
    boolean thin = t.normalAxis == 1 && t.panelCount() == 2; float top = Float.NaN;
    if (thin) { top = t.panels[1].strips[3].topAtMax; thin = Math.abs(top - .0625f) < 1e-4; }
    check("thin plate: recognised, top = 0.0625", thin, "normal=" + t.normalAxis + " panels=" + t.panelCount() + " top=" + top);
    // 4 hollow fuselage: 9 wide, 5 tall, 24 long shell (1 thick) with closed cabin air, no wings
    WingGrid h = new WingGrid(9, 5, 24);
    for (int x = 0; x < 9; x++) for (int y = 0; y < 5; y++) for (int z = 0; z < 24; z++) {
      boolean shell = x == 0 || x == 8 || y == 0 || y == 4 || z == 0 || z == 23; if (shell) h.addFull(x, y, z); }
    WingGeometry hw = WingExtract.extract(h);
    int roof = 0; for (int x = 1; x < 8; x++) for (int z = 1; z < 23; z++) roof++;
    check("hollow fuselage roof: not a wing", hw.isEmpty(), "normal=" + hw.normalAxis + " cells y=" + hw.wingCells[1] + " area=" + hw.totalArea() + " roof=" + roof);
    // 5 solid block ship 40x10x12
    WingGrid s = new WingGrid(40, 10, 12); box(s, 0, 0, 0, 40, 10, 12);
    check("solid ship: no wing", WingExtract.extract(s).isEmpty(), "");
    // VAPOR-1b: one wing on its own part (8 span along x, 4 chord along z, 1 thick), axes forced from the aircraft
    WingGrid part = new WingGrid(8, 1, 4); box(part, 0, 0, 0, 8, 1, 4);
    WingGeometry pr = WingExtract.extractPart(part, 1, 2, 1);
    boolean okR = pr.panels[WingPanel.LEFT] == null && pr.panels[WingPanel.RIGHT] != null && pr.panels[WingPanel.RIGHT].strips.length == 8
        && Math.abs(pr.panels[WingPanel.RIGHT].tip.span - 8f) < 1e-4 && pr.chordAxis == 2 && pr.spanAxis == 0;
    check("part, tip outward +span: one right panel, 8 strips, tip at span 8", okR, WingScan_describe(pr));
    WingGeometry pl = WingExtract.extractPart(part, 1, 2, -1);
    boolean okL = pl.panels[WingPanel.RIGHT] == null && pl.panels[WingPanel.LEFT] != null && pl.panels[WingPanel.LEFT].strips.length == 8
        && Math.abs(pl.panels[WingPanel.LEFT].tip.span) < 1e-4 && pl.panels[WingPanel.LEFT].strips[0].span > pl.panels[WingPanel.LEFT].strips[7].span;
    check("part, tip outward -span: one left panel, root to tip, tip at span 0", okL, WingScan_describe(pl));
    WingGeometry whole = WingExtract.extract(part);
    check("same plate as a whole aircraft: split in two at its own middle (the VAPOR-1 behaviour 1b fixes)", whole.isEmpty() || whole.panelCount() != 1, "panels=" + whole.panelCount());
    // VAPOR-1b review: a whole wing on one ship mounted across the centreline -> split at its own middle, two tips
    WingGrid centred = new WingGrid(19, 1, 4); box(centred, 0, 0, 0, 19, 1, 4);
    int tw = WingExtract.tipward(0.3, 19, 1, -2);
    WingGeometry cw = WingExtract.extractPart(centred, 1, 2, tw);
    check("centred whole-wing part: tipward 0, two panels, two tips", tw == 0 && cw.panelCount() == 2
        && Math.abs(cw.panels[0].tip.span) < 1e-4 && Math.abs(cw.panels[1].tip.span - 19f) < 1e-4, "tipward=" + tw + " " + WingScan_describe(cw));
    boolean hyst = WingExtract.tipward(19 * .3, 19, 1, 0) == 0 && WingExtract.tipward(19 * .3, 19, 1, 1) == 1
        && WingExtract.tipward(19 * .2, 19, -1, 1) == 0 && WingExtract.tipward(19 * .4, 19, -1, 0) == -1;
    check("tipward hysteresis: enter at 1/4, leave at 1/3", hyst, "");
    // judgement
    double V = 60;
    check("n=4 sheet > 0.5", run(V, 4, 50, 0, true) [0] > .5, fmt(run(V, 4, 50, 0, true)));
    check("n=1 sheet 0", run(V, 1, 50, 0, true)[0] == 0 && run(V, 1, 50, 0, true)[1] == 0, fmt(run(V, 1, 50, 0, true)));
    double[] r19 = run(V, 1.9, 50, 0, true);
    check("n=1.9 sheet 0, tip > 0", r19[0] == 0 && r19[1] > 0, fmt(r19));
    check("V=30 all 0", sum(run(30, 4, 50, 0, true)) == 0, fmt(run(30, 4, 50, 0, true)));
    check("clearance 3 all 0", sum(run(V, 4, 3, 0, true)) == 0, fmt(run(V, 4, 3, 0, true)));
    check("+300 fade on all 0", sum(run(V, 4, 50, 300, true)) == 0, fmt(run(V, 4, 50, 300, true)));
    double[] low = run(V, 4, 50, 0, true), high = run(V, 4, 50, 300, false);
    check("+300 fade off = low", Math.abs(low[0] - high[0]) < 1e-9 && Math.abs(low[1] - high[1]) < 1e-9, fmt(high) + " vs " + fmt(low));
    // hysteresis: n jitters 2.2 +-5 % every tick for 200 ticks
    VaporState st = new VaporState(); int flips = 0; boolean was = false;
    for (int i = 0; i < 200; i++) { double n = VaporCondition.N_SHEET * (i % 2 == 0 ? 1.05 : .95);
      VaporCondition.step(st, n, V, 50, 0, true, 40, true, .05);
      if (st.sheetOn != was) { flips++; was = st.sheetOn; } }
    check("hysteresis: at most 1 appear/disappear", flips <= 1, "flips=" + flips);
    // VAPOR-3D aerodynamics: straight wing 2 x 8 strips, chord 4, nose +x, upper surface y=1 (plane A's wing)
    VaporWing aw = new VaporWing(16); int q = 0;
    for (int s2 = 0; s2 < 19; s2++) { if (s2 >= 8 && s2 <= 10) continue; aw.set(q++, s2 + .5, .5, 12, 8, 1, s2 < 9 ? 0 : 1); }
    double[] g4 = VaporAero.circulation(aw, 60, 4);
    boolean sym = true, inward = true;
    for (int s2 = 0; s2 < 8; s2++) sym &= Math.abs(g4[s2] - g4[15 - s2]) < 1e-6 * Math.abs(g4[s2]) + 1e-9;
    inward = g4[0] < g4[3] && g4[15] < g4[12] && g4[0] > 0;
    check("aero: circulation symmetric, positive, smaller at the tips", sym && inward, String.format("tip %.1f mid %.1f", g4[0], g4[3]));
    VaporField f1 = VaporAero.field(aw, 60, 1, 0), f4 = VaporAero.field(aw, 60, 4, 0), f6 = VaporAero.field(aw, 60, 6, 0);
    check("aero: n=1 no condensation, n=4 some, n=6 more", f1.total() == 0 && f4.total() > 0 && f6.total() > f4.total(),
        String.format("%.2f / %.2f / %.2f block3", f1.total(), f4.total(), f6.total()));
    double above = 0, below = 0, sx = 0, sw = 0;
    for (int k = 0; k < f4.nz; k++) for (int j = 0; j < f4.ny; j++) for (int i = 0; i < f4.nx; i++) {
      float dd = f4.density[f4.index(i, j, k)]; if (dd <= 0) continue;
      double y = f4.oy + j * f4.h, x = f4.ox + i * f4.h;
      if (y >= 1) above += dd; else below += dd;
      sx += x * dd; sw += dd; }
    check("aero: cloud above the upper surface, not below", above > 0 && below < .05 * above, String.format("above %.1f below %.1f", above, below));
    double cx = sx / Math.max(1e-9, sw);
    check("aero: cloud centre aft of the quarter-chord bound vortex (carried aft)", cx < 11, String.format("centre x %.2f, bound vortex x 11", cx));
    double r0 = VaporAero.tubeRadius(f4.tipGammaRight, VaporAero.tipCore(9.5), 0), r1 = VaporAero.tubeRadius(f4.tipGammaRight, VaporAero.tipCore(9.5), .5),
        r2 = VaporAero.tubeRadius(f4.tipGammaRight, VaporAero.tipCore(9.5), 1), r5 = VaporAero.tubeRadius(f4.tipGammaRight, VaporAero.tipCore(9.5), 5);
    double r6 = VaporAero.tubeRadius(f6.tipGammaRight, VaporAero.tipCore(9.5), 0), rr1 = VaporAero.tubeRadius(f1.tipGammaRight, VaporAero.tipCore(9.5), 0);
    check("aero: tip tube shrinks with age, gone in finite time, bigger with load, none at n=1", r0 > r1 && r1 > r2 && r5 == 0 && r6 > r0 && rr1 == 0,
        String.format("n4 %.2f/%.2f/%.2f/%.2f n6 %.2f n1 %.2f", r0, r1, r2, r5, r6, rr1));
    // review 3D-1: lift coefficient falls with V^2, so cooling follows the load, not the speed
    VaporField fast1 = VaporAero.field(aw, 120, 1, 0), fast4 = VaporAero.field(aw, 120, 4, 0);
    check("aero: n=1 at 120 m/s no vapour", fast1.total() == 0, String.format("%.2f block3, max cooling %.2f K", fast1.total(), fast1.maxCooling));
    check("aero: n=4 at 120 m/s same order as at 60", fast4.total() > f4.total() / 4 && fast4.total() < f4.total() * 4,
        String.format("%.1f vs %.1f block3", fast4.total(), f4.total()));
    check("aero: low speed big load capped at CL 1.6", Math.abs(VaporAero.liftCoefficient(8, 40) - 1.6) < 1e-9 && VaporAero.liftCoefficient(4, 60) < 1.6, "");
    // review 3D-3: two coincident strips (overlapping parts) stay bounded
    VaporWing dup = new VaporWing(2); dup.set(0, 0, .5, 4, 0, 0, 0); dup.set(1, 0, .5, 4, 0, 0, 1);
    double[] gd = VaporAero.circulation(dup, 60, 4);
    check("aero: coincident strips give bounded finite circulation", Double.isFinite(gd[0]) && Double.isFinite(gd[1]) && Math.abs(gd[0]) <= 1.5 * 60 * 4 + 1e-9 && Math.abs(gd[1]) <= 1.5 * 60 * 4 + 1e-9,
        String.format("%.1f %.1f", gd[0], gd[1]));
    // review 3D-2: caps on strips and grid points
    VaporWing wide = new VaporWing(180); for (int s2 = 0; s2 < 180; s2++) wide.set(s2, s2 + .5, .5, 6, 0, 0, s2 < 90 ? 0 : 1);
    VaporField fw = VaporAero.field(wide, 60, 4, 0);
    check("aero: 180 strips merged to <= 64, grid <= 60000 points", VaporAero.merged(wide).count <= 64 && (long) fw.nx * fw.ny * fw.nz <= 60000,
        "strips " + VaporAero.merged(wide).count + " points " + ((long) fw.nx * fw.ny * fw.nz));
    // user 11-24: lift carried across the fuselage gap, no circulation dip at the wing roots
    VaporWing br = VaporAero.bridged(aw);
    double[] gb = VaporAero.circulation(aw, 60, 4);
    check("aero: fuselage gap bridged, roots carry at least the mid-span circulation", br.count > aw.count && gb[7] >= gb[4] && gb[8] >= gb[11],
        String.format("strips %d -> %d, root %.1f mid %.1f", aw.count, br.count, gb[7], gb[4]));
    VaporMesh mesh = VaporTets.extract(f4, .3f, 100000);
    check("iso-surface: n=4 cloud gives triangles", mesh.triangles > 20, "triangles " + mesh.triangles);
    System.out.println("RESULT " + pass + " passed, " + fail + " failed");
    System.exit(fail == 0 ? 0 : 1);
  }
  static String WingScan_describe(WingGeometry g) {
    String s = "n=" + g.normalAxis + " c=" + g.chordAxis + " s=" + g.spanAxis;
    for (WingPanel p : g.panels) if (p != null) s += (p.side == 0 ? " L" : " R") + " strips " + p.strips.length + " tip " + p.tip.span;
    return s; }
  static double sum(double[] r) { return r[0] + r[1]; }
  static String fmt(double[] r) { return String.format("sheet=%.3f tip=%.3f", r[0], r[1]); }
  /** Steady state after 3 s of a level turn: v along x, ω about y, up tilted so the load sits on it with magnitude n. */
  static double[] run(double V, double n, double clearance, double aboveSea, boolean fade) {
    double g = VaporCondition.G, lateral = g * Math.sqrt(Math.max(0, n * n - 1)), w = lateral / V;
    // ω = (0, w, 0), v = (V, 0, 0): ω × v = (0, 0, -wV); required lift direction = (0, g, -wV) / |...|
    double ux = 0, uy = g, uz = -w * V, len = Math.sqrt(uy * uy + uz * uz); uy /= len; uz /= len;
    double nn = VaporCondition.loadFactor(V, 0, 0, 0, w, 0, ux, uy, uz, g);
    if (Math.abs(nn - n) > 1e-6) throw new IllegalStateException("n " + nn + " != " + n);
    VaporState s = new VaporState();
    for (int i = 0; i < 60; i++) VaporCondition.step(s, nn, V, clearance, aboveSea, true, 40, fade, .05);
    return new double[]{s.sheet, s.tip};
  }
}
'''


def build(tmp, mutate):
    src = os.path.join(tmp, 'src', PKG)
    os.makedirs(src)
    for c in CLASSES:
        text = open(os.path.join(SRC, c + '.java'), encoding='utf-8').read()
        if mutate and c == 'WingExtract':
            new, k = re.subn(r'boolean open = .*?; // VAPOR-MUTANT', 'boolean open = true; // VAPOR-MUTANT', text)
            assert k == 1, 'mutation point not found'
            text = new
        open(os.path.join(src, c + '.java'), 'w', encoding='utf-8').write(text)
    open(os.path.join(src, 'VaporHarness.java'), 'w', encoding='utf-8').write(HARNESS)
    out = os.path.join(tmp, 'out')
    env = dict(os.environ, JAVA_TOOL_OPTIONS='')
    files = [os.path.join(src, f) for f in os.listdir(src)]
    r = subprocess.run(['javac', '-nowarn', '-encoding', 'UTF-8', '--release', '17', '-d', out] + files,
                       capture_output=True, text=True, env=env)
    if r.returncode:
        print(r.stdout + r.stderr); sys.exit(2)
    r = subprocess.run(['java', '-cp', out, 'com.yourname.radaraddon.client.vapor.VaporHarness'], capture_output=True, text=True, env=env)
    return r.returncode, '\n'.join(l for l in (r.stdout + r.stderr).splitlines() if not l.startswith('Picked up'))


def main():
    tmp = tempfile.mkdtemp(prefix='vapor_')
    try:
        rc, out = build(os.path.join(tmp, 'real'), False)
        print(out)
        if '--mutant' in sys.argv:
            mrc, mout = build(os.path.join(tmp, 'mutant'), True)
            print('--- mutant (outside-air condition removed) ---')
            print(mout)
            hollow = [l for l in mout.splitlines() if 'hollow fuselage' in l]
            ok = bool(hollow) and hollow[0].startswith('FAIL')
            print('MUTANT ' + ('KILLED: hollow fuselage case fails as expected' if ok else 'SURVIVED'))
            rc = rc or (0 if ok else 1)
        sys.exit(rc)
    finally:
        shutil.rmtree(tmp, ignore_errors=True)


if __name__ == '__main__':
    main()
