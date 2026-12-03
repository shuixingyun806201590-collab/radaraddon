"""Actual helper exercised with a nullable-biome fallback consumer and nested/exceptional scope.
No game or whole-repository build. New native injection still requires its own runtime check.
"""
from pathlib import Path
import subprocess,tempfile,shutil
ROOT=Path(__file__).resolve().parents[2]
REL='src/main/java/com/yourname/radaraddon/world/AiShipBiomeReads.java'
STUBS={
'net/minecraft/core/BlockPos.java':'package net.minecraft.core; public record BlockPos(int x,int y,int z){}',
'net/minecraft/world/level/ChunkPos.java':'package net.minecraft.world.level; import net.minecraft.core.BlockPos; public record ChunkPos(int x,int z){public BlockPos getWorldPosition(){return new BlockPos(x*16,0,z*16);}}',
'net/minecraft/world/level/chunk/LevelChunk.java':'package net.minecraft.world.level.chunk; import net.minecraft.world.level.ChunkPos; public class LevelChunk {public ChunkPos getPos(){return new ChunkPos(100,100);}}',
'net/minecraft/world/level/chunk/ChunkStatus.java':'package net.minecraft.world.level.chunk; public enum ChunkStatus {BIOMES,FULL,STRUCTURE_STARTS}',
'net/minecraft/server/level/ServerLevel.java':'''package net.minecraft.server.level; import net.minecraft.world.level.chunk.LevelChunk;
public class ServerLevel {public boolean live=true,ours=true,yard=true,sameThread=true,loaded; public int pendingTicketWaits,reads;
public ServerLevel getServer(){return this;}public boolean isSameThread(){return sameThread;}public ServerLevel getChunkSource(){return this;}
public LevelChunk getChunkNow(int x,int z){reads++;return loaded?new LevelChunk():null;}}
''',
'com/yourname/radaraddon/ai/AiFarKeep.java':'package com.yourname.radaraddon.ai;import net.minecraft.server.level.ServerLevel;public class AiFarKeep{public static boolean holdsChunksFor(ServerLevel l,long id){return l.ours&&id==8;}}',
'com/yourname/radaraddon/vs2/VsPhysics.java':'''package com.yourname.radaraddon.vs2;import net.minecraft.server.level.ServerLevel;import net.minecraft.core.BlockPos;
public class VsPhysics {public static boolean isLiveLevel(ServerLevel l){return l.live;}public static boolean isShipyardBlock(ServerLevel l,BlockPos p){return l.yard;}public static Object shipAt(ServerLevel l,BlockPos p){return l.ours?8L:9L;}public static long shipId(Object s){return (Long)s;}}
''',
'Probe.java':'''import com.yourname.radaraddon.world.AiShipBiomeReads;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.level.chunk.*;
public class Probe{static int n;static void ck(boolean b,String m){n++;if(!b)throw new AssertionError(m);}
static String biome(ServerLevel l){if(l.loaded)return "edited-loaded-biome";if(AiShipBiomeReads.skip(l,1,2,ChunkStatus.BIOMES,false))return "generator-biome";l.pendingTicketWaits++;return "waited-biome";}
public static void main(String[]a)throws Exception{
ServerLevel l=new ServerLevel(),other=new ServerLevel();LevelChunk chunk=new LevelChunk();
ck(!AiShipBiomeReads.skip(l,1,2,ChunkStatus.BIOMES,false),"outside AI chunk scope unchanged");
ServerLevel before=AiShipBiomeReads.enter(l,chunk);try{
ck(biome(l).equals("generator-biome")&&l.pendingTicketWaits==0,"nullable biome read must use vanilla generator instead of pending-ticket wait");
ck(!AiShipBiomeReads.skip(l,1,2,ChunkStatus.BIOMES,true),"required biome loads preserved");
ck(!AiShipBiomeReads.skip(l,1,2,ChunkStatus.FULL,false),"ordinary optional block reads preserved");
ck(!AiShipBiomeReads.skip(l,1,2,ChunkStatus.STRUCTURE_STARTS,false),"structure reads preserved");
ck(!AiShipBiomeReads.skip(other,1,2,ChunkStatus.BIOMES,false),"different dimension unchanged");
l.loaded=true;ck(biome(l).equals("edited-loaded-biome"),"loaded edited biome retained");ck(!AiShipBiomeReads.skip(l,1,2,ChunkStatus.BIOMES,false),"FULL-ready chunk uses original");l.loaded=false;
long count=AiShipBiomeReads.skippedCount();boolean[] worker={true};Thread t=new Thread(()->worker[0]=AiShipBiomeReads.skip(l,1,2,ChunkStatus.BIOMES,false));t.start();t.join();ck(!worker[0]&&AiShipBiomeReads.skippedCount()==count,"scope cannot leak to background thread");
other.ours=false;ServerLevel nested=AiShipBiomeReads.enter(other,chunk);try{ck(!AiShipBiomeReads.skip(l,1,2,ChunkStatus.BIOMES,false),"nested non-AI scope suspends parent");throw new IllegalStateException("fixture");}catch(IllegalStateException expected){}finally{AiShipBiomeReads.exit(nested);}
ck(AiShipBiomeReads.skip(l,1,2,ChunkStatus.BIOMES,false),"parent restored after exception");
}finally{AiShipBiomeReads.exit(before);}
ck(!AiShipBiomeReads.skip(l,1,2,ChunkStatus.BIOMES,false),"scope closed after original call");
for(int mode=0;mode<4;mode++){ServerLevel x=new ServerLevel();if(mode==0)x.ours=false;if(mode==1)x.live=false;if(mode==2)x.sameThread=false;if(mode==3)x.yard=false;ServerLevel old=AiShipBiomeReads.enter(x,chunk);try{ck(!AiShipBiomeReads.skip(x,1,2,ChunkStatus.BIOMES,false),"unowned, fake, offthread and ordinary world unchanged: "+mode);}finally{AiShipBiomeReads.exit(old);}}
ck(!AiShipBiomeReads.skip(null,1,2,ChunkStatus.BIOMES,false),"null world unchanged");
System.out.println("PASS actual AiShipBiomeReads: "+n+" checks; injection/runtime pending");}}
'''}
def run(source):
 with tempfile.TemporaryDirectory(prefix='ai-biome-') as tmp:
  root=Path(tmp);entries=dict(STUBS);entries['com/yourname/radaraddon/world/AiShipBiomeReads.java']=source;files=[]
  for name,body in entries.items():
   p=root/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(body,encoding='utf8');files.append(str(p))
  subprocess.run(['javac','-J-Xmx128m','--release','17','-encoding','UTF-8','-d',str(root/'out'),*files],check=True,capture_output=True)
  return subprocess.run(['java','-Xmx128m','-cp',str(root/'out'),'Probe'],capture_output=True,text=True)
source=(ROOT/REL).read_text(encoding='utf-8-sig');r=run(source);print(r.stdout,end='');assert r.returncode==0,r.stderr
for name,changed in [('old-no-gate',source.replace('skipped++;\n        return true;','return false;')),('unsafe-required',source.replace(' || create || status',' || status'))]:
 r=run(changed);assert r.returncode!=0 and 'AssertionError' in r.stderr,(name,r.stdout,r.stderr);print('Caught regression:',name)
