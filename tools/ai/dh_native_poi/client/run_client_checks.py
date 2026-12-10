#!/usr/bin/env python3
"""Check native-DH client routing, lease lifecycle, and the actual 1.20.1 packet API.

Uses production Config/Network/DhPoiDemandPacket/DhPoiClientLease/DhPoiClient/
DhGroundClient/ClientHooks/settings screen. Minecraft APIs and FriendlyByteBuf are
real in the API/packet pass. A second pass substitutes Minecraft and downstream
renderer/DH boundaries to drive the actual client entry point and a delayed DH
group completion without a game/GL context. This is not Forge or visual acceptance.
"""
import argparse
from pathlib import Path
import subprocess

ROOT = Path(__file__).resolve().parents[4]
HERE = Path(__file__).resolve().parent
P = "com/yourname/radaraddon/"
D = P + "dhground/"
C = D + "client/"

COMMON = {
    P + "RadarAddonMod.java": '''package com.yourname.radaraddon;
public final class RadarAddonMod { public static final String MOD_ID="radaraddon";
public static final org.slf4j.Logger LOGGER=org.slf4j.LoggerFactory.getLogger("native-client-check"); }''',
    "com/electronwill/nightconfig/core/UnmodifiableConfig.java": '''package com.electronwill.nightconfig.core;
public interface UnmodifiableConfig { java.util.Set<Entry> entrySet(); interface Entry {String getKey(); Object getValue();} }''',
    "net/minecraftforge/common/ForgeConfigSpec.java": '''package net.minecraftforge.common;
public final class ForgeConfigSpec {
 public static boolean UNLOADED; public static int SAVES;
 public void save(){SAVES++;} public com.electronwill.nightconfig.core.UnmodifiableConfig getValues(){return ()->java.util.Set.of();}
 public static class ConfigValue<T> {private T value; ConfigValue(T v){value=v;} public T get(){if(UNLOADED)throw new IllegalStateException("not loaded");return value;} public void set(T v){value=v;} public void save(){SAVES++;}}
 public static final class BooleanValue extends ConfigValue<Boolean>{BooleanValue(boolean v){super(v);}}
 public static final class IntValue extends ConfigValue<Integer>{IntValue(int v){super(v);}}
 public static final class DoubleValue extends ConfigValue<Double>{DoubleValue(double v){super(v);}}
 public static final class Builder {
  public Builder push(String s){return this;} public Builder pop(){return this;} public Builder comment(String...s){return this;}
  public BooleanValue define(String k,boolean v){return new BooleanValue(v);}
  public IntValue defineInRange(String k,int v,int lo,int hi){return new IntValue(v);}
  public DoubleValue defineInRange(String k,double v,double lo,double hi){return new DoubleValue(v);}
  public <T> ConfigValue<T> defineInList(String k,T v,java.util.Collection<? extends T> values){return new ConfigValue<T>(v);}
  public ForgeConfigSpec build(){return new ForgeConfigSpec();}
 }
}''',
    "net/minecraftforge/api/distmarker/Dist.java": 'package net.minecraftforge.api.distmarker; public enum Dist {CLIENT,DEDICATED_SERVER}',
    "net/minecraftforge/fml/common/Mod.java": '''package net.minecraftforge.fml.common;
public @interface Mod { @interface EventBusSubscriber {String modid(); net.minecraftforge.api.distmarker.Dist[] value() default {}; Bus bus() default Bus.FORGE; enum Bus{FORGE,MOD}}}''',
    "net/minecraftforge/eventbus/api/SubscribeEvent.java": 'package net.minecraftforge.eventbus.api; public @interface SubscribeEvent {EventPriority priority() default EventPriority.NORMAL;}',
    "net/minecraftforge/eventbus/api/EventPriority.java": 'package net.minecraftforge.eventbus.api; public enum EventPriority {HIGHEST,HIGH,NORMAL,LOW,LOWEST}',
    "net/minecraftforge/fml/ModList.java": '''package net.minecraftforge.fml;
public final class ModList {public static boolean DH=true; private static final ModList ONE=new ModList(); public static ModList get(){return ONE;} public boolean isLoaded(String n){return DH && n.equals("distanthorizons");}}''',
    "net/minecraftforge/event/TickEvent.java": '''package net.minecraftforge.event;
public class TickEvent {public enum Phase{START,END} public static class ClientTickEvent {public final Phase phase;public ClientTickEvent(Phase p){phase=p;}} public static class RenderTickEvent {public final Phase phase;public RenderTickEvent(Phase p){phase=p;}}}''',
    "net/minecraftforge/client/event/ClientPlayerNetworkEvent.java": '''package net.minecraftforge.client.event;
public class ClientPlayerNetworkEvent {public static class LoggingOut extends ClientPlayerNetworkEvent {}}''',
    "net/minecraftforge/client/event/RegisterClientCommandsEvent.java": '''package net.minecraftforge.client.event;
public class RegisterClientCommandsEvent {public com.mojang.brigadier.CommandDispatcher<net.minecraft.commands.CommandSourceStack> getDispatcher(){return new com.mojang.brigadier.CommandDispatcher<>();}}''',
    "net/minecraftforge/network/NetworkDirection.java": 'package net.minecraftforge.network; public enum NetworkDirection {PLAY_TO_SERVER,PLAY_TO_CLIENT}',
    "net/minecraftforge/network/NetworkEvent.java": '''package net.minecraftforge.network;
public final class NetworkEvent {public static class Context {public final java.util.List<Runnable> queued=new java.util.ArrayList<>();public boolean handled;public int senderReads;
 public java.util.concurrent.CompletableFuture<Void> enqueueWork(Runnable r){queued.add(r);return java.util.concurrent.CompletableFuture.completedFuture(null);}
 public net.minecraft.server.level.ServerPlayer getSender(){senderReads++;return null;} public void setPacketHandled(boolean h){handled=h;}}}''',
    "net/minecraftforge/network/simple/SimpleChannel.java": '''package net.minecraftforge.network.simple;
import java.util.*;import java.util.function.*;import net.minecraft.network.*;import net.minecraftforge.network.*;
public final class SimpleChannel {
 public boolean remote=true;public final List<Object> sent=new ArrayList<>();public final Map<Integer,Class<?>> types=new LinkedHashMap<>();public final Map<Integer,NetworkDirection> directions=new LinkedHashMap<>();
 public boolean isRemotePresent(Connection c){return remote;}public void sendToServer(Object o){sent.add(o);}
 public <T> void registerMessage(int id,Class<T> type,BiConsumer<T,FriendlyByteBuf> enc,Function<FriendlyByteBuf,T> dec,BiConsumer<T,Supplier<NetworkEvent.Context>> h,Optional<NetworkDirection> dir){if(types.put(id,type)!=null)throw new AssertionError("duplicate ID");directions.put(id,dir.orElse(null));}
}''',
    "net/minecraftforge/network/NetworkRegistry.java": '''package net.minecraftforge.network;
public final class NetworkRegistry {public static net.minecraftforge.network.simple.SimpleChannel newSimpleChannel(net.minecraft.resources.ResourceLocation id,java.util.function.Supplier<String> version,java.util.function.Predicate<String> a,java.util.function.Predicate<String> b){return new net.minecraftforge.network.simple.SimpleChannel();}}''',
    P + "dh/DhPoiServer.java": '''package com.yourname.radaraddon.dh;
public final class DhPoiServer {public static void demand(net.minecraft.server.level.ServerPlayer p,boolean e,int r){throw new AssertionError("server boundary should not run without sender");}}''',
    P + "client/ParticleWaterDepth.java": 'package com.yourname.radaraddon.client;public final class ParticleWaterDepth {public static boolean skipFrame(){return false;}}',
    P + "client/ShaderPipelineCompat.java": 'package com.yourname.radaraddon.client;public final class ShaderPipelineCompat {public static boolean shadowPass(){return false;}}',
    "com/seibel/distanthorizons/core/pos/DhSectionPos.java": '''package com.seibel.distanthorizons.core.pos;
public final class DhSectionPos {public static int calls;public static int getBlockWidth(long p){calls++;return 64;}public static int getMinCornerBlockX(long p){calls++;return 0;}public static int getMinCornerBlockZ(long p){calls++;return 0;}}''',
    D + "DhGroundColours.java": 'package com.yourname.radaraddon.dhground; public final class DhGroundColours {public static final int SIDE=16,PALETTE=255;}',
    D + "DhGroundFine.java": 'package com.yourname.radaraddon.dhground; public final class DhGroundFine {}',
    C + "DhGroundMesh.java": '''package com.yourname.radaraddon.dhground.client;
import com.yourname.radaraddon.dhground.*;
public final class DhGroundMesh {public static boolean FORCE_ON;public static int ticks,falls,forgot,accepted;
 public static boolean on(){return FORCE_ON || DhGroundConfig.legacyTerrain()&&DhGroundConfig.mesh();}static void fallBack(){falls++;}
 static void tick(net.minecraft.client.Minecraft mc,net.minecraft.world.phys.Vec3 p,long now){ticks++;}static void forget(){forgot++;}
 static void accept(DhGroundTile[] t){accepted++;}public static String status(){return "mesh boundary";}}''',
    C + "DhGroundObjectClient.java": '''package com.yourname.radaraddon.dhground.client;
public final class DhGroundObjectClient {public static int ticks,stopped,accepted;static void tick(net.minecraft.client.Minecraft mc,net.minecraft.world.phys.Vec3 p){ticks++;}static void stopDemand(net.minecraft.client.Minecraft mc){stopped++;}static void accept(String d,long e,long s,Object c){accepted++;}}''',
    C + "DhGroundSelfCheck.java": '''package com.yourname.radaraddon.dhground.client;
public final class DhGroundSelfCheck {static void clientTick(net.minecraft.client.Minecraft mc){}static void tickTime(long ns){}}''',
    C + "FarFxDepth.java": '''package com.yourname.radaraddon.dhground.client; public final class FarFxDepth {public static int releases;static void release(){releases++;}}''',
    C + "DhGroundLook.java": '''package com.yourname.radaraddon.dhground.client;
public final class DhGroundLook {static DhGroundLook of(net.minecraft.core.Registry<net.minecraft.world.level.biome.Biome> r,int id){return new DhGroundLook();}}''',
    C + "DhGroundDraw.java": '''package com.yourname.radaraddon.dhground.client;
public final class DhGroundDraw {
 public static int levels;public static java.util.concurrent.CountDownLatch started=new java.util.concurrent.CountDownLatch(1),resume=new java.util.concurrent.CountDownLatch(1),removed=new java.util.concurrent.CountDownLatch(1);
 public static Object removedWorld;public static long removedId;public static Thread removeThread;
 public static Object level(Object l){levels++;return null;}public static String problem(){return "boundary";}
 public static long group(Object world,String n,java.util.List<Object> b){started.countDown();try{if(!resume.await(5,java.util.concurrent.TimeUnit.SECONDS))throw new AssertionError("test did not resume worker");}catch(InterruptedException e){throw new AssertionError(e);}return 42;}
 public static boolean remove(Object world,long id){removedWorld=world;removedId=id;removeThread=Thread.currentThread();removed.countDown();return true;}
 public static int hasData(Object world,int x,int z){return 0;}public static java.util.List<Object> boxes(com.yourname.radaraddon.dhground.DhGroundTile t,DhGroundLook[] l){return java.util.List.of(new Object());}
}''',
    C + "DhGroundTruthClient.java": '''package com.yourname.radaraddon.dhground.client;public final class DhGroundTruthClient {public static int received;static void received(com.yourname.radaraddon.dhground.DhGroundTruthPacket p){received++;}}''',
    C + "DhGroundFlightRadius.java": '''package com.yourname.radaraddon.dhground.client;public final class DhGroundFlightRadius {static void received(com.yourname.radaraddon.dhground.DhGroundRadiusPacket p){}}''',
}

for name in ["Ask", "Tiles", "Truth", "Radius", "FlightPreference", "Object", "ObjectDemand"]:
    typ = "DhGround" + name + "Packet"
    fields = ""
    if name == "Ask": fields = "public static final int MOST=64;public DhGroundAskPacket(long[] k,boolean c){}"
    if name == "Tiles": fields = "public int world;public DhGroundTile[] tiles=new DhGroundTile[0];"
    if name == "Object": fields = 'public String dimension="minecraft:overworld";public long epoch,subscription;public Object chunk;'
    COMMON[D + typ + ".java"] = f'''package com.yourname.radaraddon.dhground;
public class {typ} {{{fields}
public static void encode({typ} p,net.minecraft.network.FriendlyByteBuf b){{}}
public static {typ} decode(net.minecraft.network.FriendlyByteBuf b){{return null;}}
public static void handle({typ} p,java.util.function.Supplier<net.minecraftforge.network.NetworkEvent.Context> c){{}}
}}'''

SIMULATED = {
    "net/minecraft/network/Connection.java": '''package net.minecraft.network;public class Connection {public boolean connected=true;public boolean isConnected(){return connected;}}''',
    "net/minecraft/client/multiplayer/ClientPacketListener.java": '''package net.minecraft.client.multiplayer;public class ClientPacketListener {public final net.minecraft.network.Connection connection=new net.minecraft.network.Connection();public net.minecraft.network.Connection getConnection(){return connection;}}''',
    "net/minecraft/client/player/LocalPlayer.java": '''package net.minecraft.client.player;public class LocalPlayer {public net.minecraft.world.phys.Vec3 position(){return net.minecraft.world.phys.Vec3.ZERO;}public void displayClientMessage(net.minecraft.network.chat.Component c,boolean a){}}''',
    "net/minecraft/world/level/dimension/DimensionType.java": '''package net.minecraft.world.level.dimension;public class DimensionType {public boolean ceiling;public boolean hasCeiling(){return ceiling;}}''',
    "net/minecraft/client/multiplayer/ClientChunkCache.java": '''package net.minecraft.client.multiplayer;public class ClientChunkCache {public boolean hasChunk(int x,int z){return false;}}''',
    "net/minecraft/client/multiplayer/ClientLevel.java": '''package net.minecraft.client.multiplayer;
public class ClientLevel {
 public final net.minecraft.world.level.dimension.DimensionType type=new net.minecraft.world.level.dimension.DimensionType();
 public net.minecraft.world.level.dimension.DimensionType dimensionType(){return type;}
 public net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dimension(){return net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,new net.minecraft.resources.ResourceLocation("minecraft","overworld"));}
 public ClientChunkCache getChunkSource(){return new ClientChunkCache();} public net.minecraft.core.RegistryAccess registryAccess(){return null;}
}''',
    "net/minecraft/client/Camera.java": '''package net.minecraft.client;public class Camera {public boolean isInitialized(){return false;}public net.minecraft.world.phys.Vec3 getPosition(){return net.minecraft.world.phys.Vec3.ZERO;}}''',
    "net/minecraft/client/Options.java": '''package net.minecraft.client;public class Options {public int getEffectiveRenderDistance(){return 8;}}''',
    "net/minecraft/client/renderer/GameRenderer.java": '''package net.minecraft.client.renderer;public class GameRenderer {public net.minecraft.client.Camera getMainCamera(){return new net.minecraft.client.Camera();}}''',
    "net/minecraft/client/Minecraft.java": '''package net.minecraft.client;
public class Minecraft {
 private static final Minecraft ONE=new Minecraft();public static Minecraft getInstance(){return ONE;}
 public net.minecraft.client.multiplayer.ClientLevel level=new net.minecraft.client.multiplayer.ClientLevel();
 public net.minecraft.client.player.LocalPlayer player=new net.minecraft.client.player.LocalPlayer();
 public net.minecraft.client.multiplayer.ClientPacketListener connection=new net.minecraft.client.multiplayer.ClientPacketListener();
 public Options options=new Options();public net.minecraft.client.renderer.GameRenderer gameRenderer=new net.minecraft.client.renderer.GameRenderer();
 public net.minecraft.client.multiplayer.ClientPacketListener getConnection(){return connection;}
 public final java.util.concurrent.ConcurrentLinkedQueue<Runnable> queued=new java.util.concurrent.ConcurrentLinkedQueue<>();
 public void execute(Runnable r){queued.add(r);}public void drain(){Runnable r;while((r=queued.poll())!=null)r.run();}
 public void setScreen(net.minecraft.client.gui.screens.Screen s){}
}''',
}

PRODUCTION = [D + n + ".java" for n in (
    "DhGroundConfig", "DhGroundNetwork", "DhGroundChannelVersion", "DhPoiDemandPacket", "DhGroundObjectDelivery",
    "DhGroundTile", "DhGroundGroupRule", "DhGroundLane", "DhGroundMotion", "DhGroundQuiet", "DhGroundRate")]
PRODUCTION += [C + n + ".java" for n in (
    "DhPoiClientLease", "DhPoiClient", "DhGroundClient", "DhGroundClientHooks", "DhGroundCell", "DhGroundShown", "FarAtmosphereScreen",
    "DhGroundDhCoverage", "DhGroundDhFootprint")]


def compile_pass(out, classpath, simulated=False, before=None):
    out.mkdir(parents=True, exist_ok=True)
    fixtures = dict(COMMON)
    if simulated:
        fixtures.update(SIMULATED)
    files = []
    for name in PRODUCTION:
        if simulated and name.endswith("FarAtmosphereScreen.java"):
            continue
        files.append(before if before and name.endswith("/DhGroundClient.java") else ROOT / "src/main/java" / name)
    for name, body in fixtures.items():
        path = out / "fixtures" / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(body, encoding="utf-8")
        files.append(path)
    files.append(HERE / ("DhNativeRoutingChecks.java" if simulated else "DhPoiLeaseChecks.java"))
    classes = out / "classes"
    classes.mkdir(exist_ok=True)
    result = subprocess.run(["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "17", "-target", "17",
                             "-Xlint:-options", "-proc:none", "-encoding", "UTF-8", "-cp", classpath,
                             "-sourcepath", str(out / "empty"), "-d", str(classes), *map(str, files)],
                            text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    (out / "compile.log").write_text("compiler_exit_code=" + str(result.returncode) + "\n" + result.stdout)
    print(result.stdout, end="", flush=True)
    if result.returncode:
        raise SystemExit(result.returncode)
    test = "DhNativeRoutingChecks" if simulated else "DhPoiLeaseChecks"
    command = ["java", "-ea", "-Xmx512m", "-cp", str(classes) + ":" + classpath,
               "com.yourname.radaraddon.dhground.client." + test]
    if before:
        command.append("native-only")
    result = subprocess.run(command, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    (out / "checks.log").write_text("exit_code=" + str(result.returncode) + "\n" + result.stdout)
    print(result.stdout, end="", flush=True)
    return result


def render_guards(out):
    """Source boundary checks only; GL rendering is intentionally not simulated as visual proof."""
    text = (ROOT / "src/main/java" / C / "DhGroundMesh.java").read_text()
    render = text[text.index("private static void render("):text.index("private static void render(") + 1200]
    assert render.index("FarFxDepth.beginFrame()") < render.index("if (!DhGroundConfig.legacyTerrain()) return;")
    assert render.index("if (!DhGroundConfig.legacyTerrain()) return;") < render.index("DhGroundComposite.frameStart()")
    tick = text[text.index("public static void onRenderTick("):text.index("public static void onRenderTick(") + 350]
    assert tick.index("if (!DhGroundConfig.legacyTerrain()) return;") < tick.index("DhGroundMeshAfterPack.frameStart()")
    assert "return DhGroundConfig.legacyTerrain() && DhGroundConfig.mesh()" in text
    hdr = (ROOT / "src/main/java" / C / "DhGroundPackHdr.java").read_text()
    assert "!DhGroundConfig.legacyTerrain()" in hdr
    clouds = (ROOT / "src/main/java" / C / "cloud/CumulusRenderer.java").read_text()
    assert "DhGroundConfig.volumeClouds()" in clouds and "legacyTerrain()" not in clouds
    (out / "render-source-guards.log").write_text(
        "Source guards: native/off returns before FarMesh render work, shared frame depth reset retained, "
        "HDR legacy gate present, independent volumetric cloud switch retained. NOT a GL/visual test.\n")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--classpath", required=True, type=Path, help="Text file of the official mapped 1.20.1 client + matching runtime jars")
    parser.add_argument("--output", required=True, type=Path)
    parser.add_argument("--before-client", type=Path, help="Frozen original DhGroundClient.java for a local routing counterexample")
    args = parser.parse_args()
    cp = args.classpath.read_text().strip()
    if compile_pass(args.output / "real-api", cp).returncode:
        raise SystemExit(1)
    if compile_pass(args.output / "client-boundaries", cp, simulated=True).returncode:
        raise SystemExit(1)
    render_guards(args.output)
    if args.before_client:
        before = compile_pass(args.output / "before-entry-point", cp, simulated=True, before=args.before_client)
        if before.returncode == 0 or "native executed legacy terrain" not in before.stdout:
            raise SystemExit("Expected the frozen actual entry point to fail native routing; got another outcome")
        print("Frozen old client entry-point counterexample: observed legacy terrain work in native mode", flush=True)
    print("Checks complete; real packet/client API + explicit client/Forge/DH boundaries; no game rendering or FPS claim", flush=True)


if __name__ == "__main__":
    main()
