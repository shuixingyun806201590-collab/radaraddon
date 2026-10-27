"""Run the production ReplayRecorder with small Minecraft boundary fakes (no mirrored recorder)."""
from pathlib import Path
import os
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
JAVA_ROOT = ROOT / "src/main/java"
PKG = JAVA_ROOT / "com/yourname/radaraddon/client/observer/replay"

STUBS = {
"net/minecraft/world/level/block/entity/BlockEntity.java": "package net.minecraft.world.level.block.entity;public class BlockEntity {}",
"com/yourname/radaraddon/client/worldmap/WorldMapEngine.java": '''package com.yourname.radaraddon.client.worldmap; public class WorldMapEngine {public static String replayMapKey(net.minecraft.client.Minecraft mc){return "server_测试";}}''',
"com/yourname/radaraddon/RadarAddonMod.java": '''package com.yourname.radaraddon; public class RadarAddonMod { public static final Log LOGGER=new Log(); public static class Log { public void warn(String s,Throwable t) {} } }''',
"net/minecraft/world/phys/Vec3.java": '''package net.minecraft.world.phys;
public class Vec3 { public final double x,y,z; public Vec3(double a,double b,double c){x=a;y=b;z=c;}
public Vec3 add(double a,double b,double c){return new Vec3(x+a,y+b,z+c);} public Vec3 subtract(Vec3 p){return new Vec3(x-p.x,y-p.y,z-p.z);}
public double dot(Vec3 p){return x*p.x+y*p.y+z*p.z;} public Vec3 cross(Vec3 p){return new Vec3(y*p.z-z*p.y,z*p.x-x*p.z,x*p.y-y*p.x);} public double lengthSqr(){return dot(this);} }''',
"net/minecraft/world/phys/AABB.java": '''package net.minecraft.world.phys;
public class AABB { public final double minX,minY,minZ,maxX,maxY,maxZ; public AABB(double x,double y,double z,double a,double b,double c){minX=x;minY=y;minZ=z;maxX=a;maxY=b;maxZ=c;}
public double getXsize(){return maxX-minX;}public double getYsize(){return maxY-minY;}public double getZsize(){return maxZ-minZ;}
public Vec3 getCenter(){return new Vec3((minX+maxX)/2,(minY+maxY)/2,(minZ+maxZ)/2);} }''',
"net/minecraft/core/BlockPos.java": '''package net.minecraft.core; public class BlockPos { protected int x,y,z; public int getX(){return x;}public int getY(){return y;}public int getZ(){return z;}public BlockPos(){}public BlockPos(int a,int b,int c){x=a;y=b;z=c;}public int hashCode(){return java.util.Objects.hash(x,y,z);}public boolean equals(Object o){return o instanceof BlockPos p&&x==p.x&&y==p.y&&z==p.z;}public static class MutableBlockPos extends BlockPos {public void set(int a,int b,int c){x=a;y=b;z=c;}} }''',
"net/minecraft/world/level/block/state/BlockState.java": '''package net.minecraft.world.level.block.state; public class BlockState {public final boolean air;public BlockState(boolean a){air=a;}public String id="minecraft:iron_block";public Object getBlock(){return id;}public boolean isAir(){return air;} }''',
"net/minecraft/world/level/chunk/LevelChunk.java": '''package net.minecraft.world.level.chunk; import net.minecraft.core.BlockPos; import net.minecraft.world.level.block.state.BlockState;
public class LevelChunk { public boolean air=true;public final BlockState empty=new BlockState(true),solid=new BlockState(false);public final java.util.Map<BlockPos,net.minecraft.world.level.block.entity.BlockEntity> bes=new java.util.HashMap<>();public java.util.Map<BlockPos,net.minecraft.world.level.block.entity.BlockEntity> getBlockEntities(){return bes;}public BlockState getBlockState(BlockPos p){return air?empty:solid;} }''',
"net/minecraft/nbt/NbtUtils.java": r'''package net.minecraft.nbt; import net.minecraft.world.level.block.state.BlockState; public class NbtUtils { public static String writeBlockState(BlockState b){return "{Name:\""+b.id+"\"}";} }''',
"net/minecraft/resources/ResourceLocation.java": '''package net.minecraft.resources; public record ResourceLocation(String text) {public String toString(){return text;}public String getNamespace(){return text.split(":")[0];}public String getPath(){return text.split(":")[1];}}''',
"net/minecraft/network/chat/Component.java": '''package net.minecraft.network.chat; public record Component(String text){public static Component literal(String text){return new Component(text);}}''',
"net/minecraft/core/registries/BuiltInRegistries.java": '''package net.minecraft.core.registries; import net.minecraft.resources.ResourceLocation; public class BuiltInRegistries { public static final Registry ENTITY_TYPE=new Registry(), BLOCK=new Registry(); public static class Registry { public int lookups; public ResourceLocation getKey(Object t){lookups++;return new ResourceLocation(t instanceof String s?s:"test:missile");}}}''',
"net/minecraft/world/entity/Entity.java": '''package net.minecraft.world.entity; import java.util.UUID;import net.minecraft.world.phys.Vec3;public class Entity{ public Vec3 pos=new Vec3(1,80,3);public double xo=1,yo=80,zo=3;public boolean alive=true;public Object type=this;private final UUID id=UUID.randomUUID(); public boolean isAlive(){return alive;}public boolean isRemoved(){return false;}public Vec3 position(){return pos;}public double getX(){return pos.x;}public double getY(){return pos.y;}public double getZ(){return pos.z;}public void move(double x,double y,double z){xo=pos.x;yo=pos.y;zo=pos.z;pos=new Vec3(x,y,z);}public UUID getUUID(){return id;}public Object getType(){return type;} }''',
"net/minecraft/world/entity/projectile/Projectile.java": '''package net.minecraft.world.entity.projectile; public class Projectile extends net.minecraft.world.entity.Entity {}''',
"net/minecraft/client/multiplayer/ClientLevel.java": '''package net.minecraft.client.multiplayer;
import java.util.*;import net.minecraft.world.entity.Entity;import net.minecraft.world.level.chunk.LevelChunk;import net.minecraft.core.BlockPos;import net.minecraft.resources.ResourceLocation;
public class ClientLevel {public long time;public boolean live=true;public final Chunks chunks=new Chunks();public final List<Entity> entities=new ArrayList<>();
public long getGameTime(){return time;}public Chunks getChunkSource(){return chunks;}public boolean isOutsideBuildHeight(BlockPos p){return p.getY() < -64 || p.getY() >= 320;}
public Iterable<Entity> entitiesForRendering(){return entities;}public Dimension dimension(){return new Dimension();}
public static class Dimension{public ResourceLocation location(){return new ResourceLocation("test:world");}}
public static class Chunks{public long reads,loads;public boolean available=true;public final LevelChunk chunk=new LevelChunk();
public LevelChunk getChunkNow(int x,int z){reads++;return available?chunk:null;}public LevelChunk getChunk(int x,int z){loads++;throw new AssertionError("generated a chunk");}}
}''',
"net/minecraft/client/Minecraft.java": '''package net.minecraft.client;
import java.io.File;import java.util.*;import net.minecraft.network.chat.Component;
public class Minecraft {private static final Minecraft INSTANCE=new Minecraft();public File gameDirectory; public Player player;public final Queue<Runnable> queued=new java.util.concurrent.ConcurrentLinkedQueue<>();
public static Minecraft getInstance(){return INSTANCE;}public void execute(Runnable r){queued.add(r);}public void drain(){Runnable r;while((r=queued.poll())!=null)r.run();}
public static class Player{public void displayClientMessage(Component c,boolean b){}}}''',
"com/yourname/radaraddon/vs2/VS2ReflectionHelper.java": '''package com.yourname.radaraddon.vs2;import net.minecraft.client.multiplayer.ClientLevel;public class VS2ReflectionHelper {public static boolean isShipInDimension(Object s,ClientLevel l){return true;}}''',
"com/yourname/radaraddon/vs2/VsPhysics.java": '''package com.yourname.radaraddon.vs2;
import java.util.*;import net.minecraft.client.multiplayer.ClientLevel;import net.minecraft.world.phys.*;
public class VsPhysics {public static final List<Object> SHIPS=new ArrayList<>();
public static class Ship{public long id;public boolean loaded=true;public AABB bounds;public Vec3 yardOrigin,world=new Vec3(100,80,200);public Ship(long i,AABB b){id=i;bounds=b;yardOrigin=b.getCenter();}}
public static boolean isLiveLevel(ClientLevel l){return l!=null&&l.live;}public static List<Object> allShips(ClientLevel l){return SHIPS;}public static long shipId(Object s){return ((Ship)s).id;}
public static Object loadedShipById(ClientLevel l,long id){for(Object s:SHIPS)if(((Ship)s).loaded&&((Ship)s).id==id)return s;return null;}
public static AABB localBounds(Object s){return ((Ship)s).bounds;}public static Vec3 pointToWorld(Object s,Vec3 p,boolean render){Ship a=(Ship)s;return p.subtract(a.yardOrigin).add(a.world.x,a.world.y,a.world.z);}}
''',
}

PROBE = r'''
package com.yourname.radaraddon.client.observer.replay;
import java.nio.file.*;import java.util.*;import java.util.concurrent.*;
import com.yourname.radaraddon.observer.ObserverTarget;import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.Minecraft;import net.minecraft.client.multiplayer.ClientLevel;import net.minecraft.world.phys.*;import net.minecraft.world.entity.Entity;import net.minecraft.world.entity.projectile.Projectile;
public class RecorderProbe {
    static int checks; static final Minecraft mc=Minecraft.getInstance();
    static final List<ObserverTarget> TARGET=List.of(new ObserverTarget(7,"飞机",100,80,200,4,2,8,2));
    static void ok(boolean b,String s){checks++;if(!b)throw new AssertionError(s);}
    static ClientLevel world(Path root,String name){mc.drain();mc.gameDirectory=root.resolve(name).toFile();VsPhysics.SHIPS.clear();return new ClientLevel();}
    static VsPhysics.Ship ship(AABB b){var s=new VsPhysics.Ship(7,b);VsPhysics.SHIPS.add(s);return s;}
    static ReplayClip finish()throws Exception{Path file=ReplayRecorder.stop().get(5,TimeUnit.SECONDS);mc.drain();return ReplayIO.read(file);}
    public static class Painted extends net.minecraft.world.level.block.entity.BlockEntity { public Storage getMaterialItemStorage(){return new Storage();}public String saveWithFullMetadata(){throw new AssertionError("must not serialize inventory secret");} }
    public static class Storage { public Map<String,net.minecraft.world.level.block.state.BlockState> getMaterialMap(){return Map.of("upper",new net.minecraft.world.level.block.state.BlockState(false),"lower",new net.minecraft.world.level.block.state.BlockState(false));} }
    public static void main(String[] args)throws Exception{
        Path root=Path.of(args[0]);
        ClientLevel w=world(root,"empty");ok(ReplayRecorder.start(w),"start empty");ReplayClip empty=finish();
        ok(empty.frames().isEmpty()&&empty.bodies().isEmpty(),"immediate stop saves honest empty clip");
        ok(empty.version()==4&&empty.mapKey().equals("server_测试"),"new recorder writes v4 and keeps the GPS group metadata");
        ok(empty.scopeNote().contains("Projectile")&&empty.scopeNote().contains("不含"),"persisted limited recording scope");

        w=world(root,"switch");ship(new AABB(28000000,10,28000000,28000002,12,28000002));
        ok(ReplayRecorder.start(w),"start switch");ReplayRecorder.captureTick(w,TARGET);
        ReplayRecorder.captureTick(new ClientLevel(),TARGET);var once=ReplayRecorder.lastSave();
        ReplayRecorder.captureTick(new ClientLevel(),TARGET);ok(ReplayRecorder.lastSave()==once,"world switch flushes exactly once");
        Path switched=once.get(5,TimeUnit.SECONDS);mc.drain();ReplayClip switchedClip=ReplayIO.read(switched);
        ok(!ReplayRecorder.isRecording()&&switchedClip.frames().size()==1,"world switch stops and saves current sample");
        ok(switchedClip.stopReason().contains("世界"),"world switch reason visible");

        w=world(root,"completion");ok(ReplayRecorder.start(w),"start delayed completion");
        ReplayRecorder.stop().get(5,TimeUnit.SECONDS);ok(!ReplayRecorder.start(w),"new start refused while completion callback pending");
        mc.drain();ok(ReplayRecorder.start(w),"new start allowed after completion receipt");finish();

        w=world(root,"duration");ship(new AABB(0,10,0,2,12,2));ok(ReplayRecorder.start(w),"start duration");
        ReplayRecorder.captureTick(w,TARGET);w.time=12001;ReplayRecorder.captureTick(w,TARGET);
        var capped=ReplayRecorder.lastSave();ok(!ReplayRecorder.isRecording(),"duration auto stop");
        w.time=12003;ReplayRecorder.captureTick(w,TARGET);ok(ReplayRecorder.lastSave()==capped,"no later frames/second flush after cap");
        ReplayClip cappedClip=ReplayIO.read(capped.get(5,TimeUnit.SECONDS));mc.drain();
        ok(cappedClip.frames().size()==1&&cappedClip.stopReason().contains("10 分钟"),"auto stop preserves prior frames and reason");

        w=world(root,"budget");ship(new AABB(28000000,10,28000000,28000050,12,28000050));ok(ReplayRecorder.start(w),"start geometry budget");
        ReplayRecorder.captureTick(w,TARGET);w.time=1;ReplayRecorder.captureTick(w,TARGET);
        ok(w.chunks.reads==ReplayLimits.SCAN_CELLS_PER_TICK,"geometry scans at most tick budget");
        long reads=w.chunks.reads;ReplayRecorder.captureTick(w,TARGET);ok(w.chunks.reads==reads,"sample skip cannot scan same tick twice");
        w.time=2;ReplayRecorder.captureTick(w,TARGET);ok(w.chunks.reads-reads<=ReplayLimits.SCAN_CELLS_PER_TICK,"next tick bounded");finish();

        w=world(root,"missing");w.chunks.available=false;ship(new AABB(28000000,10,28000000,28000002,12,28000002));ok(ReplayRecorder.start(w),"start missing geometry");
        ReplayRecorder.captureTick(w,TARGET);w.time=1;ReplayRecorder.captureTick(w,TARGET);w.time=102;ReplayRecorder.captureTick(w,TARGET);ReplayClip missing=finish();
        ok(w.chunks.loads==0,"never loads missing chunks");
        ok(!missing.bodies().get(0).appearanceComplete()&&missing.bodies().get(0).appearanceNote().contains("未加载格 8"),"missing cells explicitly incomplete");

        w=world(root,"late-chunks");w.chunks.available=false;ship(new AABB(28000000,10,28000000,28000002,12,28000002));ok(ReplayRecorder.start(w),"start delayed hull stream");
        ReplayRecorder.captureTick(w,TARGET);w.time=1;ReplayRecorder.captureTick(w,TARGET);ok(w.chunks.reads==1,"missing column waits without burning full scan budget");
        w.chunks.available=true;w.chunks.chunk.air=false;w.time=2;ReplayRecorder.captureTick(w,TARGET);ReplayClip late=finish();
        ok(late.bodies().get(0).appearanceComplete()&&late.bodies().get(0).blocks().size()==8,"late synced hull recovered within grace window");

        w=world(root,"not-loaded");ship(new AABB(0,10,0,2,12,2)).loaded=false;ok(ReplayRecorder.start(w),"start unloaded directory entry");
        ReplayRecorder.captureTick(w,TARGET);ReplayClip notLoaded=finish();ok(notLoaded.bodies().isEmpty()&&notLoaded.frames().get(0).poses().isEmpty(),"directory entry is not recorded as a visible loaded ship");

        w=world(root,"anchor");var s=ship(new AABB(28000000,10,28000000,28000002,12,28000002));w.chunks.chunk.air=false;
        w.entities.add(new Entity());w.entities.add(new Projectile());ok(ReplayRecorder.start(w),"start frozen anchor");
        ReplayRecorder.captureTick(w,TARGET);s.bounds=new AABB(28000100,10,28000000,28000102,12,28000002);
        w.time=1;ReplayRecorder.captureTick(w,TARGET);w.time=2;ReplayRecorder.captureTick(w,TARGET);ReplayClip anchored=finish();
        ok(anchored.frames().get(0).poses().get(0).position().equals(anchored.frames().get(1).poses().get(0).position()),"changing local bounds does not shift frozen model anchor");
        ok(anchored.bodies().get(0).originOffset().equals(new ReplayVec3(-1,-1,-1)),"model min-block offset is relative to initial centre");
        ok(anchored.bodies().get(0).blocks().size()==8&&anchored.bodies().get(0).appearanceComplete(),"initial loaded model stored independently");
        ok(anchored.bodies().get(0).blocks().get(0).state().contains("Name")&&!anchored.bodies().get(0).blocks().get(0).state().contains("Items"),"only block state persisted");
        ok(anchored.frames().get(0).projectiles().size()==1,"only visible Projectile instances recorded");

        w=world(root,"copyfox-delayed");ship(new AABB(28000000,10,28000000,28000001,11,28000001));
        w.chunks.chunk.air=false;w.chunks.chunk.solid.id="copyfoxies:copycat_slope";
        ok(ReplayRecorder.start(w),"start copyfox recording");ReplayRecorder.captureTick(w,TARGET);w.time=1;ReplayRecorder.captureTick(w,TARGET);
        w.chunks.chunk.bes.put(new net.minecraft.core.BlockPos(28000000,10,28000000),new Painted());w.time=2;ReplayRecorder.captureTick(w,TARGET);
        ReplayClip painted=finish();ReplayBlock paintedCell=painted.bodies().get(0).blocks().get(0);
        ok(paintedCell.materials().size()==2&&paintedCell.materials().containsKey("upper"),"real recorder retries delayed Copyfox BE and preserves named parts");
        ok(painted.bodies().get(0).appearanceComplete(),"late materials close the appearance gap");
        ok(!paintedCell.materials().toString().contains("secret"),"recorder never saves inventory or arbitrary BE NBT");
        w=world(root,"copyfox-missing");ship(new AABB(28000000,10,28000000,28000001,11,28000001));w.chunks.chunk.air=false;w.chunks.chunk.solid.id="copyfoxies:copycat_slope";
        ok(ReplayRecorder.start(w),"start missing paint");ReplayRecorder.captureTick(w,TARGET);w.time=1;ReplayRecorder.captureTick(w,TARGET);w.time=102;ReplayRecorder.captureTick(w,TARGET);
        ReplayClip unpainted=finish();ok(!unpainted.bodies().get(0).appearanceComplete()&&unpainted.bodies().get(0).appearanceNote().contains("伪装材质未同步 1"),"missing paint is an explicit fallback after bounded retry");

        w=world(root,"copyfox-replaced");ship(new AABB(28000000,10,28000000,28000001,11,28000001));w.chunks.chunk.air=false;w.chunks.chunk.solid.id="copyfoxies:copycat_slope";
        ok(ReplayRecorder.start(w),"start replacement material race");ReplayRecorder.captureTick(w,TARGET);w.time=1;ReplayRecorder.captureTick(w,TARGET);
        w.chunks.chunk.solid.id="copycats:copycat_byte";w.chunks.chunk.bes.put(new net.minecraft.core.BlockPos(28000000,10,28000000),new Painted());w.time=2;ReplayRecorder.captureTick(w,TARGET);
        ReplayClip replaced=finish();ok(replaced.bodies().get(0).blocks().get(0).materials().isEmpty()&&!replaced.bodies().get(0).appearanceComplete(),"replacement block material never grafted to frozen original shell");
        w=world(root,"material-fairness");ship(new AABB(28000000,10,28000000,28000008,11,28000008));VsPhysics.SHIPS.add(new VsPhysics.Ship(8,new AABB(28000010,10,28000000,28000011,11,28000001)));
        w.chunks.chunk.air=false;w.chunks.chunk.solid.id="copyfoxies:copycat_slope";var pair=List.of(TARGET.get(0),new ObserverTarget(8,"第二架",100,80,200,1,1,1,2));
        ok(ReplayRecorder.start(w),"start material retry fairness");ReplayRecorder.captureTick(w,pair);w.time=1;ReplayRecorder.captureTick(w,pair);
        w.chunks.chunk.bes.put(new net.minecraft.core.BlockPos(28000010,10,28000000),new Painted());w.time=2;ReplayRecorder.captureTick(w,pair);
        ReplayClip fair=finish();ok(!fair.bodies().get(0).appearanceComplete()&&!fair.bodies().get(1).blocks().get(0).materials().isEmpty(),"64 missing first-body materials do not starve second body's ready material");

        // v3: kind palette, shared UUIDs, velocity, disappearance events, and the per-item memory estimate (OBS-03 finding 4)
        w=world(root,"v3");ship(new AABB(28000000,10,28000000,28000002,12,28000002));
        List<Projectile> rounds=new ArrayList<>();
        for(int i=0;i<200;i++){Projectile p=new Projectile();p.type="test:missile";p.pos=new Vec3(10+i,90,20);p.xo=10+i-2;p.yo=90;p.zo=20;rounds.add(p);w.entities.add(p);}
        Projectile odd=new Projectile();odd.type="test:shell";odd.pos=new Vec3(5,70,5);odd.xo=5;odd.yo=70;odd.zo=5;w.entities.add(odd);
        ok(ReplayRecorder.start(w),"start v3 sample");net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.lookups=0;
        ReplayRecorder.captureTick(w,TARGET);long first=ReplayRecorder.estimatedBytes();
        for(Projectile p:rounds)p.move(p.pos.x+3,p.pos.y,p.pos.z);odd.alive=false;
        w.time=2;ReplayRecorder.captureTick(w,TARGET);long second=ReplayRecorder.estimatedBytes()-first;
        ok(second==ReplayLimits.FRAME_BYTES+ReplayLimits.POSE_BYTES+200*ReplayLimits.SHOT_BYTES+ReplayLimits.VANISH_BYTES,"second sample costs frame+pose+shots+one vanish, no new munition rows");
        ok(net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.lookups==2,"kind looked up once per entity type, not per shot per frame");
        for(int t=4;t<=200;t+=2){for(Projectile p:rounds)p.move(p.pos.x+3,p.pos.y,p.pos.z);w.time=t;ReplayRecorder.captureTick(w,TARGET);}
        ok(ReplayRecorder.isRecording(),"200 rounds on screen for 10 s stay far below the 96 MiB budget (the old 800 B/shot estimate stopped such a clip after about 2 minutes)");
        ok(ReplayRecorder.estimatedBytes()<8L*1024*1024,"estimate for 100 samples x 200 rounds stays under 8 MiB: "+ReplayRecorder.estimatedBytes());
        ReplayClip v3=finish();
        ok(v3.version()==4&&v3.frames().size()==101,"v4 clip retains the v3 munition fields");
        ReplayProjectile a=v3.frames().get(0).projectiles().get(0),b=v3.frames().get(1).projectiles().get(0);
        ok(a.kind()==b.kind()&&a.id()==b.id(),"decoded frames share one kind String and one UUID per munition");
        ok(a.velocity().equals(new ReplayVec3(40,0,0))&&b.velocity().equals(new ReplayVec3(60,0,0)),"velocity is the client tick motion in blocks/s");
        ok(v3.frames().get(1).vanished().size()==1&&v3.frames().get(1).vanished().get(0).kind().equals("test:shell")
                &&v3.frames().get(1).vanished().get(0).position().equals(new ReplayVec3(5,70,5)),"vanished round recorded once at its last seen position");
        ok(v3.frames().get(2).vanished().isEmpty(),"a vanish event is not repeated");
        System.out.println("PASS: "+checks+" production recorder lifecycle/budget/anchor checks (Minecraft/VS boundary fakes; real game NOT_RUN)");
    }
}
'''


def main():
    home = Path(os.environ.get("JAVA_HOME", "C:/Program Files/BellSoft/LibericaJDK-17"))
    javac, java = home / "bin/javac.exe", home / "bin/java.exe"
    if not javac.exists():
        javac, java = shutil.which("javac"), shutil.which("java")
    with tempfile.TemporaryDirectory(prefix="observer-recorder-") as temp:
        work = Path(temp)
        files = []
        for name, code in STUBS.items():
            path = work / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(code, encoding="utf-8")
            files.append(path)
        probe = work / "RecorderProbe.java"
        probe.write_text(PROBE, encoding="utf-8")
        classes = work / "classes"
        classes.mkdir()
        names = ["ReplayVec3", "ReplayBlock", "ReplayBody", "ReplayPose", "ReplayProjectile", "ReplayVanish", "ReplayFrame", "ReplayClip", "ReplayLimits", "ReplayReadBudget", "ReplayLimitedInput", "ReplayIO", "ReplayBodyCapture", "ReplayAppearanceCapture", "ReplayRecorder"]
        production = [PKG / (n + ".java") for n in names]
        production.append(JAVA_ROOT / "com/yourname/radaraddon/observer/ObserverTarget.java")
        subprocess.run([str(javac), "-encoding", "UTF-8", "-d", str(classes), *map(str, files + production + [probe])], check=True)
        subprocess.run([str(java), "-Xmx256m", "-cp", str(classes), "com.yourname.radaraddon.client.observer.replay.RecorderProbe", str(work)], check=True)


if __name__ == "__main__":
    main()
