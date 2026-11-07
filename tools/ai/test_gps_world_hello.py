"""Run the actual GPS login event, hello codec, deferred handler and client binding with Forge boundary doubles."""
from pathlib import Path
import subprocess
import tempfile

import test_gps_seed_preview as seed
from test_munition_terrain import java_tools


def fixtures():
    stubs = {name: source for name, source in seed.STUBS.items() if "GpsSeed" not in name}
    name = "net/minecraftforge/fml/common/Mod.java"
    stubs[name] = stubs[name].replace("Bus bus();", "Bus bus() default Bus.FORGE;")
    stubs["net/minecraft/network/Connection.java"] = """package net.minecraft.network;
public class Connection { public boolean present=true, open=true, local;
 public boolean isConnected(){return open;} public boolean isMemoryConnection(){return local;} }"""
    name = "net/minecraft/client/Minecraft.java"
    stubs[name] = stubs[name].replace("static final Minecraft", "public Object integrated; public Object getSingleplayerServer(){return integrated;} static final Minecraft")
    name = "net/minecraft/server/level/ServerPlayer.java"
    stubs[name] = stubs[name].replace("public UUID id", "public Link connection=new Link(); public static class Link {public net.minecraft.network.Connection connection=new net.minecraft.network.Connection();} public UUID id")
    name = "net/minecraftforge/event/entity/player/PlayerEvent.java"
    stubs[name] = stubs[name].replace("public record PlayerLoggedOutEvent", "public record PlayerLoggedInEvent(Object getEntity){} public record PlayerLoggedOutEvent")
    stubs["com/yourname/radaraddon/debug/WorldTelemetryId.java"] = """package com.yourname.radaraddon.debug;
import java.util.*;import net.minecraft.server.MinecraftServer;
public record WorldTelemetryId(UUID id) {
 private static final Map<MinecraftServer, WorldTelemetryId> ids=new IdentityHashMap<>();
 public static WorldTelemetryId get(MinecraftServer server){return ids.computeIfAbsent(server,k->new WorldTelemetryId(UUID.randomUUID()));} }"""
    stubs["com/yourname/radaraddon/gps/GpsSeedService.java"] = """package com.yourname.radaraddon.gps; public class GpsSeedService {
 public static void request(net.minecraft.server.level.ServerPlayer p,GpsMapRequestPacket r){} }"""
    return stubs


PROBE = r'''
package com.yourname.radaraddon.client.worldmap;
import com.yourname.radaraddon.gps.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.*;
import net.minecraft.network.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.simple.SimpleChannel;
public class GpsWorldProbe {
 static int checks;
 static void ok(boolean passed,String why){checks++;if(!passed)throw new AssertionError(why);}
 static GpsWorldHelloPacket login(ServerPlayer p){
   int count=SimpleChannel.toClient.size();
   GpsWorldLogin.login(new PlayerEvent.PlayerLoggedInEvent(p));
   if(SimpleChannel.toClient.size()==count)return null;
   ok(SimpleChannel.toClient.size()==count+1,"exactly one packet on remote login");
   return (GpsWorldHelloPacket)SimpleChannel.toClient.get(count);
 }
 static class Delayed extends NetworkEvent.Context{
   Runnable callback;
   public void enqueueWork(Runnable work){callback=work;}
 }
 static Runnable arrival(Connection source,GpsWorldHelloPacket msg){
   Delayed context=new Delayed();context.connection=source;
   GpsWorldHelloPacket.handle(msg,()->context);
   ok(context.handled&&context.callback!=null,"authenticated connection captured before enqueue");
   return context.callback;
 }
 static void badLength(int size){
   try{GpsWorldHelloPacket.decode(new FriendlyByteBuf(new byte[size]));}
   catch(IllegalArgumentException expected){checks++;return;}
   throw new AssertionError("invalid payload accepted: "+size);
 }
 public static void main(String[] args){
   GpsMapNetwork.register();Minecraft mc=Minecraft.getInstance();MinecraftServer first=new MinecraftServer();
   ServerPlayer player=new ServerPlayer(new ServerLevel(first));
   player.level.live=false;ok(login(player)==null,"fake level does not open world identity storage");player.level.live=true;
   player.connection.connection.local=true;
   ok(login(player)==null,"integrated host uses local save path without hello");
   player.connection.connection.local=false;player.connection.connection.present=false;
   ok(login(player)==null,"absent optional channel receives no hello");
   player.connection.connection.present=true;
   var hello=login(player);var same=login(new ServerPlayer(new ServerLevel(first)));
   ok(hello.equals(same),"different players joining the same save get the same identity");
   FriendlyByteBuf bytes=new FriendlyByteBuf();GpsWorldHelloPacket.encode(hello,bytes);
   ok(bytes.bytes().length==16&&hello.equals(GpsWorldHelloPacket.decode(new FriendlyByteBuf(bytes.bytes()))),"UUID round trip");
   badLength(0);badLength(15);badLength(17);
   Connection old=mc.connection.connection;
   ok(GpsClientWorldKey.waiting(mc)&&GpsClientWorldKey.get(mc).isEmpty(),"awaiting identity cannot use address as GPS source");
   var queued=arrival(old,hello);queued.run();
   ok(GpsClientWorldKey.get(mc).equals(ReplayMapWorldKey.forServer(first))&&!GpsClientWorldKey.waiting(mc),"server archive key and client key agree");
   var secondServer=new MinecraftServer();
   var next=login(new ServerPlayer(new ServerLevel(secondServer)));
   arrival(old,next).run();
   ok(GpsClientWorldKey.get(mc).equals(ReplayMapWorldKey.forServer(first)),"first identity on one connection cannot be replaced");
   GpsClientWorldKey.logout(old);queued.run();
   ok(GpsClientWorldKey.get(mc).isEmpty()&&!GpsClientWorldKey.waiting(mc),"late hello after logout cannot rebind a still-visible old listener");
   mc.connection=new ClientPacketListener();Connection current=mc.connection.connection;
   queued.run();
   ok(GpsClientWorldKey.get(mc).isEmpty()&&GpsClientWorldKey.waiting(mc),"stale connection cannot initialize a new login at the same address");
   arrival(current,next).run();queued.run();GpsClientWorldKey.logout(old);
   ok(!hello.equals(next)&&GpsClientWorldKey.get(mc).equals(ReplayMapWorldKey.forServer(secondServer)),"old logout/hello cannot affect new world");
   GpsClientWorldKey.logout(current);GpsClientWorldKey.logout(old);arrival(current,next).run();
   ok(GpsClientWorldKey.get(mc).isEmpty()&&!GpsClientWorldKey.waiting(mc),"retiring an older connection cannot revive the just-retired current listener");
   current.open=false;
   ok(GpsClientWorldKey.get(mc).isEmpty()&&!GpsClientWorldKey.waiting(mc),"closed connection cannot keep the map active");
   mc.connection=new ClientPacketListener();mc.connection.connection.present=false;
   ok(!GpsClientWorldKey.waiting(mc),"vanilla or absent channel does not wait");
   mc.connection.connection.present=true;mc.integrated=new Object();
   ok(!GpsClientWorldKey.waiting(mc)&&GpsClientWorldKey.get(mc).isEmpty(),"integrated host does not wait on network identity");
   mc.integrated=null;mc.connection=null;
   ok(!GpsClientWorldKey.waiting(mc)&&GpsClientWorldKey.get(mc).isEmpty(),"no active connection");
   System.out.println("PASS: "+checks+" GPS world login/identity/reconnect checks; real server NOT_RUN");
 }
}'''


def main():
    javac, java = java_tools()
    gps_files = ("GpsMapNetwork GpsMapRules GpsMapRequestPacket GpsMapResponsePacket GpsMapTileKey "
                 "GpsTileData GpsAtlasRequestPacket GpsAtlasResponsePacket GpsAtlasRules GpsWorldHelloPacket "
                 "GpsWorldDelivery GpsWorldLogin ReplayMapWorldKey").split()
    with tempfile.TemporaryDirectory(prefix="gps-world-hello-") as temp:
        work = Path(temp)
        files = []
        for name, source in fixtures().items():
            path = work / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(source, encoding="utf-8")
            files.append(path)
        probe = work / "GpsWorldProbe.java"
        probe.write_text(PROBE, encoding="utf-8")
        files += [probe, seed.SRC / "com/yourname/radaraddon/client/worldmap/GpsClientWorldKey.java"]
        files += [seed.GPS / (name + ".java") for name in gps_files]
        classes = work / "classes"
        classes.mkdir()
        subprocess.run([javac, "-encoding", "UTF-8", "-d", classes, *files], check=True)
        subprocess.run([java, "-cp", classes, "com.yourname.radaraddon.client.worldmap.GpsWorldProbe"], check=True)


if __name__ == "__main__":
    main()
