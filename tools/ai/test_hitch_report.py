#!/usr/bin/env python3
"""/hitch frame-drop report (user 10-22: "你能做个检测掉帧类似spark的报告吗").

Compiles the real diag/hitch classes (sampler, frame classifier, stats, session) against two tiny stubs (FMLPaths,
RadarAddonMod.LOGGER), then runs a fake render loop: 5 ms frames, every 10th frame spends 80 ms in a method of a
com.yourname.radaraddon class. The report must catch those frames, blame this mod, name the slow method as the entry and
the stack top, and leave fast frames out. Static checks cover the client/server wiring.
"""
import pathlib
import re
import shutil
import subprocess
import sys
import tempfile

ROOT = pathlib.Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon"
FAILS = []


def check(ok, name):
    print(("PASS " if ok else "FAIL ") + name)
    if not ok:
        FAILS.append(name)


STUBS = {
    "net/minecraftforge/fml/loading/FMLPaths.java": """package net.minecraftforge.fml.loading;
public enum FMLPaths { GAMEDIR; public static java.nio.file.Path dir; public java.nio.file.Path get(){ return dir; } }""",
    "com/yourname/radaraddon/RadarAddonMod.java": """package com.yourname.radaraddon;
public class RadarAddonMod { public static final Log LOGGER=new Log();
  public static class Log { public final java.util.List<String> lines=new java.util.ArrayList<>();
    public void info(String f,Object... a){ lines.add(fmt(f,a)); } public void warn(String f,Object... a){ lines.add("WARN "+fmt(f,a)); }
    static String fmt(String f,Object[] a){ for(Object o:a) f=f.replaceFirst("\\\\{\\\\}", java.util.regex.Matcher.quoteReplacement(String.valueOf(o))); return f; } } }""",
    "com/yourname/radaraddon/fake/SlowRadar.java": """package com.yourname.radaraddon.fake;
public final class SlowRadar { public static double sink;
  public static void sweepTerrain(long ms){ long end=System.nanoTime()+ms*1_000_000L; while(System.nanoTime()<end) sink+=Math.sqrt(sink+1); } }""",
    "HitchHarness.java": """import com.yourname.radaraddon.diag.hitch.*;
public class HitchHarness {
  public static void main(String[] a) throws Exception {
    net.minecraftforge.fml.loading.FMLPaths.dir=java.nio.file.Path.of(a[0]);
    HitchSession.start(Thread.currentThread(), 50, 100);
    long last=0, gcLast=HitchSession.gcMillis();
    for(int f=0; f<61; f++){
      long now=System.nanoTime();
      if(last!=0){ double ms=(now-last)/1e6; HitchSession.frame(ms); if(ms>HitchSession.frameLimit()) HitchSession.renderHitch(last,now,ms,HitchSession.gcMillis()-gcLast,"FPS 20"); }
      last=now; gcLast=HitchSession.gcMillis();
      if(f%10==5) com.yourname.radaraddon.fake.SlowRadar.sweepTerrain(80); else Thread.sleep(5);
    }
    System.out.println("STATUS "+HitchSession.status());
    java.nio.file.Path file=HitchSession.stop();
    System.out.println("FILE "+file);
    System.out.println("HEAD "+HitchSession.headline(true));
    System.out.println("SAMPLER_OFF "+!HitchSampler.running());
    System.out.println(java.nio.file.Files.readString(file));
  } }""",
    "FramesHarness.java": """package com.yourname.radaraddon.diag.hitch;
public class FramesHarness { public static void main(String[] a){
  StackTraceElement mixin=new StackTraceElement("net.minecraft.client.renderer.LevelRenderer","handler$zbd000$radaraddon$afterSky","LevelRenderer.java",1);
  StackTraceElement vs=new StackTraceElement("org.valkyrienskies.mod.common.VSGameUtilsKt","toDenseVoxelUpdate","x",1);
  StackTraceElement gl=new StackTraceElement("org.lwjgl.opengl.GL11C","glDrawElements","x",1);
  StackTraceElement mc=new StackTraceElement("net.minecraft.client.renderer.GameRenderer","m_109093_","x",1);
  StackTraceElement emb=new StackTraceElement("me.jellysquid.mods.sodium.client.render.SodiumWorldRenderer","drawChunkLayer","x",1);
  System.out.println("MIXIN "+HitchFrames.modOf(mixin));
  System.out.println("VS "+HitchFrames.modOf(vs));
  System.out.println("GLONLY "+HitchFrames.owner(new StackTraceElement[]{gl,mc}));
  System.out.println("GLEMB "+HitchFrames.owner(new StackTraceElement[]{gl,emb,mc}));
  System.out.println("ENGINE "+HitchFrames.owner(new StackTraceElement[]{mc}));
  System.out.println("ENTRY "+HitchFrames.entry(new StackTraceElement[]{gl,emb,mc}, "Embeddium"));
  java.util.List<HitchTrieNode> ch=new java.util.ArrayList<>();
  for(String s:new String[]{"CampaignRuntime.tick","A.a","B.b","CampaignBodies.spawn","C.c","D.d","ServerChunkCache.beforeAwaitChunk","BlockableEventLoop.m_18701_"}){HitchTrieNode t=new HitchTrieNode(s);t.own=s.startsWith("Campaign");ch.add(t);}
  System.out.println("FOLD "+HitchStats.fold(ch));
  ch.get(3).own=false;
  System.out.println("FOLD0 "+HitchStats.fold(ch));
} }""",
}


def main():
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        check(False, "javac/java available")
        return 1
    with tempfile.TemporaryDirectory() as tmp:
        src, out, game = (pathlib.Path(tmp) / d for d in ("src", "out", "game"))
        game.mkdir()
        for rel, text in STUBS.items():
            f = src / rel if not rel.startswith("FramesHarness") else src / "com/yourname/radaraddon/diag/hitch" / rel
            f.parent.mkdir(parents=True, exist_ok=True)
            f.write_text(text, encoding="utf-8")
        dst = src / "com/yourname/radaraddon/diag/hitch"
        for name in ("HitchRing", "HitchSampler", "HitchFrames", "HitchTrieNode", "HitchStats", "HitchSession"):
            shutil.copy2(SRC / "diag/hitch" / (name + ".java"), dst / (name + ".java"))
        r = subprocess.run([javac, "-encoding", "UTF-8", "-d", str(out), *map(str, src.rglob("*.java"))], capture_output=True, text=True)
        check(r.returncode == 0, "real hitch classes compile against two stubs" + ("" if r.returncode == 0 else ": " + r.stderr[-1500:]))
        if r.returncode != 0:
            return 1
        r = subprocess.run([java, "-cp", str(out), "com.yourname.radaraddon.diag.hitch.FramesHarness"], capture_output=True, text=True)
        f = r.stdout
        check("MIXIN 本模组 radaraddon" in f, "a mixin handler inside an engine class is blamed on its mod")
        check("VS Valkyrien Skies" in f, "known mods by package")
        check("GLONLY 显卡/驱动等待（LWJGL）" in f and "GLEMB Embeddium" in f and "ENGINE Minecraft/Forge 本体" in f,
              "GPU waits go to the mod that issued them; pure engine time is labelled as such")
        check("ENTRY SodiumWorldRenderer.drawChunkLayer" in f, "entry is the outermost frame of the owning mod")
        check("FOLD CampaignRuntime.tick > … 2 层 … > CampaignBodies.spawn > … 2 层 … > ServerChunkCache.beforeAwaitChunk > BlockableEventLoop.m_18701_" in f,
              "a folded chain still names the deepest frame of this mod (10-23: which campaign call waited for a chunk was hidden)")
        check("FOLD0 CampaignRuntime.tick > … 5 层 … > ServerChunkCache.beforeAwaitChunk > BlockableEventLoop.m_18701_" in f, "chains without own frames fold as before")
        r = subprocess.run([java, "-cp", str(out), "HitchHarness", str(game)], capture_output=True, text=True, timeout=120)
        check(r.returncode == 0, "fake render loop with 80 ms frames runs" + ("" if r.returncode == 0 else ": " + r.stderr[-1500:]))
        txt = r.stdout
        print(txt[-3500:])
        m = re.search(r"超过 50 ms 的帧 (\d+) 次", txt)
        check(m is not None and 5 <= int(m.group(1)) <= 7, "the six 80 ms frames are caught, the 5 ms frames are not")
        m = re.search(r"按模组[^\n]*\n\s+([\d.]+)%\s+本模组 radaraddon", txt)
        check(m is not None and float(m.group(1)) >= 80, "slow frames are blamed on this mod (top of the by-mod list)")
        check("SlowRadar.sweepTerrain" in txt.split("各模组入口")[1].split("栈顶热点")[0], "entry names the slow method")
        check("调用树" in txt and "HitchHarness.main" in txt, "call tree from the thread root")
        check("FILE " in txt and "radaraddon/hitch/hitch-" in txt.replace("\\", "/"), "report written under radaraddon/hitch/")
        check("SAMPLER_OFF true" in txt, "stop ends the sampler thread")
        own = txt.split("本模组细分")[1] if "本模组细分" in txt else ""
        check(re.search(r"\n\s+\d+\.\d%\s+SlowRadar.sweepTerrain", own) is not None, "this mod's own tree starts at its entry method (one-frame spikes visible below the 3 % cut)")
        check("HEAD 客户端掉帧主要在：本模组 radaraddon" in txt, "chat headline names the top owner")
        check("p95" in txt and "p99" in txt and "最长" in txt, "frame time percentiles in the header")
    rd = lambda rel: (SRC / rel).read_text(encoding="utf-8")
    disk = rd("client/worldmap/WorldMapDisk.java")
    check("radaraddon-worldmap-io" in disk and "IO.execute(" in disk and "new WorldMapSaveJob(dir, t)" in disk and "PENDING.remove(f, job)" in disk,
          "world map tiles are copied on the client thread and written in the background (hitch 10-22: 53 % of slow frames)")
    check("WorldMapSaveJob queued = PENDING.get(f);" in disk and "PENDING.containsKey(f) ||" in disk, "a tile read back before its write lands comes from the queued copy")
    check("WorldMapDisk.drain(5000);" in rd("client/worldmap/WorldMapEngine.java"), "leaving the world waits for the queued writes")
    tile = rd("client/worldmap/WorldMapTile.java")
    check("UPLOADS_PER_FRAME = 3" in tile and "if (gpuDirty && !uploadAllowed()) return texture == null ? null : texId;" in tile,
          "map panel uploads at most 3 tiles a frame; the rest keep their old texture a frame longer (HUD spikes 10-22)")
    check("if (argb[i] == color && (height == null || height[i] == (short) y)) return;" in tile and "if (argb[i] == color) return;" in tile,
          "re-sampling unchanged ground no longer dirties the tile")
    conv = lambda c: (c & 0xFF00FF00) | ((c >> 16) & 0xFF) | ((c & 0xFF) << 16)
    old = lambda c: (((c >> 24) & 0xFF) << 24) | ((c & 0xFF) << 16) | (((c >> 8) & 0xFF) << 8) | ((c >> 16) & 0xFF)
    check(all(conv(c) == old(c) for c in (0xFF123456, 0x80ABCDEF, 0x00000000, 0xFFFFFFFF, 0x7F00FF01)) and "(c & 0xFF00FF00) | ((c >>> 16) & 0xFF) | ((c & 0xFF) << 16)" in tile,
          "ARGB->ABGR bit swap equals the old per-channel conversion")
    eng = rd("client/worldmap/WorldMapEngine.java")
    check("if (peekResident(0, trx, trz) == null) {" in eng and "if (tileLoadsLeft <= 0) return false;" in eng and "tileLoadsLeft = mapOpen ? 3 : 1;" in eng,
          "sampling reads at most one non-resident tile from disk per tick with the map closed (hitch 10-23: 230 ms tick)")
    sam, node, item = rd("fleet/client/SamModels.java"), rd("fleet/client/SamNode.java"), rd("fleet/client/FleetItemRenderer.java")
    check("supplyAsync(()->load(k),net.minecraft.Util.backgroundExecutor())" in sam and "if(!icon&&!FleetIconCache.baking()){model=MODELS.computeIfAbsent(id,SamModels::load);}" in sam and "else{missed=true;LOADING" in sam,
          "SAM icons parse their model in the background; world rendering still loads on demand")
    check("n.lod(size/64f)" in sam and "icon&&iconQuads!=null?iconQuads:quads" in node and "SamModels.icon=ctx==ItemDisplayContext.GUI&&!FleetIconCache.baking();" in item and "finally{SamModels.icon=false;}" in item,
          "inventory icons skip quads under 1/64 of the model (the cached atlas icon is baked from every quad); held/placed models keep every quad")
    far, bodies = rd("ai/AiFarKeep.java"), rd("campaign/CampaignBodies.java")
    check('"radaraddon_ai_air_lead"' in far and "lead(sl, shipId, x, z, next);" in far and "if (len > LEAD_MAX)" in far and "TELEPORT * TELEPORT" in far,
          "aircraft chunk tickets lead the hull by its velocity, capped, and ignore spawn/pool teleports (10-23 server stalls)")
    check("LAST.remove(shipId);" in far and "dropLead(sl, id);" in far and "now == (long) last[2]" in far, "lead tickets are dropped with the follow ticket; one velocity sample per tick")
    check('if(!spawnChunksReady(l,u.pos)){u.diagnostic="spawn_chunk_not_ready";return false;}' in bodies and "getChunkNow(cx+x,cz+z)==null" in bodies and "SPAWN_READY=2" in bodies,
          "a campaign hull spawns only when the leased square around it is loaded (never loads one itself)")
    check(re.search(r"^final class WorldMapSaveJob\b", rd("client/worldmap/WorldMapSaveJob.java"), re.M) is not None, "save job is a top-level class")
    cl = rd("client/HitchClient.java")
    check('Commands.literal("hitch")' in cl and '"start"' in cl and '"stop"' in cl and '"status"' in cl, "/hitch start|stop|status client command")
    check("TickEvent.RenderTickEvent" in cl and "HitchSession.renderHitch(lastStart, now" in cl, "frames timed start to start; slow ones report their own window")
    check("ClientPlayerNetworkEvent.LoggingOut" in cl and "HitchSession.stop()" in cl, "leaving the world still writes the report")
    sv = rd("diag/hitch/HitchServerHook.java")
    check("HitchSampler.bindServer(Thread.currentThread())" in sv and "HitchSession.serverHitch(tickStart, now" in sv, "integrated server ticks over the limit are sampled too")
    check("if (e.phase != TickEvent.Phase.START || !HitchSession.on()) return;" in sv and "if (!HitchSession.on()) { lastStart = 0; return; }" in cl,
          "costs nothing while not recording")
    for name in ("HitchRing", "HitchTrieNode", "HitchStats", "HitchSession", "HitchSampler", "HitchFrames"):
        check(re.search(r"^(public )?final class " + name + r"\b", rd("diag/hitch/" + name + ".java"), re.M) is not None, f"{name} is a top-level class")
    sess = rd("diag/hitch/HitchSession.java")
    check("Runtime.getRuntime().addShutdownHook(new Thread(HitchSession::saveRunning" in sess and "Thread.sleep(AUTOSAVE_S * 1000)" in sess
          and "StandardCopyOption.ATOMIC_MOVE" in sess, "report autosaved every 30 s through a temp file, and once more on shutdown (a crash lost the whole recording)")
    return 1 if FAILS else 0


if __name__ == "__main__":
    rc = main()
    print(("FAILED: " + "; ".join(FAILS)) if FAILS else "ALL PASS")
    sys.exit(rc)
