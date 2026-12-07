"""Completed shipyard data stays readable without requesting a chunk. Production lookup, MC stubs."""
from pathlib import Path
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
P = 'com/yourname/radaraddon/'
STUBS = {
P+'RadarAddonMod.java': 'package com.yourname.radaraddon; public class RadarAddonMod { public static final Log LOGGER=new Log(); public static class Log {public void warn(String s,Throwable t){throw new AssertionError(s,t);}}}',
P+'vs2/VS2ReflectionHelper.java': 'package com.yourname.radaraddon.vs2; public class VS2ReflectionHelper { public static boolean isOfficialShipyardChunk(net.minecraft.server.level.ServerLevel l,int x,int z){return x<0;} }',
'net/minecraft/world/level/chunk/ChunkAccess.java': 'package net.minecraft.world.level.chunk; public class ChunkAccess {}',
'net/minecraft/world/level/chunk/LevelChunk.java': 'package net.minecraft.world.level.chunk; public class LevelChunk extends ChunkAccess {}',
'net/minecraft/world/level/chunk/ImposterProtoChunk.java': 'package net.minecraft.world.level.chunk; public class ImposterProtoChunk extends ChunkAccess { final LevelChunk c; public ImposterProtoChunk(LevelChunk c){this.c=c;} public LevelChunk getWrapped(){return c;} }',
'net/minecraft/world/level/ChunkPos.java': 'package net.minecraft.world.level; public class ChunkPos { public static long asLong(int x,int z){return ((long)z<<32)|(x&0xffffffffL);} }',
'net/minecraft/server/level/ChunkHolder.java': 'package net.minecraft.server.level; import net.minecraft.world.level.chunk.*; public class ChunkHolder { public ChunkAccess available; public ChunkAccess getLastAvailable(){return available;} }',
'net/minecraft/server/level/ChunkMap.java': 'package net.minecraft.server.level; public class ChunkMap { public ChunkHolder holder; public int reads; private ChunkHolder getVisibleChunkIfPresent(long key){reads++;return holder;} }',
'net/minecraft/server/level/ServerChunkCache.java': 'package net.minecraft.server.level; import net.minecraft.world.level.chunk.*; public class ServerChunkCache { public final ChunkMap chunkMap=new ChunkMap(); public LevelChunk full; public LevelChunk getChunkNow(int x,int z){return full;} public LevelChunk getChunk(int x,int z){throw new AssertionError("synchronous chunk request");} }',
'net/minecraft/server/level/ServerLevel.java': 'package net.minecraft.server.level; public class ServerLevel { public final ServerChunkCache source=new ServerChunkCache(); public boolean owner=true; public ServerChunkCache getChunkSource(){return source;} public ServerLevel getServer(){return this;} public boolean isSameThread(){return owner;} }',
P+'vs2/ShipLoadedChunkTest.java': '''package com.yourname.radaraddon.vs2;
import net.minecraft.server.level.*; import net.minecraft.world.level.chunk.*;
public class ShipLoadedChunkTest {
 static int checks; static void check(boolean b,String s){checks++;if(!b)throw new AssertionError(s);}
 public static void main(String[] args){
  ServerLevel level=new ServerLevel(); LevelChunk hull=new LevelChunk();
  level.source.full=hull; check(ShipLoadedChunk.find(level,1,1)==hull,"ordinary loaded chunk");
  check(level.source.chunkMap.reads==0,"full path does not inspect holders");level.source.full=null;
  ChunkHolder holder=new ChunkHolder();level.source.chunkMap.holder=holder;holder.available=hull;
  check(ShipLoadedChunk.find(level,1,1)==null,"ordinary unloaded terrain never falls back");
  check(level.source.chunkMap.reads==0,"ordinary terrain does not inspect unfinished data");
  check(ShipLoadedChunk.find(level,-100,1)==hull,"ship hull before FULL promotion is readable");
  holder.available=new ImposterProtoChunk(hull);
  check(ShipLoadedChunk.find(level,-100,1)==hull,"completed ship hull wrapper is readable");
  holder.available=new ChunkAccess();
  check(ShipLoadedChunk.find(level,-100,1)==null,"unfinished terrain is not a collision hull");
  holder.available=null;check(ShipLoadedChunk.find(level,-100,1)==null,"pending data remains unknown");
  level.source.chunkMap.holder=null;check(ShipLoadedChunk.find(level,-100,1)==null,"unloaded ship is not retained");
  level.owner=false;level.source.full=hull;check(ShipLoadedChunk.find(level,-100,1)==null,"worker cannot inspect live hulls");
  System.out.println("PASS "+checks+" completed shipyard lookup assertions (no real Minecraft)");
 }
}'''
}
with tempfile.TemporaryDirectory(prefix='ship-loaded-') as tmp:
    work=Path(tmp)
    for name,body in STUBS.items():
        out=work/name;out.parent.mkdir(parents=True,exist_ok=True);out.write_text(body,encoding='utf-8')
    files=[ROOT/'src/main/java'/P/'vs2/ShipLoadedChunk.java',*work.rglob('*.java')]
    subprocess.run([shutil.which('javac'),'--release','17','-encoding','UTF-8','-d',str(work/'classes'),*map(str,files)],check=True)
    subprocess.run([shutil.which('java'),'-cp',str(work/'classes'),'com.yourname.radaraddon.vs2.ShipLoadedChunkTest'],check=True)
