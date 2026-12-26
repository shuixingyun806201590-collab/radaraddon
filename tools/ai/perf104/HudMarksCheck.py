"""Compare HUD geometry and immediate fills against pre-104 with JDK 17 and the dash fixtures."""
from pathlib import Path
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[3]
HUD = ROOT / "src/main/java/com/yourname/radaraddon/client/hmd"
FIXTURES = ROOT / "tools/ai/sead_optimization_20261211/hud_batch/stubs"


def baseline(name):
    path = (HUD / name).relative_to(ROOT).as_posix()
    return subprocess.check_output(["git", "show", "1c8889a4d:" + path], cwd=ROOT, encoding="utf8")


# The scope keeps its caller order, expressions, scan modes, contacts and original dash fallback.
scope = (HUD / "HudRadarScope.java").read_text(encoding="utf8")
assert scope.count("HmdSymbology.fillMark(g, ") == 12
assert scope.replace("HmdSymbology.fillMark(g, ", "g.fill(") == baseline("HudRadarScope.java")

GUI = """package net.minecraft.client.gui;
import com.yourname.radaraddon.client.GuiShaderSafeMesh;
public class GuiGraphics {
    private final com.mojang.blaze3d.vertex.PoseStack pose = new com.mojang.blaze3d.vertex.PoseStack();
    public com.mojang.blaze3d.vertex.PoseStack pose() { return pose; }
    public void drawString(Font f, String s, int x, int y, int c, boolean... shadow) { throw new AssertionError(); }
    public int fills;
    public void fill(int x, int y, int x1, int y1, int c) {
        fills++;
        int l=Math.min(x,x1), r=Math.max(x,x1), t=Math.min(y,y1), b=Math.max(y,y1);
        GuiShaderSafeMesh.RECTS.add(new GuiShaderSafeMesh.Rect(r,b,r,t,l,t,l,b,
            (c>>16&255)/255f,(c>>8&255)/255f,(c&255)/255f,(c>>>24)/255f));
    }
}"""

DRAW = """
    SYMBOLS.dashedLine(g,x,y,x+i%49,y,c);
    SYMBOLS.dashedRot(g,x,y,i%360,x-28,y+1,x+2,y+1,c);
    SYMBOLS.drawLosCross(g,x,y,10,i%2==0,i%3==0,(i%256)/255f);
    SYMBOLS.drawCircle(g,x,y,1,c,20);
    SYMBOLS.drawPipper(g,x,y,7,c);
    SYMBOLS.drawIffFriend(g,x,y,9,c);
    FILL(x,y,x+width,y+height,c);
    FILL(x-1,y+1,x+2,y+2,c);
    for (int j=0;j<22;j++) FILL(x+j,y,x+j+1,y+1,c);
"""

CHECK = """package com.yourname.radaraddon.client.hmd;
import java.util.List;
import java.util.Random;
import net.minecraft.client.gui.GuiGraphics;
import static com.yourname.radaraddon.client.GuiShaderSafeMesh.RECTS;
public class HudMarks {
    public static void main(String[] args) {
        var g = new GuiGraphics();
        boolean legacy = Boolean.getBoolean("radaraddon.hudLegacyMarks");
        var rng = new Random(104);
        int before = 0, after = 0, quads = 0;
        for (int i=0; i<4096; i++) {
            int c=(i%256)<<24 | (rng.nextInt() & 0xffffff);
            int x=rng.nextInt(2048)-512, y=rng.nextInt(1024)-256;
            int width=i%130-1, height=i%85-1;
            RECTS.clear();
            g.fills=0;
            OLD
            var expected=List.copyOf(RECTS);
            int direct=g.fills;
            before+=direct;
            RECTS.clear();
            g.fills=0;
            NEW
            if (!expected.equals(RECTS)) throw new AssertionError("geometry/order at "+i);
            if (g.fills!=(legacy ? direct : width<=0 || height<=0 ? 1 : 0))
                throw new AssertionError("unexpected fill count at "+i);
            after+=g.fills;
            quads+=RECTS.size();
        }
        System.out.println("PASS legacy="+legacy+" 4096 cases, "+quads+" quads matched, fills "+before+" -> "+after);
    }
}""".replace("OLD", DRAW.replace("SYMBOLS", "HudBefore").replace("FILL(", "g.fill(")).replace(
    "NEW", DRAW.replace("SYMBOLS", "HmdSymbology").replace("FILL(", "HmdSymbology.fillMark(g, "))

with tempfile.TemporaryDirectory(prefix="hud-marks-") as tmp:
    dest = Path(tmp)
    shutil.copytree(FIXTURES, dest, dirs_exist_ok=True)
    pose = dest / "com/mojang/blaze3d/vertex/PoseStack.java"
    pose.write_text(pose.read_text(encoding="utf8").rstrip()[:-1] + """
        public void pushPose() {} public void popPose() {}
        public void translate(float x,float y,float z) {} public void scale(float x,float y,float z) {}
    }""", encoding="utf8")
    (dest / "net/minecraft/client/gui/GuiGraphics.java").write_text(GUI, encoding="utf8")
    (dest / "Font.java").write_text("""package net.minecraft.client.gui;
        public class Font { public int width(String s) { return s.length(); } }""", encoding="utf8")
    (dest / "Mth.java").write_text("""package net.minecraft.util;
        public class Mth {
            public static final float DEG_TO_RAD=(float)Math.PI/180;
            public static int clamp(int n,int lo,int hi){return Math.max(lo,Math.min(hi,n));}
            public static float sin(float a){return (float)Math.sin(a);}
            public static float cos(float a){return (float)Math.cos(a);}
        }""", encoding="utf8")
    (dest / "HudLayoutPrefs.java").write_text("""package com.yourname.radaraddon.client.hmd;
        class HudLayoutPrefs {""" + "".join("static int "+k+"(){return 0;}" for k in
        ("phos", "amber", "cue", "friend", "missile")) + "}", encoding="utf8")
    (dest / "HudBefore.java").write_text(baseline("HmdSymbology.java").replace(
        "HmdSymbology", "HudBefore"), encoding="utf8")
    (dest / "HudMarks.java").write_text(CHECK, encoding="utf8")
    subprocess.run(["javac", "-proc:none", "-encoding", "UTF-8", "--release", "17", "-d", dest,
                    HUD / "HmdSymbology.java", *dest.rglob("*.java")], check=True)
    for legacy in ("false", "true"):
        subprocess.run(["java", "-ea", "-Dradaraddon.hudLegacyMarks="+legacy, "-cp", dest,
                        "com.yourname.radaraddon.client.hmd.HudMarks"], check=True)
