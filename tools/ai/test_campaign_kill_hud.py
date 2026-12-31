"""Campaign kill notice: run the real ThreatCanvas clip + KillFx animations + CampaignKillHud against render stubs, plus wiring guards."""
import pathlib
import re
import shutil
import subprocess
import sys
import tempfile

ROOT = pathlib.Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon/campaign"
FAILS = []


def check(ok, why):
    print(("PASS " if ok else "FAIL ") + why)
    if not ok:
        FAILS.append(why)


STUBS = {
    "com/mojang/blaze3d/systems/RenderSystem.java": "package com.mojang.blaze3d.systems; public class RenderSystem { public static void enableBlend(){} public static void defaultBlendFunc(){} public static void disableCull(){} public static void enableCull(){} public static void setShader(java.util.function.Supplier<Object> s){} }",
    "net/minecraft/client/renderer/GameRenderer.java": "package net.minecraft.client.renderer; public class GameRenderer { public static Object getPositionColorShader(){return null;} }",
    "org/joml/Matrix4f.java": "package org.joml; public class Matrix4f {}",
    "com/mojang/blaze3d/vertex/VertexFormat.java": "package com.mojang.blaze3d.vertex; public class VertexFormat { public enum Mode { TRIANGLES } }",
    "com/mojang/blaze3d/vertex/DefaultVertexFormat.java": "package com.mojang.blaze3d.vertex; public class DefaultVertexFormat { public static final VertexFormat POSITION_COLOR=new VertexFormat(); }",
    "com/mojang/blaze3d/vertex/BufferBuilder.java": """package com.mojang.blaze3d.vertex;
public class BufferBuilder { public static int count; public static float minX=1e9f,maxX=-1e9f,minY=1e9f,maxY=-1e9f; boolean open;
  public void begin(VertexFormat.Mode m, VertexFormat f){ if(open) throw new IllegalStateException("begin twice"); open=true; }
  public BufferBuilder vertex(org.joml.Matrix4f m,float x,float y,float z){ if(!open) throw new IllegalStateException("vertex outside begin"); if(!Float.isFinite(x)||!Float.isFinite(y)) throw new IllegalStateException("NaN vertex"); minX=Math.min(minX,x); maxX=Math.max(maxX,x); minY=Math.min(minY,y); maxY=Math.max(maxY,y); return this; }
  public BufferBuilder color(int r,int g,int b,int a){ count++; return this; }
  public void endVertex(){}
  public static void reset(){ count=0; minX=minY=1e9f; maxX=maxY=-1e9f; }
  public RenderedBuffer end(){ if(!open) throw new IllegalStateException("end without begin"); open=false; return new RenderedBuffer(); }
  public static class RenderedBuffer{} }""",
    "com/mojang/blaze3d/vertex/Tesselator.java": "package com.mojang.blaze3d.vertex; public class Tesselator { static final Tesselator I=new Tesselator(); final BufferBuilder b=new BufferBuilder(); public static Tesselator getInstance(){return I;} public BufferBuilder getBuilder(){return b;} }",
    "com/mojang/blaze3d/vertex/BufferUploader.java": "package com.mojang.blaze3d.vertex; public class BufferUploader { public static void drawWithShader(BufferBuilder.RenderedBuffer r){} }",
    "com/mojang/blaze3d/vertex/PoseStack.java": """package com.mojang.blaze3d.vertex;
public class PoseStack { public static int depth; public static float anchor; public static class Pose { public org.joml.Matrix4f pose(){ return new org.joml.Matrix4f(); } }
  public void pushPose(){ depth++; } public void popPose(){ if(--depth<0) throw new IllegalStateException("pose underflow"); }
  public void translate(float x,float y,float z){ if(depth==1) anchor=y; if(!Float.isFinite(x)||!Float.isFinite(y)) throw new IllegalStateException("NaN translate"); }
  public void translate(double x,double y,double z){ translate((float)x,(float)y,(float)z); }
  public void scale(float x,float y,float z){} public Pose last(){ return new Pose(); } }""",
    "net/minecraft/Util.java": "package net.minecraft; public class Util { public static long now; public static long getMillis(){ return now; } }",
    "net/minecraft/client/Options.java": "package net.minecraft.client; public class Options { public boolean hideGui; }",
    "com/mojang/blaze3d/platform/Window.java": "package com.mojang.blaze3d.platform; public class Window { public double getGuiScale(){ return 3; } }",
    "net/minecraft/client/Minecraft.java": "package net.minecraft.client; public class Minecraft { static final Minecraft I=new Minecraft(); public final Options options=new Options(); public final net.minecraft.client.gui.Font font=new net.minecraft.client.gui.Font(); public static Minecraft getInstance(){ return I; } public com.mojang.blaze3d.platform.Window getWindow(){ return new com.mojang.blaze3d.platform.Window(); } }",
    "net/minecraft/client/gui/Font.java": "package net.minecraft.client.gui; public class Font { public final int lineHeight=9; public int width(String s){ return s.length()*8; } }",
    "net/minecraft/client/gui/GuiGraphics.java": """package net.minecraft.client.gui;
public class GuiGraphics { public static final java.util.List<String> TEXT=new java.util.ArrayList<>(); public static int scissors; final com.mojang.blaze3d.vertex.PoseStack p=new com.mojang.blaze3d.vertex.PoseStack();
  public com.mojang.blaze3d.vertex.PoseStack pose(){ return p; }
  public void enableScissor(int a,int b,int c,int d){ if(scissors++>0) throw new IllegalStateException("nested scissor"); if(c<a||d<b) throw new IllegalStateException("inverted scissor"); }
  public void disableScissor(){ scissors--; }
  public int drawString(Font f,String s,int x,int y,int color,boolean shadow){ if(((color>>>24)&255)<8) throw new IllegalStateException("alpha<8 turns opaque"); if ((s.equals("误杀友方单位") || s.equals("蓝组二号")) && (color & 0xFFFFFF) != 0xD98A2B) throw new AssertionError("warning colour");
      TEXT.add(s); return 0; } }""",
    "com/yourname/radaraddon/campaign/CampaignTargetNotice.java": "package com.yourname.radaraddon.campaign; public class CampaignTargetNotice { public static String label(int kind){return null;} }",
    "com/yourname/radaraddon/campaign/client/CampaignFrontHud.java": "package com.yourname.radaraddon.campaign.client; final class CampaignFrontHud { static int bottom; }",
    "KillHarness.java": """import com.yourname.radaraddon.campaign.client.*; import com.mojang.blaze3d.vertex.BufferBuilder; import net.minecraft.client.gui.GuiGraphics;
public class KillHarness {
  public static void main(String[] a){
    // nested rect clip keeps every vertex inside (strokes may bleed by their own half width)
    ThreatCanvas c=new ThreatCanvas(new org.joml.Matrix4f(),.33f); BufferBuilder.reset(); c.begin(); c.push(); c.clipRect(0,0,24,30); ThreatIcons.draw(c,3,1.0); c.pop(); c.end();
    int clipped=BufferBuilder.count; float mx=BufferBuilder.maxX; BufferBuilder.reset(); c.begin(); ThreatIcons.draw(c,3,1.0); c.end();
    System.out.println("clip verts "+clipped+" of "+BufferBuilder.count+" maxX "+mx+" full maxX "+BufferBuilder.maxX);
    BufferBuilder.reset(); c.begin(); c.push(); c.clipRect(0,0,24,30); c.push(); c.translate(30,0); c.clipRect(0,0,10,10); ThreatIcons.draw(c,3,1.0); c.pop(); c.pop(); c.end();
    System.out.println("disjoint clip verts "+BufferBuilder.count);
    int[] kinds={0,1,9,2,7,2,14}; String[] names={"JET","BOMBER","HELI","SHIP","GROUND","BATTLESHIP","TANK"};
    GuiGraphics g=new GuiGraphics();
    for(int v=0;v<7;v++) for(int as=0;as<2;as++){
      CampaignKillHud.clear(); GuiGraphics.TEXT.clear(); net.minecraft.Util.now=1000; CampaignKillHud.accept(kinds[v],v,as==1,180,10);
      int min=Integer.MAX_VALUE, frames=0; for(long ms=0;ms<=4400;ms+=25){ net.minecraft.Util.now=1000+ms; BufferBuilder.reset(); CampaignKillHud.render(g,640,360); if(ms>=150&&ms<=3000){ min=Math.min(min,BufferBuilder.count); frames++; } }
      if(com.mojang.blaze3d.vertex.PoseStack.depth!=0||GuiGraphics.scissors!=0) throw new IllegalStateException("unbalanced pose/scissor");
      boolean title=GuiGraphics.TEXT.contains(as==1?"协助摧毁":"摧毁敌方单位"), reward=GuiGraphics.TEXT.contains("+180 券  +10 研发点");
      System.out.println(names[v]+(as==1?" assist":" kill")+" minVerts "+min+" frames "+frames+" title "+title+" reward "+reward);
      BufferBuilder.reset(); CampaignKillHud.render(g,640,360); System.out.println(names[v]+(as==1?" assist":" kill")+" after "+BufferBuilder.count);
    }
    CampaignKillHud.clear(); GuiGraphics.TEXT.clear();
    for(int k=0;k<3;k++){ net.minecraft.Util.now=20000+k*2000; CampaignKillHud.accept(0,0,false,180,10); CampaignKillHud.render(g,640,360); }
    for(long ms=0;ms<2500;ms+=50){ net.minecraft.Util.now=24000+ms; CampaignKillHud.render(g,640,360); }
    System.out.println("streak badge "+GuiGraphics.TEXT.contains("三杀")+" "+GuiGraphics.TEXT.contains("双杀"));
    CampaignKillHud.clear(); GuiGraphics.TEXT.clear(); net.minecraft.Util.now=40000; CampaignKillHud.accept(0,0,false,1,1); net.minecraft.Util.now=50000; CampaignKillHud.accept(0,0,false,1,1);
    for(long ms=0;ms<1500;ms+=50){ net.minecraft.Util.now=50000+ms; CampaignKillHud.render(g,640,360); }
    System.out.println("no streak after 10 s "+!GuiGraphics.TEXT.contains("双杀"));
    CampaignKillHud.clear(); for(int k=0;k<7;k++){ net.minecraft.Util.now=60000+k*100; CampaignKillHud.accept(3,5,k%2==1,600,30); }
    net.minecraft.Util.now=60000+700+460; BufferBuilder.reset(); CampaignKillHud.render(g,640,360); System.out.println("burst ok verts "+BufferBuilder.count);
    CampaignKillHud.accept(99,42,false,1,1); net.minecraft.Util.now+=600; CampaignKillHud.render(g,640,360); System.out.println("bad ids ok");
    CampaignKillHud.clear(); GuiGraphics.TEXT.clear(); net.minecraft.Util.now=90000; CampaignKillHud.accept(-1,0,false,0,0);
    for(long ms=0;ms<3000;ms+=25){ net.minecraft.Util.now=90000+ms; CampaignKillHud.render(g,640,360); }
    boolean anyReward=false; for(String t:GuiGraphics.TEXT) if(t.contains("券")) anyReward=true;
    CampaignKillHud.accept(-1,6,false,0,0); for(long ms=3000;ms<4600;ms+=25){ net.minecraft.Util.now=90000+ms; CampaignKillHud.render(g,640,360); }
    System.out.println("ai tank name "+GuiGraphics.TEXT.contains("敌方坦克"));
    System.out.println("ai kill name "+GuiGraphics.TEXT.contains("敌方战斗机")+" title "+GuiGraphics.TEXT.contains("摧毁敌方单位")+" reward "+anyReward);
    CampaignKillHud.clear(); GuiGraphics.TEXT.clear(); net.minecraft.Util.now=100000;
    CampaignKillHud.friendly("蓝组二号"); CampaignKillHud.render(g,640,360);
    float warningY=com.mojang.blaze3d.vertex.PoseStack.anchor;
    if(warningY<196 || warningY>280)throw new AssertionError("warning position "+warningY);
    if(!GuiGraphics.TEXT.equals(java.util.List.of("误杀友方单位","蓝组二号")))throw new AssertionError(GuiGraphics.TEXT);
    net.minecraft.Util.now+=1200; GuiGraphics.TEXT.clear(); CampaignKillHud.render(g,640,360);
    if(!GuiGraphics.TEXT.equals(java.util.List.of("误杀友方单位","蓝组二号")))throw new AssertionError(GuiGraphics.TEXT);
    CampaignKillHud.accept(0,0,false,1,1); CampaignKillHud.friendly("蓝组二号"); CampaignKillHud.accept(0,0,false,1,1);
    net.minecraft.Util.now+=2000; GuiGraphics.TEXT.clear(); CampaignKillHud.render(g,640,360);
    if(!GuiGraphics.TEXT.contains("双杀") || GuiGraphics.TEXT.contains("三杀") || GuiGraphics.TEXT.contains("四杀"))throw new AssertionError(GuiGraphics.TEXT);
    CampaignKillHud.clear(); GuiGraphics.TEXT.clear();
    CampaignKillHud.friendly("蓝组二号");
    for(int k=0;k<8;k++) CampaignKillHud.accept(0,0,false,1,1);
    CampaignKillHud.render(g,640,360);
    if(!GuiGraphics.TEXT.contains("蓝组二号"))throw new AssertionError("warning lost to same-frame burst");
    net.minecraft.Util.now+=3600; GuiGraphics.TEXT.clear(); CampaignKillHud.render(g,640,360);
    if(GuiGraphics.TEXT.contains("蓝组二号"))throw new AssertionError("warning expired");
    System.out.println("friendly warning pass y="+warningY);
  } }""",
}


def main():
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        check(False, "javac/java available")
        return 1
    with tempfile.TemporaryDirectory() as tmp:
        src = pathlib.Path(tmp) / "src"
        out = pathlib.Path(tmp) / "out"
        for rel, text in STUBS.items():
            f = src / rel
            f.parent.mkdir(parents=True, exist_ok=True)
            f.write_text(text, encoding="utf-8")
        dst = src / "com/yourname/radaraddon/campaign/client"
        dst.mkdir(parents=True, exist_ok=True)
        for name in ("ThreatPath.java", "ThreatCanvas.java", "ThreatRecording.java", "ThreatIcons.java", "KillFx.java", "CampaignKillEntry.java", "CampaignKillHud.java"):
            shutil.copy2(SRC / "client" / name, dst / name)
        shutil.copy2(SRC / "CampaignKind.java", src / "com/yourname/radaraddon/campaign/CampaignKind.java")
        r = subprocess.run([javac, "-encoding", "UTF-8", "-d", str(out), *map(str, src.rglob("*.java"))], capture_output=True, text=True)
        check(r.returncode == 0, "real ThreatCanvas/KillFx/CampaignKillHud compile against render stubs" + ("" if r.returncode == 0 else ": " + r.stderr[-1500:]))
        if r.returncode != 0:
            return 1
        r = subprocess.run([java, "-Dfile.encoding=UTF-8", "-cp", str(out), "KillHarness"], capture_output=True, encoding="utf-8")
        check(r.returncode == 0, "every kind, kill and assist, 0-4.4 s: no NaN, begin/end, pose or scissor misuse" + ("" if r.returncode == 0 else ": " + r.stderr[-1500:]))
        txt = r.stdout
        print(txt)
        m = re.search(r"clip verts (\d+) of (\d+) maxX ([\d.]+) full maxX ([\d.]+)", txt)
        check(m is not None and 0 < int(m.group(1)) < int(m.group(2)) and float(m.group(3)) <= 25.5 < float(m.group(4)),
              "clipRect cuts fills and strokes at the rectangle (FTR jet: left half only)")
        check("disjoint clip verts 0" in txt, "nested clips intersect (disjoint rects draw nothing)")
        for name in ("JET", "BOMBER", "HELI", "SHIP", "GROUND", "BATTLESHIP", "TANK"):
            for mode in ("kill", "assist"):
                m = re.search(name + " " + mode + r" minVerts (\d+) frames (\d+) title (\w+) reward (\w+)", txt)
                check(m is not None and int(m.group(1)) > 40 and int(m.group(2)) > 100, f"{name} {mode}: geometry in every frame until the fade")
                check(m is not None and m.group(3) == "true" and m.group(4) == "true", f"{name} {mode}: title and final reward share are drawn")
                check(re.search(name + " " + mode + r" after 0\b", txt) is not None, f"{name} {mode}: gone after its life")
        check("friendly warning pass" in txt, "amber friendly warning shows the unit without rewards or streak credit")
        check("streak badge true true" in txt, "kills within 8 s show 双杀 then 三杀")
        check("no streak after 10 s true" in txt, "streak resets after 8 s")
        check("burst ok" in txt and "bad ids ok" in txt, "7 notices at once (capped at 4) and out-of-range ids do not crash")
        check("ai tank name true" in txt, "AI tank outside the campaign is named 敌方坦克")
        check("ai kill name true title true reward false" in txt, "AI kill outside the campaign: name by class, no reward line")

    rd = lambda rel: (SRC / rel).read_text(encoding="utf-8")
    net = rd("CampaignNetwork.java")
    version = re.search(r'VERSION="(\d+)"', net)
    check(version and int(version[1]) >= 31 and "registerMessage(2,CampaignKillPacket.class" in net and "sendKill(" in net, "campaign channel registers the kill packet as message 2")
    pk = rd("CampaignKillPacket.java")
    check("case ARMOR, T72, TOR, GEPARD, SMERCH -> 6;" in pk and "TANK = 6, COUNT = 7" in rd("client/KillFx.java"), "tracked turret vehicles (and the Smerch, MLRS-1) use the tank animation (user 10-22)")
    feed = rd("KillFeed.java")
    ev = (SRC.parent / "combat/ShipDamageEvents.java").read_text(encoding="utf-8")
    ws = (SRC.parent / "destruction/WeaponDestructionService.java").read_text(encoding="utf-8")
    check("CampaignCombat.crew(e.level,e.attackerShipId,e.targetShipId,e.gameTime)" in rd("CampaignEvents.java") and "CampaignCombat.crew(e.level, e.attackerShipId, e.targetShipId, e.gameTime)" in feed
          and "ShipDamageEvents.recentLaunchShip(target,tick)" in rd("CampaignCombat.java"),
          "rack rounds with no player owner credit the crew of the ship that launched them (user 10-22, second pass)")
    check("BreadMissileVsSafety.launchShipId(source)" in ev and "noteLaunch(level, targetShipId, launchShipOf(source));" in ev,
          "the rack launch tag (launch_ship) is read: player racks never set the AI host tag attackerShipId uses")
    check("ShipDamageEvents.launchShipOf(source)" in (SRC.parent / "destruction/WeaponDestruction.java").read_text(encoding="utf-8")
          and "launch==null?0L:launch" in ws, "delayed block damage keeps the launching ship taken while the round existed")
    check("public final long attackerShipId;" in (SRC.parent / "combat/ShipDamageEvent.java").read_text(encoding="utf-8") and "return ShipDamageAttacker.resolve(ownerShip, launchShip);" in ev,
          "ShipDamageEvent.attackerShipId keeps its meaning (insurance claims)")
    check('n.contains("t-72")' in feed and 'return 6;' in feed, "TAOV tanks get the tank animation")
    check("CampaignKillHud.accept(" in pk and "DistExecutor.unsafeRunWhenOn(Dist.CLIENT" in pk, "kill packet reaches the client HUD on the client only")
    rw = rd("CampaignRewards.java")
    check("int top=0;" in rw and "CampaignNetwork.sendKill(killer,new CampaignKillPacket(" in rw
          and "(byte)u.kind.ordinal(),CampaignKillPacket.visual(u),i!=top,m,r))" in rw
          and rw.index("if(friendly.contains(s.getKey()))continue;") < rw.index("d.rewards.putIfAbsent("),
          "only hostile contributors get a notice with their own share, with assists below the top share")
    check("if(u.settled)return;" in rw, "a settled unit never notifies twice")
    kf = rd("KillFeed.java")
    check('contains("NO_MASS")' in kf and '"isFriendly"' in kf and "CampaignRuntime.unit(sl, shipId) != null) return;" in kf,
          "every enemy AI kill (TAOV NO_MASS, not friendly, not a campaign unit) notifies (user 10-22)")
    check('"contribution"' in kf and "HITS.get(shipId)" in kf and "!p.getUUID().equals(top)" in kf, "kill to the largest contributor (TAOV map, else our weapon hits), others assist")
    check("boolean notify=l!=null&&KillFeed.claim(l,u.shipId);" in rw and "if (!online.isEmpty() && !claim(sl, shipId)) return;" in kf
          and kf.index("if (friendly) return;") < kf.index("CampaignNetwork.sendKill("), "one notice per hull across campaign and TAOV paths")
    mix = (SRC.parent / "mixin/taov/MixinTaovBattleDestruction.java").read_text(encoding="utf-8")
    check('"com.yourname.radaraddon.campaign.KillFeed"' in mix and "radar$kill.invoke(null, level, data, destruction, destructionPos, shipId)" in mix, "TAOV destruction hook calls KillFeed reflectively (no hard reference)")
    check("CampaignRewards.destroyed(l,d,u);" in rd("CampaignCombat.java"), "killing blow passes the level so notices can be sent")
    ev = rd("client/CampaignThreatHudEvents.java")
    check('registerAboveAll("campaign_kill"' in ev and "CampaignKillHud.render(g, w, h)" in ev, "kill overlay registered")
    check("CampaignKillHud.clear()" in rd("client/CampaignThreatHudLogout.java"), "logout clears kill notices")
    hud = rd("client/CampaignKillHud.java")
    check("if (mc.options.hideGui) return;" in hud and "STREAK_MS = 8000" in hud and "MAX = 4" in hud, "F1 hides it; 8 s streak window; at most 4 on screen")
    check("Math.max(height * .12f, CampaignFrontHud.bottom + 8)" in hud and "bottom=y;" in rd("client/CampaignFrontHud.java"), "notice sits at the top, below the stronghold panel (user 10-22)")
    check("TITLE = 0xFFFFFF" in hud and "int titleCol = e.assist ? ASSIST : TITLE;" in hud and "REWARD = 0xFFD25C" in hud, "white scheme: white title, grey names, gold reward")
    check("public final class CampaignKillHud" in hud and "final class CampaignKillEntry" in rd("client/CampaignKillEntry.java"), "render-path data are top-level classes")
    late = rd("client/CampaignKillHudLate.java")
    check("overlayDrew = true;" in hud and "if (!overlayDrew) draw(g, width, height);" in hud
          and "EventPriority.LOWEST" in late and "RenderGuiEvent.Post" in late and "public final class CampaignKillHudLate" in late,
          "a view that cancels overlays (EO pod) still shows the notice, drawn last (user 10-22)")
    return 1 if FAILS else 0


if __name__ == "__main__":
    rc = main()
    print(("FAILED: " + "; ".join(FAILS)) if FAILS else "ALL PASS")
    sys.exit(rc)
