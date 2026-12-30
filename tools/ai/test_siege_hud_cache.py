#!/usr/bin/env python3
"""PL-016 S2 HUD cost (user 11-06 spark: SiegeHud 2.5 % of the render thread in a siege, the token rings rebuilt and ear-clipped every
frame). Runs the real SiegeHud + ThreatCanvas + ThreatRecording (+ the pure SiegeCapture/SiegeZone) against the render stubs of
test_campaign_kill_hud plus NBT/player stubs:
  a recorder takes exactly the vertices a drawing canvas would draw, and replay draws them all;
  the VBO uploads once per rebuild, draws every visible frame and closes on cache invalidation;
  a new snapshot rebuilds only after REBUILD_MS, a new width / GUI scale / sector count at once;
  away from the besieged town nothing is drawn (no vertices, no text); in a sector, or near a sector's centre, it is.
Mutants must fail. Needs only a JDK.
"""
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from test_campaign_kill_hud import STUBS as KILL_STUBS  # noqa: E402

ROOT = Path(__file__).resolve().parents[2]
CL = ROOT / 'src/main/java/com/yourname/radaraddon/campaign/client'
SG = ROOT / 'src/main/java/com/yourname/radaraddon/campaign/siege'
STUBS = {k: v for k, v in KILL_STUBS.items() if not k.endswith('.java') or not k.startswith('KillHarness') and 'CampaignFrontHud' not in k}
STUBS['org/joml/Matrix4f.java'] = '''package org.joml;
public class Matrix4f { public Matrix4f left, right;
  public Matrix4f mul(Matrix4f pose, Matrix4f dst) { dst.left = this; dst.right = pose; return dst; } }'''
STUBS['com/mojang/blaze3d/systems/RenderSystem.java'] = '''package com.mojang.blaze3d.systems;
import org.joml.Matrix4f;
public class RenderSystem {
  static final Matrix4f model = new Matrix4f(), projection = new Matrix4f();
  public static Matrix4f getModelViewMatrix() { return model; } public static Matrix4f getProjectionMatrix() { return projection; }
  public static boolean cull = true;
  public static void disableCull() { cull = false; } public static void enableCull() { cull = true; }
  public static void enableBlend() {} public static void defaultBlendFunc() {} public static void setShader(java.util.function.Supplier<Object> s) {}
}'''
builder = 'com/mojang/blaze3d/vertex/BufferBuilder.java'
STUBS[builder] = STUBS[builder].replace('public class BufferBuilder {', '''public class BufferBuilder {
  public BufferBuilder vertex(double x, double y, double z) { return vertex(null, (float)x, (float)y, (float)z); }
  public BufferBuilder color(int argb) { return color(argb >>> 16 & 255, argb >>> 8 & 255, argb & 255, argb >>> 24); }''')
STUBS['com/mojang/blaze3d/vertex/VertexBuffer.java'] = '''package com.mojang.blaze3d.vertex;
import com.mojang.blaze3d.systems.RenderSystem;
import org.joml.Matrix4f;
public class VertexBuffer {
  public enum Usage { STATIC }
  public static int uploads, drawn, live;
  public static VertexBuffer bound;
  int vertices;
  public VertexBuffer(Usage usage) { live++; }
  public void bind() { bound = this; }
  public static void unbind() { bound = null; }
  public void upload(BufferBuilder.RenderedBuffer buffer) {
    if (bound != this || BufferBuilder.count % 3 != 0) throw new AssertionError("invalid upload");
    vertices = BufferBuilder.count; uploads++;
  }
  public void drawWithShader(Matrix4f m, Matrix4f p, Object shader) {
    if (bound != this || RenderSystem.cull || m.left != RenderSystem.getModelViewMatrix() || m.right == null
        || p != RenderSystem.getProjectionMatrix()) throw new AssertionError("invalid draw state");
    drawn += vertices;
  }
  public void close() { live--; vertices = 0; }
}'''
STUBS['net/minecraft/client/Minecraft.java'] = '''package net.minecraft.client;
public class Minecraft { static final Minecraft I = new Minecraft(); public final Options options = new Options(); public final net.minecraft.client.gui.Font font = new net.minecraft.client.gui.Font();
  public P player = new P(); public static double scale = 3; public static Minecraft getInstance() { return I; }
  public com.mojang.blaze3d.platform.Window getWindow() { return new com.mojang.blaze3d.platform.Window(); }
  public static class P { public double x, z; public double getX() { return x; } public double getZ() { return z; } } }'''
STUBS['com/mojang/blaze3d/platform/Window.java'] = 'package com.mojang.blaze3d.platform; public class Window { public double getGuiScale() { return net.minecraft.client.Minecraft.scale; } }'
STUBS['net/minecraft/client/gui/GuiGraphics.java'] = '''package net.minecraft.client.gui;
public class GuiGraphics { public static final java.util.List<String> TEXT = new java.util.ArrayList<>(); final com.mojang.blaze3d.vertex.PoseStack p = new com.mojang.blaze3d.vertex.PoseStack();
  public com.mojang.blaze3d.vertex.PoseStack pose() { return p; }
  public int drawString(Font f, String s, int x, int y, int color, boolean shadow) { TEXT.add(s); return 0; }
  public void drawCenteredString(Font f, String s, int x, int y, int color) { TEXT.add(s); }
  public void fill(int a, int b, int c, int d, int col) { } }'''
STUBS['net/minecraft/nbt/Tag.java'] = 'package net.minecraft.nbt; public interface Tag { int TAG_COMPOUND = 10; }'
STUBS['net/minecraft/nbt/CompoundTag.java'] = '''package net.minecraft.nbt;
public class CompoundTag implements Tag { final java.util.Map<String, Object> m = new java.util.HashMap<>();
  public void putInt(String k, int v) { m.put(k, v); } public void putShort(String k, short v) { m.put(k, (int) v); } public void putByte(String k, byte v) { m.put(k, (int) v); }
  public void putString(String k, String v) { m.put(k, v); } public void putBoolean(String k, boolean v) { m.put(k, v ? 1 : 0); } public void put(String k, Tag t) { m.put(k, t); }
  public boolean contains(String k) { return m.containsKey(k); }
  public int getInt(String k) { Object o = m.get(k); return o instanceof Integer i ? i : 0; } public short getShort(String k) { return (short) getInt(k); } public byte getByte(String k) { return (byte) getInt(k); }
  public boolean getBoolean(String k) { return getInt(k) != 0; } public String getString(String k) { Object o = m.get(k); return o instanceof String s ? s : ""; }
  public ListTag getList(String k, int type) { Object o = m.get(k); return o instanceof ListTag l ? l : new ListTag(); } }'''
STUBS['net/minecraft/nbt/ListTag.java'] = '''package net.minecraft.nbt;
public class ListTag implements Tag { final java.util.List<Tag> l = new java.util.ArrayList<>(); public boolean add(Tag t) { return l.add(t); } public int size() { return l.size(); }
  public CompoundTag getCompound(int i) { return (CompoundTag) l.get(i); } }'''
STUBS['com/yourname/radaraddon/campaign/client/SiegeClient.java'] = '''package com.yourname.radaraddon.campaign.client;
public final class SiegeClient { public static net.minecraft.nbt.CompoundTag siege; static long bannerUntil; static String banner = ""; static int bannerColor; }'''

HARNESS = r'''package com.yourname.radaraddon.campaign.client;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.*;
public class HudHarness {
  static int checks; static void check(boolean ok, String w) { checks++; if (!ok) throw new AssertionError(w); }
  static CompoundTag snap(int n, int here, double v0) {
    CompoundTag t = new CompoundTag(); t.putString("name", "首都"); t.putInt("here", here); t.putInt("held", 1); t.putInt("paid", 3); t.putInt("cap", 20);
    ListTag rows = new ListTag();
    for (int i = 0; i < n; i++) { CompoundTag r = new CompoundTag(); r.putByte("kind", (byte) (i < 4 ? i : 4)); r.putString("letter", i < 4 ? "" : "A");
      r.putInt("x", 1000 + i * 120); r.putInt("z", -800); r.putShort("v", (short) Math.round((i == 0 ? v0 : (i % 3 - 1) * 0.6) * 1000)); r.putByte("status", (byte) (i == 2 ? 2 : 0)); rows.add(r); }
    t.put("sectors", rows); return t; }
  static int frame(int w) {
    BufferBuilder.reset(); VertexBuffer.drawn = 0; GuiGraphics.TEXT.clear(); int before = SiegeHud.builds;
    SiegeHud.render(new GuiGraphics(), w, 360);
    check(VertexBuffer.bound == null && com.mojang.blaze3d.systems.RenderSystem.cull, "draw state restored");
    check(VertexBuffer.uploads == SiegeHud.builds && (before != SiegeHud.builds || BufferBuilder.count == 0), "only rebuilds write and upload vertices");
    return VertexBuffer.drawn;
  }
  public static void main(String[] a) {
    // recorder == drawing
    double[] ring = SiegeHud.circle(30, 30, 8), arc = SiegeHud.arc(30, 30, 8, .63, true);
    BufferBuilder.reset(); ThreatCanvas d = new ThreatCanvas(new org.joml.Matrix4f(), .33f); d.begin();
    d.fill(ring, 0x0A0C0F, .6f); d.stroke(ring, true, 1.2, 0xE9E4DC, .18f); d.stroke(arc, false, 1.6, 0x62B6FF, 1f); d.end(); int drawn = BufferBuilder.count;
    ThreatCanvas r = ThreatCanvas.recorder(.33f); r.fill(ring, 0x0A0C0F, .6f); r.stroke(ring, true, 1.2, 0xE9E4DC, .18f); r.stroke(arc, false, 1.6, 0x62B6FF, 1f);
    check(drawn > 100 && r.recording().size() == drawn && drawn % 3 == 0, "a recorder takes exactly the vertices a canvas draws (" + r.recording().size() + " vs " + drawn + ")");
    BufferBuilder.reset(); ThreatCanvas.replay(new org.joml.Matrix4f(), r.recording());
    check(BufferBuilder.count == drawn, "replay draws them all");
    check(r.recording().argb[0] >>> 24 == (int) (.6f * 255) && (r.recording().argb[0] & 0xFFFFFF) == 0x0A0C0F, "colour and alpha kept");

    // frames on one snapshot: built once
    Minecraft mc = Minecraft.getInstance(); mc.player.x = 1010; mc.player.z = -790;
    CompoundTag t = snap(7, 1, 0.4); SiegeClient.siege = t;
    int b0 = SiegeHud.builds, first = frame(640);
    check(first > 0 && SiegeHud.builds == b0 + 1, "the first frame builds the rings");
    for (int i = 0; i < 300; i++) check(frame(640) == first || SiegeHud.builds > b0 + 1, "each frame draws the same recorded vertices");
    check(SiegeHud.builds <= b0 + 2, "300 frames on one snapshot: built once (a blink flip may add one): " + (SiegeHud.builds - b0));
    check(GuiGraphics.TEXT.contains("首都  攻城中") && GuiGraphics.TEXT.stream().anyMatch(s -> s.startsWith("已占 1/7")), "the text is still drawn");
    // staleness rules
    long at = SiegeHud.ringsAt; CompoundTag t2 = snap(7, 1, 0.5);
    check(!SiegeHud.stale(t2, 7, SiegeHud.ringsBlink, 640, SiegeHud.ringsPx, at + SiegeHud.REBUILD_MS - 1), "a new snapshot waits for REBUILD_MS");
    check(SiegeHud.stale(t2, 7, SiegeHud.ringsBlink, 640, SiegeHud.ringsPx, at + SiegeHud.REBUILD_MS), "then rebuilds");
    check(SiegeHud.stale(t2, 7, !SiegeHud.ringsBlink, 640, SiegeHud.ringsPx, at + SiegeHud.REBUILD_MS) && !SiegeHud.stale(SiegeHud.ringsFor, 7, !SiegeHud.ringsBlink, 640, SiegeHud.ringsPx, at + 10), "a blink flip too, also throttled");
    check(!SiegeHud.stale(SiegeHud.ringsFor, 7, SiegeHud.ringsBlink, 640, SiegeHud.ringsPx, at + 100000), "nothing changed: never rebuilt");
    check(SiegeHud.stale(t2, 7, SiegeHud.ringsBlink, 641, SiegeHud.ringsPx, at + 1) && SiegeHud.stale(t2, 7, SiegeHud.ringsBlink, 640, SiegeHud.ringsPx / 2, at + 1)
        && SiegeHud.stale(t2, 8, SiegeHud.ringsBlink, 640, SiegeHud.ringsPx, at + 1), "a new width, GUI scale or sector count: at once");
    int bw = SiegeHud.builds; frame(800); check(SiegeHud.builds == bw + 1, "a resized window rebuilds on the next frame");
    // the recorded rings follow the snapshot once rebuilt
    SiegeClient.siege = snap(9, 1, 0.4); int nine = frame(800); check(nine > first, "nine sectors: more rings at once (" + nine + " vs " + first + ")");
    // away from town: nothing
    SiegeClient.siege = t; mc.player.x = 5000; mc.player.z = 5000; t.putInt("here", -1);
    int away = frame(640); check(away == 0 && GuiGraphics.TEXT.isEmpty(), "away from the besieged town: nothing drawn");
    mc.player.x = 1000 + 3 * 120 + 400; mc.player.z = -800; check(frame(640) > 0, "within NEAR of a sector's centre: drawn");
    mc.player.x = 9000; t.putInt("here", 2); check(frame(640) > 0, "in a sector (the server says so): drawn");
    check(VertexBuffer.live == 1, "one VBO across rebuilds");
    SiegeHud.clearRings(); SiegeHud.clearRings();
    check(VertexBuffer.live == 0 && SiegeHud.rings == null && SiegeHud.ringsFor == null, "release on unload or reload is idempotent");
    check(frame(640) == first && VertexBuffer.live == 1, "same snapshot uploads again after reload");
    SiegeClient.siege = null;
    check(frame(640) == 0 && VertexBuffer.live == 0, "siege end releases VBO");
    System.out.println("SiegeHud cache checks=" + checks + " PASS");
  }
}
'''

MUTANTS = {
    'rebuild-every-frame': ('if (rings == null || ringsW != w || ringsPx != px || ringsN != n) return true;', 'if (true) return true;'),
    'no-throttle': ('&& now - ringsAt >= REBUILD_MS;', ';'),
    'width-not-checked': ('rings == null || ringsW != w || ringsPx', 'rings == null || ringsPx'),
    'count-not-checked': (' || ringsN != n) return true;', ') return true;'),
    'draw-everywhere': ('if (!inTown(t, rows, mc.player.getX(), mc.player.getZ())) return;', ''),
    'here-ignored': ('if (t.contains("here") && t.getInt("here") >= 0) return true;', ''),
    'no-draw': ('drawRings(g.pose().last().pose());', ''),
    'upload-every-frame': ('drawRings(g.pose().last().pose());', 'uploadRings(rings); drawRings(g.pose().last().pose());'),
    'leak-vbo': ('if (ringBuffer != null) ringBuffer.close();', ''),
}
CANVAS_MUTANTS = {
    'record-drops-alpha': ('rec.add((float) x, (float) y, (A << 24) | (rgb & 0xFFFFFF));', 'rec.add((float) x, (float) y, rgb & 0xFFFFFF);'),
    'replay-skips-last': ('for (int i = 0; i < r.n; i++) {', 'for (int i = 0; i < r.n - 3; i++) {'),
}


def run(tmp, hud, canvas):
    src = Path(tmp) / 'src'
    if src.exists():
        shutil.rmtree(src)
    for rel, body in STUBS.items():
        p = src / rel
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(body, encoding='utf-8')
    dst = src / 'com/yourname/radaraddon/campaign/client'
    for name in ('ThreatRecording.java', 'ThreatPath.java'):
        shutil.copy2(CL / name, dst / name)
    (dst / 'SiegeHud.java').write_text(hud, encoding='utf-8')
    (dst / 'ThreatCanvas.java').write_text(canvas, encoding='utf-8')
    sd = src / 'com/yourname/radaraddon/campaign/siege'
    sd.mkdir(parents=True, exist_ok=True)
    for name in ('SiegeCapture.java', 'SiegeZone.java'):
        shutil.copy2(SG / name, sd / name)
    (dst / 'HudHarness.java').write_text(HARNESS, encoding='utf-8')
    out = Path(tmp) / 'out'
    if out.exists():
        shutil.rmtree(out)
    r = subprocess.run(['javac', '-Xmaxerrs', '100000', '-encoding', 'UTF-8', '-d', str(out)] + [str(f) for f in src.rglob('*.java')], capture_output=True, text=True)
    if r.returncode:
        return 'COMPILE ' + '\n'.join(x for x in (r.stdout + r.stderr).splitlines() if not x.startswith('Picked up'))[:3000]
    r = subprocess.run(['java', '-cp', str(out), 'com.yourname.radaraddon.campaign.client.HudHarness'], capture_output=True, text=True, timeout=120)
    if r.returncode:
        return 'FAIL ' + ' | '.join(x for x in (r.stdout + r.stderr).splitlines() if x.strip() and not x.startswith('Picked up'))[:600]
    return None


def main():
    if not shutil.which('javac'):
        sys.exit('needs a JDK')
    hud = (CL / 'SiegeHud.java').read_text(encoding='utf-8')
    canvas = (CL / 'ThreatCanvas.java').read_text(encoding='utf-8')
    with tempfile.TemporaryDirectory() as tmp:
        res = run(tmp, hud, canvas)
        if res:
            print(res)
            sys.exit(1)
        print('real sources: PASS')
        survived = []
        for name, (old, new) in list(MUTANTS.items()) + list(CANVAS_MUTANTS.items()):
            canvas_m = name in CANVAS_MUTANTS
            text = canvas if canvas_m else hud
            if old not in text:
                survived.append(name + ' (anchor missing)')
                continue
            m = text.replace(old, new, 1)
            res = run(tmp, hud if canvas_m else m, m if canvas_m else canvas)
            if res is None or res.startswith('COMPILE'):
                survived.append(name + ('' if res is None else ' (does not compile)'))
            else:
                print('mutant', name, 'killed')
        if survived:
            print('SURVIVED', survived)
            sys.exit(1)
        print('all mutants killed')


if __name__ == '__main__':
    main()
