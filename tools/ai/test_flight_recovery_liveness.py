'''Regression for a future-ring send queue blocking its own radius expansion.
Uses production map/queue/policy and the verbatim bridge predicate; Minecraft
objects and range geometry are fixtures, not an integrated Forge run.
'''
import pathlib, subprocess, tempfile, shutil
ROOT=pathlib.Path(__file__).resolve().parents[2]
SRC=ROOT/'src/main/java/com/yourname/radaraddon/world'
BASE='cf9c5b88b'
def source(name,old):
    if old: return subprocess.check_output(['git','show',BASE+':'+str((SRC/(name+'.java')).relative_to(ROOT)).replace('\\','/')],cwd=ROOT,text=True,encoding='utf8')
    return (SRC/(name+'.java')).read_text(encoding='utf8')
def method(s):
    start=s.index('    static int readyQueued('); begin=s.index('{',start); depth=1; end=begin+1
    while depth:
        depth+=(s[end]=='{')-(s[end]=='}'); end+=1
    return s[start:end]
STUBS={
'ChunkPos':'''package net.minecraft.world.level;
public final class ChunkPos {public final int x,z; public ChunkPos(int x,int z){this.x=x;this.z=z;} public ChunkPos(long k){this((int)k,(int)(k>>>32));} public long toLong(){return ((long)z<<32)|(x&0xffffffffL);} public int hashCode(){return Long.hashCode(toLong());} public boolean equals(Object o){return o instanceof ChunkPos p&&p.x==x&&p.z==z;}}''',
'ServerPlayer':'''package net.minecraft.server.level;
import java.util.*;import net.minecraft.world.level.ChunkPos;
public class ServerPlayer {public Map<ChunkPos,Object> chunks=new HashMap<>(); public ServerPlayer getLastSectionPos(){return this;} public int x(){return 0;} public int z(){return 0;} public ServerPlayer serverLevel(){return this;} public ServerPlayer getChunkSource(){return this;} public Object getChunkNow(int x,int z){return this;}}''',
'VsAheadConfig':'''package com.yourname.radaraddon.vs2; public class VsAheadConfig {public static int sendPerTick(){return 2;}}''',
'ChunkSendSpread':'''package com.yourname.radaraddon.world; final class ChunkSendSpread {static final int NEAR=2,FAR=40;}''',
'FlightChunkRadius':'''package com.yourname.radaraddon.world;
import java.util.*;import net.minecraft.server.level.ServerPlayer;
final class FlightChunkRadius {static Map<ServerPlayer,FlightRadiusState> states=new IdentityHashMap<>(); static boolean manages(ServerPlayer p){return states.get(p).active(13);} static boolean inCurrentTerrainRing(ServerPlayer p,int x,int z){return Math.max(Math.abs(x),Math.abs(z))<=states.get(p).effective;} static boolean allows(ServerPlayer p,int x,int z){return !manages(p)||inCurrentTerrainRing(p,x,z);} static int take(ServerPlayer p,ChunkSendQueue q,int cap,long[] out){return q.take(0,0,cap,out);}}'''
}
PROBE='''package com.yourname.radaraddon.world;
import java.util.*; import net.minecraft.server.level.ServerPlayer; import net.minecraft.world.level.ChunkPos;
public class RecoveryProbe {
static int checks;
static void ok(boolean v,String m){checks++;if(!v)throw new AssertionError(m);}
static FlightRadiusState shrink(){var s=new FlightRadiusState(13,0);s.step(1,true,true,200,900,13,5,7,600,50,10,2,60,10);return s;}
public static void main(String[] args){
var p=new ServerPlayer();var s=shrink();var other=new FlightRadiusState(13,0);FlightChunkRadius.states.put(p,s);
p.chunks=new FlightChunkSendingMap(p,p.chunks);p.chunks.put(new ChunkPos(10,0),p);
ok(p.chunks.size()==1&&p.chunks.keySet().isEmpty(),"future entry retained outside selected ring");
int delivered=0,recoveredAt=0;
for(int t=2;t<=12000;t++){
for(var pos:new ArrayList<>(p.chunks.keySet())){p.chunks.remove(pos);delivered++;}
s.step(t,true,true,0,0,13,5,7,600,50,10,2,60,10,FlightChunkSendingBridge.readyQueued(p)>0);
if(s.effective==13&&recoveredAt==0) recoveredAt=t;
}
ok(s.effective==13&&!s.flying&&p.chunks.isEmpty()&&delivered==1,"future-ring-deadlock radius="+s.effective+" pending="+p.chunks.size()+" selected="+p.chunks.keySet().size()+" ready="+FlightChunkSendingBridge.readyQueued(p));
ok(other.effective==13,"other player unaffected");
s=shrink();FlightChunkRadius.states.put(p,s);p.chunks.put(new ChunkPos(3,0),p);
ok(FlightChunkSendingBridge.readyQueued(p)==1,"current-ring debt retained");
p.chunks.put(new ChunkPos(100000,0),p);ok(FlightChunkSendingBridge.readyQueued(p)==1,"remote shipyard does not block terrain recovery");
p.chunks.clear();for(int x=3;x<=5;x++)for(int z=0;z<=2;z++)p.chunks.put(new ChunkPos(x,z),p);
ok(p.chunks.keySet().size()==2&&p.chunks.size()==9,"per-tick budget preserves unselected entries");
BUSY_TEST
System.out.println("PASS "+checks+" recovery assertions; future-ring recovery tick="+recoveredAt);
}}
'''
BUSY='''var busy=shrink();int lastGrowth=62,last=5;
for(int t=2;t<=1000;t++){busy.step(t,true,true,0,0,13,5,7,600,50,10,2,60,10,false,true);if(busy.effective!=last){ok(busy.effective==last+1&&t-lastGrowth>=100,"busy pacing one ring per 100 ticks");lastGrowth=t;last=busy.effective;}}
ok(busy.effective==13,"sustained busy server must recover");
var debt=shrink();for(int t=2;t<=2000;t++)debt.step(t,true,true,0,0,13,5,7,600,50,10,2,60,10,true,true);
ok(debt.effective==5,"busy timeout must not bypass actual current-ring debt");'''
def run(old):
    with tempfile.TemporaryDirectory(prefix='flight-recovery-') as tmp:
        tmp=pathlib.Path(tmp); files=dict(STUBS)
        for n in ['FlightChunkSendingMap','ChunkSendQueue','FlightRadiusState']: files[n]=source(n,old)
        files['FlightChunkSendingBridge']='''package com.yourname.radaraddon.world;import java.lang.reflect.*;import java.util.*;import net.minecraft.server.level.ServerPlayer;import net.minecraft.world.level.ChunkPos;
final class FlightChunkSendingBridge {static Field pending;static {try{pending=ServerPlayer.class.getField("chunks");}catch(Exception e){throw new RuntimeException(e);}}static boolean available(){return true;}
'''+method(source('FlightChunkSendingBridge',old))+'}'
        files['RecoveryProbe']=PROBE.replace('BUSY_TEST','' if old else BUSY)
        for n,s in files.items(): (tmp/(n+'.java')).write_text(s,encoding='utf8')
        compile=subprocess.run([shutil.which('javac'),'-encoding','UTF-8','-d',str(tmp),*[str(p) for p in tmp.glob('*.java')]],capture_output=True,text=True)
        assert compile.returncode==0,compile.stderr
        return subprocess.run([shutil.which('java'),'-cp',str(tmp),'com.yourname.radaraddon.world.RecoveryProbe'],capture_output=True,text=True)
if __name__=='__main__':
    old=run(True);assert old.returncode!=0 and 'future-ring-deadlock' in old.stderr,old.stdout+old.stderr
    print('EXPECTED FAIL '+BASE+': '+old.stderr.splitlines()[0])
    new=run(False);print(new.stdout+new.stderr,end='');assert new.returncode==0
