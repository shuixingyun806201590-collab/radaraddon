#!/usr/bin/env python3
"""Compile observed server production against actual mapped Minecraft, then exercise bounds and subscriptions.

Forge/event/network transport and unchanged project integration points are explicit compile fixtures.
No Minecraft class is replaced. This does NOT launch Forge or claim an end-to-end live server test.
"""
import argparse
from pathlib import Path
import shutil
import subprocess

ROOT = Path(__file__).resolve().parents[3]
HERE = Path(__file__).resolve().parent
P = "com/yourname/radaraddon/"
FIXTURES = {
    P + "RadarAddonMod.java": """package com.yourname.radaraddon;
public final class RadarAddonMod { public static final String MOD_ID="radaraddon";
 public static final org.slf4j.Logger LOGGER=com.mojang.logging.LogUtils.getLogger(); }
""",
    P + "dhground/DhGroundConfig.java": """package com.yourname.radaraddon.dhground;
public final class DhGroundConfig { public static boolean server(){return true;} public static boolean meshObjects(){return true;}
 public static int meshObjectsRadius(){return 2048;}
 public static boolean meshObjectsGenerate(){return true;} public static int meshObjectsGenerationConcurrency(){return 2;}
 public static double meshObjectsGenerationMaxMspt(){return 35;} public static boolean meshObjectsDhImport(){return true;} }
""",
    P + "vs2/VS2ReflectionHelper.java": """package com.yourname.radaraddon.vs2;
public final class VS2ReflectionHelper {
 public static boolean isLiveMinecraftLevel(net.minecraft.world.level.Level l){throw new AssertionError("Live world outside this fixture");}
 public static boolean isShipyardClaimChunk(net.minecraft.world.level.Level l,int x,int z){throw new AssertionError("VS outside this fixture");} }
""",
    P + "vs2/VsPhysics.java": """package com.yourname.radaraddon.vs2;
public final class VsPhysics { public static Object entityShip(net.minecraft.world.entity.Entity e){throw new AssertionError();}
 public static net.minecraft.world.phys.Vec3 worldPos(Object ship){throw new AssertionError();} }
""",
    P + "network/SafeClientDispatch.java": """package com.yourname.radaraddon.network;
public final class SafeClientDispatch { public static <T> void run(String c,String m,Class<T> t,T v){throw new AssertionError("Client dispatch outside this fixture");} }
""",
    "net/minecraftforge/eventbus/api/SubscribeEvent.java": """package net.minecraftforge.eventbus.api;
import java.lang.annotation.*; @Retention(RetentionPolicy.RUNTIME) @Target(ElementType.METHOD) public @interface SubscribeEvent {}
""",
    "net/minecraftforge/fml/common/Mod.java": """package net.minecraftforge.fml.common;
public @interface Mod { public @interface EventBusSubscriber { String modid(); Bus bus(); enum Bus {FORGE,MOD} } }
""",
    "net/minecraftforge/event/TickEvent.java": """package net.minecraftforge.event;
public class TickEvent { public enum Phase{START,END} public Phase phase; public static class ServerTickEvent extends TickEvent {} }
""",
    "net/minecraftforge/event/RegisterCommandsEvent.java": """package net.minecraftforge.event;
public class RegisterCommandsEvent { public com.mojang.brigadier.CommandDispatcher<net.minecraft.commands.CommandSourceStack> getDispatcher(){throw new AssertionError();} }
""",
    "net/minecraftforge/event/server/ServerStoppedEvent.java": "package net.minecraftforge.event.server; public class ServerStoppedEvent {}",
    "net/minecraftforge/event/entity/player/PlayerEvent.java": """package net.minecraftforge.event.entity.player;
public class PlayerEvent { public net.minecraft.world.entity.player.Player getEntity(){throw new AssertionError();}
 public static class PlayerLoggedOutEvent extends PlayerEvent {} }
""",
    "net/minecraftforge/event/level/LevelEvent.java": """package net.minecraftforge.event.level;
public class LevelEvent { public net.minecraft.world.level.LevelAccessor getLevel(){throw new AssertionError();}
 public static class Unload extends LevelEvent {} }
""",
    "net/minecraftforge/event/level/ChunkEvent.java": """package net.minecraftforge.event.level;
public class ChunkEvent extends LevelEvent { public net.minecraft.world.level.chunk.ChunkAccess getChunk(){throw new AssertionError();}
 public static class Load extends ChunkEvent {} }
""",
    "net/minecraftforge/event/level/BlockEvent.java": """package net.minecraftforge.event.level;
public class BlockEvent extends LevelEvent { public net.minecraft.core.BlockPos getPos(){throw new AssertionError();}
 public static class EntityPlaceEvent extends BlockEvent {} public static class BreakEvent extends BlockEvent {}
 public static class FluidPlaceBlockEvent extends BlockEvent {} }
""",
    "net/minecraftforge/network/NetworkDirection.java": "package net.minecraftforge.network; public enum NetworkDirection {PLAY_TO_SERVER,PLAY_TO_CLIENT}",
    "net/minecraftforge/network/NetworkEvent.java": """package net.minecraftforge.network;
public class NetworkEvent { public static class Context {
 public int queued; public boolean handled;
 public java.util.concurrent.CompletableFuture<Void> enqueueWork(Runnable work){queued++; return java.util.concurrent.CompletableFuture.completedFuture(null);}
 public net.minecraft.server.level.ServerPlayer getSender(){return null;}
 public net.minecraft.network.Connection getNetworkManager(){throw new AssertionError();}
 public void setPacketHandled(boolean handled){this.handled=handled;} } }
""",
    "net/minecraftforge/network/PacketDistributor.java": """package net.minecraftforge.network;
public class PacketDistributor<T> { public static final PacketDistributor<net.minecraft.server.level.ServerPlayer> PLAYER=new PacketDistributor<>();
 public Object with(java.util.function.Supplier<T> player){throw new AssertionError("Live send outside fixture");} }
""",
    "net/minecraftforge/network/NetworkRegistry.java": """package net.minecraftforge.network;
public final class NetworkRegistry { public static net.minecraftforge.network.simple.SimpleChannel newSimpleChannel(
 net.minecraft.resources.ResourceLocation id,java.util.function.Supplier<String> v,java.util.function.Predicate<String> a,java.util.function.Predicate<String> b){return new net.minecraftforge.network.simple.SimpleChannel();} }
""",
    "net/minecraftforge/network/simple/SimpleChannel.java": """package net.minecraftforge.network.simple;
import java.util.*; import java.util.function.*; import net.minecraftforge.network.*; import net.minecraft.network.FriendlyByteBuf;
public final class SimpleChannel { public final Map<Integer,Class<?>> registrations=new LinkedHashMap<>();
 public final Map<Integer,NetworkDirection> directions=new LinkedHashMap<>();
 public <T> void registerMessage(int id,Class<T> type,BiConsumer<T,FriendlyByteBuf> enc,Function<FriendlyByteBuf,T> dec,
 BiConsumer<T,Supplier<NetworkEvent.Context>> h,Optional<NetworkDirection> direction){if(registrations.put(id,type)!=null)throw new AssertionError("Duplicate id");directions.put(id,direction.orElseThrow());}
 public void send(Object target,Object packet){throw new AssertionError("Real transport not installed");} }
""",
}
for packet in ("DhGroundAskPacket", "DhGroundTilesPacket", "DhGroundTruthPacket", "DhGroundRadiusPacket", "DhGroundFlightPreferencePacket"):
    FIXTURES[P + "dhground/" + packet + ".java"] = """package com.yourname.radaraddon.dhground;
public final class %s {
 public static void encode(%s m,net.minecraft.network.FriendlyByteBuf b){throw new AssertionError();}
 public static %s decode(net.minecraft.network.FriendlyByteBuf b){throw new AssertionError();}
 public static void handle(%s m,java.util.function.Supplier<net.minecraftforge.network.NetworkEvent.Context> c){throw new AssertionError();} }
""" % ((packet,) * 4)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--runtime", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    output = args.output.resolve()
    classes = output / "classes"
    if classes.exists():
        shutil.rmtree(classes)
    classes.mkdir(parents=True)
    cp = (args.runtime / "classpath.txt").read_text().strip()
    sources = list((ROOT / "src/main/java" / P / "dhground").glob("DhGroundObject*.java"))
    sources += [ROOT / "src/main/java" / P / "dhground" / (name + ".java")
                for name in ("DhGroundNetwork", "DhGroundChannelVersion")]
    sources += [HERE / "ObjectServerChecks.java"]
    for name, content in FIXTURES.items():
        file = output / "compile-fixtures" / name
        file.parent.mkdir(parents=True, exist_ok=True)
        file.write_text(content)
        sources.append(file)
    commands = [
        ["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "17", "-target", "17", "-Xlint:-options",
         "-proc:none", "-encoding", "UTF-8", "-cp", cp, "-d", str(classes), *map(str, sources)],
        ["java", "-ea", "-Xmx512m", "-XX:ActiveProcessorCount=4", "-cp", str(classes) + ":" + cp,
         "com.yourname.radaraddon.dhground.ObjectServerChecks"],
    ]
    for name, command in zip(("compile", "checks"), commands):
        result = subprocess.run(command, cwd=output, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
        (output / (name + ".log")).write_text(result.stdout)
        print(result.stdout, end="", flush=True)
        if result.returncode:
            raise SystemExit(result.returncode)
    print("Production server API compile: real MC. Forge wrappers/transport are compile fixtures; no live-world or TPS claim.")


if __name__ == "__main__":
    main()
