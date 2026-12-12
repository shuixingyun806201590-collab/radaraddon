"""Exercise the production Chunk Sending selection view with a tiny host API, without copying its implementation."""
from pathlib import Path
import subprocess,tempfile,shutil
ROOT=Path(__file__).resolve().parents[2]
P='com/yourname/radaraddon/world/'
FILES={
'net/minecraft/world/level/ChunkPos.java':'''package net.minecraft.world.level;
public class ChunkPos {public final int x,z;public ChunkPos(int x,int z){this.x=x;this.z=z;}public ChunkPos(long k){this((int)k,(int)(k>>>32));}
public long toLong(){return (x&0xffffffffL)|((z&0xffffffffL)<<32);}public int hashCode(){return Long.hashCode(toLong());}
public boolean equals(Object o){return o instanceof ChunkPos p&&p.x==x&&p.z==z;}}''',
'net/minecraft/server/level/ServerPlayer.java':'''package net.minecraft.server.level;
public class ServerPlayer {public record Section(int x,int z){}public Section getLastSectionPos(){return new Section(0,0);}}''',
'com/yourname/radaraddon/vs2/VsAheadConfig.java':'''package com.yourname.radaraddon.vs2;
public class VsAheadConfig {public static int sendPerTick(){return 6;}}''',
P+'ChunkSendSpread.java':'''package com.yourname.radaraddon.world;class ChunkSendSpread {static final int FAR=40,NEAR=2;}''',
P+'FlightChunkRadius.java':'''package com.yourname.radaraddon.world;import net.minecraft.server.level.ServerPlayer;
class FlightChunkRadius {static boolean active=true;static int radius=5;static boolean landing;
static boolean manages(ServerPlayer p){return active;}static boolean allows(ServerPlayer p,int x,int z){return radius>0 && Math.max(Math.abs(x),Math.abs(z))<=radius;}
static int take(ServerPlayer p,ChunkSendQueue q,int n,long[] a){return q.takeFlight(0,0,1,0,landing,5,0,n,a);}}''',
P+'SelectionProbe.java':'''package com.yourname.radaraddon.world;
import java.util.*;import net.minecraft.server.level.ServerPlayer;import net.minecraft.world.level.ChunkPos;
public class SelectionProbe {
static int checks;static void ok(boolean b,String s){checks++;if(!b)throw new AssertionError(s);}
public static void main(String[] args){
Map<ChunkPos,Object> owner=new HashMap<>();Object data=new Object();
for(int z=-13;z<=13;z++)for(int x=-13;x<=13;x++)owner.put(new ChunkPos(x,z),data);
ChunkPos yard=new ChunkPos(-28669937,12290056);owner.put(yard,data);
var view=new FlightChunkSendingMap(new ServerPlayer(),owner);int pending=owner.size();
FlightChunkRadius.radius=0;
ok(view.keySet().equals(Set.of(yard)) && owner.size()==pending,"suspension holds centre and near terrain, preserves shipyard and recovery queue");
FlightChunkRadius.radius=5;
var batch=view.keySet();ok(batch.size()==32,"25 near plus 6 paced plus shipyard");
ok(batch.contains(yard),"shipyard is not terrain filtered");
ok(batch.stream().allMatch(k->k.equals(yard)||Math.max(Math.abs(k.x),Math.abs(k.z))<=5),"outside radius remains pending");
ok(view.size()==pending&&view.entrySet().size()==pending&&owner.size()==pending,"selection cannot consume original pending entries");
for(var pos:batch){ok(view.get(pos)==data,"original packet data identity");view.remove(pos);}
ok(owner.size()==pending-batch.size(),"original dispatch removes exactly its selected entries");
ok(view.containsKey(new ChunkPos(13,13)),"outer entry retained for expansion");
FlightChunkRadius.active=false;ok(view.keySet().equals(owner.keySet()),"off returns original key set without reordering or loss");
FlightChunkRadius.active=true;FlightChunkRadius.radius=13;FlightChunkRadius.landing=true;
var second=view.keySet();ok(second.size()==6,"restoration keeps bounded dispatch after near sent");
ok(second.stream().allMatch(k->Math.max(Math.abs(k.x-5),Math.abs(k.z))<=2),"landing candidates enter next external batch");
view.clear();ok(owner.isEmpty()&&view.keySet().isEmpty(),"dimension reset empties both views");
System.out.println("PASS "+checks+" external pending-map assertions");
}}'''
}
for name in ['FlightChunkSendingMap','ChunkSendQueue']:
    FILES[P+name+'.java']=(ROOT/'src/main/java'/P/(name+'.java')).read_text(encoding='utf8')
with tempfile.TemporaryDirectory(prefix='chunk-sending-adapter-') as t:
    t=Path(t)
    for n,s in FILES.items():
        f=t/n;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(s,encoding='utf8')
    subprocess.run([shutil.which('javac'),'-encoding','UTF-8','-d',str(t/'out'),*[str(t/n) for n in FILES]],check=True)
    subprocess.run([shutil.which('java'),'-cp',str(t/'out'),'com.yourname.radaraddon.world.SelectionProbe'],check=True)
