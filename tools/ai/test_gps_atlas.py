"""Public atlas production cache/IO/service probes; Minecraft surface sampling is a boundary double."""
from pathlib import Path
import importlib.util, os, shutil, subprocess, tempfile
ROOT=Path(__file__).resolve().parents[2];GPS=ROOT/'src/main/java/com/yourname/radaraddon/gps'
spec=importlib.util.spec_from_file_location('gps_seed_tests',Path(__file__).with_name('test_gps_seed_preview.py'));base=importlib.util.module_from_spec(spec);spec.loader.exec_module(base)
STUBS={k:v for k,v in base.STUBS.items() if not k.startswith('com/yourname/radaraddon/gps/')}
STUBS.update({
'com/yourname/radaraddon/gps/GpsSeedService.java':'package com.yourname.radaraddon.gps;public class GpsSeedService{public static void request(net.minecraft.server.level.ServerPlayer p,GpsMapRequestPacket r){}}',
'net/minecraft/world/level/storage/LevelResource.java':'package net.minecraft.world.level.storage;public class LevelResource{public static final LevelResource ROOT=new LevelResource();}',
'net/minecraft/server/MinecraftServer.java':'''package net.minecraft.server;import java.nio.file.Path;import java.util.*;import net.minecraft.server.level.ServerPlayer;import net.minecraft.world.level.storage.LevelResource;public class MinecraftServer{public long tick;public final Path root;public final Players players=new Players();public MinecraftServer(Path p){root=p;}public int getTickCount(){return (int)tick;}public Path getWorldPath(LevelResource r){return root;}public Players getPlayerList(){return players;}public static class Players{public final Map<UUID,ServerPlayer> all=new LinkedHashMap<>();public ServerPlayer getPlayer(UUID id){return all.get(id);}public List<ServerPlayer> getPlayers(){return new ArrayList<>(all.values());}public int getViewDistance(){return 2;}}}''',
'net/minecraft/server/level/ServerLevel.java':'''package net.minecraft.server.level;import java.util.*;import net.minecraft.server.MinecraftServer;import net.minecraft.resources.ResourceKey;import net.minecraft.world.level.chunk.LevelChunk;public class ServerLevel{public String dim="minecraft:overworld";public boolean live=true;public MinecraftServer server;public Source source=new Source();public ServerLevel(MinecraftServer s){server=s;}public MinecraftServer getServer(){return server;}public ResourceKey dimension(){return new ResourceKey(dim);}public Source getChunkSource(){return source;}public static class Source{public int queries;public final Map<Long,LevelChunk> loaded=new HashMap<>();public void add(int x,int z){loaded.put(((long)x<<32)^(z&0xffffffffL),new LevelChunk(x,z));}public LevelChunk getChunkNow(int x,int z){queries++;return loaded.get(((long)x<<32)^(z&0xffffffffL));}public Object getChunk(int x,int z){throw new AssertionError("must not load/generate a chunk");}}}''',
'net/minecraft/world/level/chunk/LevelChunk.java':'package net.minecraft.world.level.chunk;public record LevelChunk(int cx,int cz){}',
'com/yourname/radaraddon/gps/GpsObservedSampler.java':'''package com.yourname.radaraddon.gps;import java.util.*;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.level.chunk.LevelChunk;public class GpsObservedSampler{public static int calls;public static final Map<Integer,Integer> visited=new HashMap<>();public static GpsMapSample sample(ServerLevel l,LevelChunk c,int i){calls++;visited.merge(c.cx(),1,Integer::sum);return new GpsMapSample(c.cx()*16+(i&15),c.cz()*16+(i>>4),1,0xffa0b0c0,70);}}''',
})
JAVA=r'''package com.yourname.radaraddon.gps;
import java.nio.file.*;import java.util.*;import java.util.concurrent.*;import java.util.function.*;import java.lang.reflect.*;
import net.minecraft.server.MinecraftServer;import net.minecraft.server.level.*;import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.simple.SimpleChannel;import net.minecraftforge.event.TickEvent;import net.minecraftforge.event.server.ServerStoppedEvent;import net.minecraftforge.event.entity.player.PlayerEvent;
public class GpsAtlasProbe{
 static int checks;static void ok(boolean b,String why){checks++;if(!b)throw new AssertionError(why);}static Object field(String name)throws Exception{var f=GpsAtlasService.class.getDeclaredField(name);f.setAccessible(true);return f.get(null);}
 static void waitFor(BooleanSupplier done,Runnable tick)throws Exception{long until=System.nanoTime()+8_000_000_000L;while(!done.getAsBoolean()){if(System.nanoTime()>until)throw new AssertionError("atlas wait timed out");tick.run();Thread.sleep(2);}}
 static void observe(GpsAtlasCache c,String dim,int x,int z,int rgb,int y)throws Exception{waitFor(()->c.observe(dim,x,z,rgb,y),()->c.pollLoads(32));}
 static GpsAtlasResponsePacket response(GpsAtlasCache c,String dim,int x,int z,int step,long rev)throws Exception{GpsAtlasRequestPacket q=new GpsAtlasRequestPacket(1,x,z,step,rev);final GpsAtlasResponsePacket[] r={null};waitFor(()->(r[0]=c.response(dim,q))!=null,()->c.pollLoads(32));return r[0];}
 static void tick(MinecraftServer server){server.tick++;int old=GpsObservedSampler.calls;GpsAtlasService.tick(new TickEvent.ServerTickEvent(server));if(GpsObservedSampler.calls-old>64)throw new AssertionError("global observation budget includes unsuccessful persistence attempts");}
 static GpsAtlasResponsePacket last(){return (GpsAtlasResponsePacket)SimpleChannel.toClient.get(SimpleChannel.toClient.size()-1);}
 static boolean known(GpsAtlasCache c,int x){GpsAtlasResponsePacket r=c.response("minecraft:overworld",new GpsAtlasRequestPacket(0,x,0,1,0));return r!=null&&r.status()==0&&r.quality()[0]==4;}
 static void reject(Runnable action,String why){checks++;try{action.run();}catch(RuntimeException e){return;}throw new AssertionError(why);}
 public static void main(String[] args)throws Exception{
  Path root=Path.of(args[0]);String dim="minecraft:overworld";
  for(int s=1;s<=256;s*=2)ok(GpsAtlasRules.tile(GpsAtlasRules.origin(-1,s),GpsAtlasRules.origin(-1,s),s),"negative bulk-grid alignment "+s);
  ok(GpsAtlasRules.SAMPLES==1024&&!GpsAtlasRules.tile(8,0,1),"public patch is independently 32 square");
  GpsAtlasRequestPacket rq=new GpsAtlasRequestPacket(42,-32,-32,1,99);FriendlyByteBuf out=new FriendlyByteBuf();GpsAtlasRequestPacket.encode(rq,out);ok(out.bytes().length==28&&GpsAtlasRequestPacket.decode(new FriendlyByteBuf(out.bytes())).equals(rq),"request codec exact contract");
  reject(()->GpsAtlasRequestPacket.decode(new FriendlyByteBuf(new byte[27])),"short request");reject(()->GpsAtlasRequestPacket.decode(new FriendlyByteBuf(new byte[29])),"long request");
  GpsTileStore io=new GpsTileStore();GpsAtlasCache c=new GpsAtlasCache(root.resolve("cache"),io);
  observe(c,dim,-1,-1,0xff336644,71);GpsAtlasResponsePacket r=response(c,dim,-32,-32,1,0);
  ok(r.quality()[1023]==4&&r.heights()[1023]==71&&r.colors()[1023]==0xff336644,"negative observation occupies exact atlas cell");ok(r.quality()[0]==0&&r.heights()[0]==Short.MIN_VALUE,"unknown remains unknown");
  long first=r.revision();ok(first!=0&&response(c,dim,-32,-32,1,first).status()==GpsAtlasRules.UNCHANGED,"revision returns empty unchanged reply");
  out=new FriendlyByteBuf();GpsAtlasResponsePacket.encode(r,out);ok(out.bytes().length<8192,"bulk payload capped below8KiB");ok(GpsAtlasResponsePacket.decode(new FriendlyByteBuf(out.bytes())).quality()[1023]==4,"observed reply roundtrip");
  byte[] valid=out.bytes();reject(()->GpsAtlasResponsePacket.decode(new FriendlyByteBuf(Arrays.copyOf(valid,valid.length-1))),"truncated bulk reply");reject(()->GpsAtlasResponsePacket.decode(new FriendlyByteBuf(Arrays.copyOf(valid,valid.length+1))),"trailing bulk reply");reject(()->GpsAtlasResponsePacket.decode(new FriendlyByteBuf(new byte[8193])),"oversize bulk reply");
  for(int lod=1;lod<=7;lod++){int step=1<<lod;GpsAtlasResponsePacket coarse=response(c,dim,-32*step,-32*step,step,0);ok(coarse.quality()[1023]==4&&coarse.heights()[1023]==71,"incremental ancestor persisted in memory "+lod);}
  ok(response(c,dim,-8192,-8192,256,0).quality()[1023]==4,"step256 combines all four LOD7 cells, including odd source cell");
  observe(c,dim,-1,-1,0xff112233,80);ok(response(c,dim,-32,-32,1,first).status()==0,"real terrain change invalidates revision");
  observe(c,"test:other",-1,-1,0xff778899,90);ok(response(c,"test:other",-32,-32,1,0).heights()[1023]==90&&response(c,dim,-32,-32,1,0).heights()[1023]==80,"dimensions isolated in common store");
  ok(c.flushAll()&&io.awaitWrites(8000),"all dirty snapshots durable");GpsAtlasCache reopened=new GpsAtlasCache(root.resolve("cache"),io);
  r=response(reopened,dim,-32,-32,1,0);ok(r.quality()[1023]==4&&r.heights()[1023]==80,"restart reads prior public observations");ok(response(reopened,dim,-4096,-4096,128,0).quality()[1023]==4,"restart reads foldedLOD");
  GpsAtlasTile sentinel=new GpsAtlasTile(new GpsAtlasTileKey(dim,0,0,0));sentinel.set(0,0xff123456,Short.MIN_VALUE,4);ok(sentinel.heights[0]==Short.MIN_VALUE,"unknown height never becomes fake extreme terrain");
  for(int k=0;k<80;k++)response(reopened,dim,k*256,0,1,0);ok(reopened.residentTiles()<=64,"shared resident LRU bounded");ok(io.closeGracefully(8000),"clean cache closes after IO drain");
  // Block publication with a path that is a file; accepted snapshots must survive and throttle further mutations.
  Path blocked=root.resolve("blocked");Files.writeString(blocked,"file blocks directory");GpsTileStore blockedIo=new GpsTileStore();GpsAtlasCache pressured=new GpsAtlasCache(blocked,blockedIo);
  for(int k=0;k<8;k++)observe(pressured,"test:d"+k,0,0,0xff334455,60+k);
  ok(pressured.dirtyTiles()==64&&pressured.flushAll(),"all64 dirty ancestors accepted without loss");ok(!blockedIo.awaitWrites(50)&&blockedIo.pendingWrites()==64,"failed disk retains bounded accepted writes");
  for(int k=0;k<20;k++){pressured.pollLoads(32);pressured.observe("test:new",0,0,0xff556677,99);Thread.sleep(2);}
  ok(pressured.dirtyTiles()==0&&pressured.residentTiles()<=64,"full failed write queue blocks mutation rather than losing dirty cells");
  Files.delete(blocked);Files.createDirectory(blocked);ok(blockedIo.awaitWrites(8000),"filesystem repair retries all accepted snapshots");observe(pressured,"test:new",0,0,0xff556677,99);ok(pressured.flushAll()&&blockedIo.awaitWrites(8000),"mutation resumes after write pressure clears");
  GpsAtlasCache repaired=new GpsAtlasCache(blocked,blockedIo);ok(response(repaired,"test:d0",0,0,1,0).heights()[0]==60&&response(repaired,"test:new",0,0,1,0).heights()[0]==99,"old and new observations survive queue recovery");blockedIo.closeGracefully(8000);
  // Real service entry: clients cannot force chunk generation; all players share one world atlas.
  GpsMapNetwork.register();SimpleChannel.toClient.clear();MinecraftServer server=new MinecraftServer(root.resolve("server"));ServerLevel level=new ServerLevel(server);ServerPlayer alice=new ServerPlayer(level);
  GpsAtlasService.request(alice,new GpsAtlasRequestPacket(1,0,0,1,0));waitFor(()->!SimpleChannel.toClient.isEmpty(),()->tick(server));ok(last().quality()[0]==0&&GpsObservedSampler.calls==0,"unloaded requested area stays unknown without generation");
  level.source.add(0,0);level.source.add(1000,0);ServerPlayer bob=new ServerPlayer(level);bob.x=16000;
  GpsAtlasCache serviceCache=(GpsAtlasCache)field("cache");waitFor(()->known(serviceCache,0)&&known(serviceCache,16000),()->tick(server));ok(GpsObservedSampler.visited.containsKey(0)&&GpsObservedSampler.visited.containsKey(1000),"fair turns make observed progress around both players");ok(true,"all observed server ticks remained under64 attempted columns");
  observe(serviceCache,dim,1_000_000,0,0xff456789,123);alice.alive=false;bob.alive=false;SimpleChannel.toClient.clear();server.tick+=10;int previousSamples=GpsObservedSampler.calls;
  GpsAtlasService.request(alice,new GpsAtlasRequestPacket(500,1_000_000,0,1,0));waitFor(()->!SimpleChannel.toClient.isEmpty(),()->tick(server));ok(last().quality()[0]==4&&last().heights()[0]==123&&GpsObservedSampler.calls==previousSamples,"distant previously explored shared map reads without travel or generation");
  SimpleChannel.toClient.clear();server.tick+=10;GpsAtlasService.request(alice,new GpsAtlasRequestPacket(501,2_000_000,0,1,0));waitFor(()->!SimpleChannel.toClient.isEmpty(),()->tick(server));ok(last().quality()[0]==0&&GpsObservedSampler.calls==previousSamples,"distant unexplored patch stays unknown without loading chunks");
  alice.alive=false;bob.alive=false;SimpleChannel.toClient.clear();server.tick+=10;GpsAtlasService.request(bob,new GpsAtlasRequestPacket(2,0,0,1,0));waitFor(()->!SimpleChannel.toClient.isEmpty(),()->tick(server));ok(last().quality()[0]==4,"Bob receives Alice's observed area without visiting");long revision=last().revision();
  alice.alive=false;bob.alive=false;SimpleChannel.toClient.clear();server.tick+=10;GpsAtlasService.request(bob,new GpsAtlasRequestPacket(3,0,0,1,revision));waitFor(()->!SimpleChannel.toClient.isEmpty(),()->tick(server));ok(last().status()==GpsAtlasRules.UNCHANGED&&last().colors().length==0,"service incremental empty response");
  SimpleChannel.toClient.clear();server.tick+=10;for(int i=0;i<8;i++)GpsAtlasService.request(bob,new GpsAtlasRequestPacket(100+i,i*32,0,1,0));ok(((Collection<?>)field("PENDING")).size()==4&&SimpleChannel.toClient.size()==4&&last().status()==GpsMapRules.BUSY,"per-player inflight and token budgets ignore nonce rotation");
  GpsAtlasService.logout(new PlayerEvent.PlayerLoggedOutEvent(bob));ok(((Collection<?>)field("PENDING")).isEmpty(),"logout removes bounded waiting requests");
  SimpleChannel.toClient.clear();GpsAtlasService.request(alice,new GpsAtlasRequestPacket(1000,32,0,1,0));ServerPlayer reconnected=new ServerPlayer(level);reconnected.id=alice.id;reconnected.alive=false;server.players.all.put(alice.id,reconnected);tick(server);ok(SimpleChannel.toClient.isEmpty(),"old player object cannot deliver after reconnection");
  GpsAtlasService.stop(new ServerStoppedEvent());SimpleChannel.toClient.clear();MinecraftServer restart=new MinecraftServer(root.resolve("server"));ServerLevel next=new ServerLevel(restart);ServerPlayer newcomer=new ServerPlayer(next);newcomer.alive=false;
  GpsAtlasService.request(newcomer,new GpsAtlasRequestPacket(2000,0,0,1,0));waitFor(()->!SimpleChannel.toClient.isEmpty(),()->tick(restart));ok(last().quality()[0]==4&&last().heights()[0]==70,"new server session and new player read durable common map");GpsAtlasService.stop(new ServerStoppedEvent());
  Set<String> spiral=new HashSet<>();for(int i=0;i<81;i++){int[] xy=GpsAtlasService.offset(i);spiral.add(xy[0]+","+xy[1]);ok(Math.abs(xy[0])<=4&&Math.abs(xy[1])<=4,"spiral within radius");}ok(spiral.size()==81,"spiral visits each chunk once");
  System.out.println("PASS: "+checks+" public atlas production IO/cache/service checks (loaded-world sampling double; real server NOT_RUN)");
 }
}'''
def main():
 home=Path(os.environ.get('JAVA_HOME','C:/Program Files/BellSoft/LibericaJDK-17'));javac=home/'bin/javac.exe';java=home/'bin/java.exe'
 if not javac.exists():javac=shutil.which('javac');java=shutil.which('java')
 with tempfile.TemporaryDirectory(prefix='gps-atlas-') as tmp:
  work=Path(tmp);files=[]
  for name,content in STUBS.items():
   p=work/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(content,encoding='utf8');files.append(p)
  p=work/'GpsAtlasProbe.java';p.write_text(JAVA,encoding='utf8');files.append(p)
  names=[p for p in GPS.glob('*.java') if p.name.startswith(('GpsAtlas','GpsTile','GpsMap')) or p.name=='GpsTerrainReducer.java']
  names.extend(GPS/n for n in ['GpsWorldHelloPacket.java','GpsWorldDelivery.java'])
  files.extend(names);classes=work/'classes';classes.mkdir()
  subprocess.run([str(javac),'-encoding','UTF-8','-d',str(classes),*map(str,files)],check=True)
  subprocess.run([str(java),'-Xmx512m','-cp',str(classes),'com.yourname.radaraddon.gps.GpsAtlasProbe',str(work/'data')],check=True)
if __name__=='__main__':main()
