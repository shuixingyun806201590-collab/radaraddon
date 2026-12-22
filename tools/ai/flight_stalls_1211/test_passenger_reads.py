#!/usr/bin/env python3
"""Production passenger helper/iterator/rain wrapper and original rain expression; explicit world/seat fixtures."""
from pathlib import Path
import hashlib,io,json,os,re,subprocess,tempfile,zipfile
import test_read_scopes
from contact_adapter_probe import java_block
from track_probe import run
ROOT=Path(__file__).resolve().parents[3];SRC=ROOT/'src/main/java/com/yourname/radaraddon';PACK=Path('C:/Users/3k9s/Desktop/mcmc/.minecraft/versions/大冒险海权论V2.3 海猴V1.0')
JAVA=r'''
import java.util.*;import java.util.concurrent.CompletableFuture;import java.util.function.BiFunction;import net.minecraft.core.BlockPos;import net.minecraft.world.phys.AABB;import net.minecraft.util.Mth;import net.minecraft.resources.ResourceLocation;import com.yourname.radaraddon.world.FlightReadScope;import com.yourname.radaraddon.world.RiderTrack;
public class PassengerProbe {
 static int checks;static void check(boolean ok,String why){checks++;if(!ok)throw new AssertionError(why);}
 interface Operation<T>{T call(Object... args);}interface BlockGetter{}static class EmptyBlockGetter implements BlockGetter{static final EmptyBlockGetter INSTANCE=new EmptyBlockGetter();}
 interface CollisionGetter{BlockGetter getChunkForCollisions(int x,int z);int getMinBuildHeight();int getMaxBuildHeight();}
 static class CallbackInfo{}static class VoxelShape{}static class Cursor3D{int nextY(){return 100;}}
 static class Level implements CollisionGetter,BlockGetter {
  int columns,rainReads,wetReads;boolean raining=true;List<BlockPos> rainPositions=new ArrayList<>();String dimension(){return "overworld";}
  public BlockGetter getChunkForCollisions(int x,int z){columns++;return this;}public int getMinBuildHeight(){return -64;}public int getMaxBuildHeight(){return 320;}
  boolean isRainingAt(BlockPos pos){rainReads++;rainPositions.add(pos);wetReads+=3;return raining;}
 }
 static class Server{boolean same=true;boolean isSameThread(){return same;}}
 static class ChunkAccess implements BlockGetter {}
 __CACHE__
 static class FlightSweepBounds {__SWEEP__}
 static class ServerLevel extends Level{Server server=new Server();ServerChunkCache cache=new ServerChunkCache();boolean debug;Server getServer(){return server;}ServerChunkCache getChunkSource(){return cache;}boolean isDebug(){return debug;}}
 static class Entity extends RainHook{Entity passenger;double distance2;Entity getFirstPassenger(){return passenger;}double distanceToSqr(Entity ignored){return distance2;}static int serial;int id=++serial;Entity seat;BlockPos pos=new BlockPos(0,100,0);Level world;ResourceLocation type;AABB body=new AABB(.2,100,.2,.8,101.8,.8);int getId(){return id;}Entity getVehicle(){return seat;}Level level(){return world;}BlockPos blockPosition(){return pos;}int getBlockX(){return pos.getX();}int getBlockY(){return pos.getY();}int getBlockZ(){return pos.getZ();}ResourceLocation getType(){return type;}AABB getBoundingBox(){return body;}
  boolean rain(BlockPos pos){return radaraddon$rainNamed(world,pos,a->{check(a.length==2&&a[0]==world&&a[1]==pos,"original receiver/position identity");return ((Level)a[0]).isRainingAt((BlockPos)a[1]);});}
  __RAIN_EXPRESSION__ __RAIN_OLD__
 }
 static class ServerPlayer extends Entity{}static class FakePlayer extends ServerPlayer{}
 static class RainHook{__RAIN__}
 static class BuiltInRegistries{static final Registry ENTITY_TYPE=new Registry();}static class Registry{ResourceLocation getKey(ResourceLocation type){return type;}}
 static class VsPhysics{static boolean isShipyardBlock(ServerLevel l,BlockPos p){return p.getX()>20000000;}}static class VS2ReflectionHelper{static boolean official;static boolean isOfficialShipyardChunk(ServerLevel l,int x,int z){return official;}}
 static class VsAheadConfig{static boolean enabled=true;static boolean riders(){return enabled;}}
 static class RiderChunkGate{static final long LINGER=1500000000L;static final int LINGER_TICKS=30;static final byte FAST=1,OWN=2;static long tick=100;static int history;static Map<ServerPlayer,RiderTrack> PLAYERS=new IdentityHashMap<>();__HISTORY__
  static boolean movingSeat(ServerPlayer p,Entity seat){history++;return actualMoving(p,seat);}static boolean fast(Entity e){history++;return carried(e)!=0;}
 }
 static class RiderWorldHeight{static final ResourceLocation SEAT=new ResourceLocation("create","seat"),FLIGHT_SEAT=new ResourceLocation("radaraddon","seat_2");static final boolean TRACE=false;__WORLD__static void trace(int i,ServerPlayer p,ServerLevel l,int x,int y,int z,AABB b){throw new AssertionError();}}
 static class RiderSupportHeight{static boolean outside(double a,double b,int min,int max){return b<=min||a>=max;}}
 static class FlightPassengerRead{__HELPER__}
 static class CollisionHook{AABB box;Cursor3D cursor=new Cursor3D();ServerPlayer radaraddon$heightRider,radaraddon$supportRider,radaraddon$bodyRider,radaraddon$sweepRider;__COLLISION__}
 static CollisionHook iterator(CollisionGetter l,Entity p,AABB box){var c=new CollisionHook();c.box=box;c.radaraddon$worldBox(l,p,box,false,null,new CallbackInfo());return c;}
 static void empty(CollisionHook c,ServerLevel w,String why){int n=w.columns;check(c.radaraddon$column(w,0,0,0,0)==EmptyBlockGetter.INSTANCE&&w.columns==n,why);}
 static void original(CollisionHook c,Level w,String why){int n=w.columns;check(c.radaraddon$column(w,0,0,0,0)==w&&w.columns==n+1,why);}
 static ServerPlayer player(ServerLevel w,String ns,String id){var p=new ServerPlayer();p.world=w;p.seat=new Entity();p.seat.type=new ResourceLocation(ns,id);p.seat.pos=new BlockPos(30000000,100,0);track(p,true);return p;}
 static RiderTrack track(ServerPlayer p,boolean moving){var r=new RiderTrack();r.dimension=p.level().dimension().hashCode();r.movingSeat=moving?p.seat.id:-1;r.ownTick=moving?RiderChunkGate.tick:Long.MIN_VALUE/2;RiderChunkGate.PLAYERS.put(p,r);return r;}
 public static void main(String[] args)throws Exception{
  for(String[] type:new String[][]{{"create","seat"},{"radaraddon","seat_2"}}){
   var w=new ServerLevel();var p=player(w,type[0],type[1]);var c=iterator(w,p,p.body);int oldColumns=w.columns;check(c.radaraddon$columnBefore(w,0,0,0,0)==w&&w.columns==oldColumns+1,"old actual collision column reaches synchronous reader for in-height body");empty(c,w,"moving own body pending skips column");check(p.isInRainBefore()&&w.wetReads==3,"old original OR reaches synchronous SD-compatible wet-air lookup");int reads=w.rainReads;check(!p.isInRain()&&w.rainReads==reads,"two exact rain cells defer entire pending reader");
   check(!p.radaraddon$rainSrg(w,p.pos,a->{throw new AssertionError("SRG missing must skip");}),"SRG wrapper delegates to same guard");
   var r=track(p,false);r.own=System.nanoTime()-10000000000L;r.ownTick=RiderChunkGate.tick-5;empty(c,w,"real OWN tick linger survives ten seconds wall stall");check(!p.isInRain(),"rain accepts real OWN linger");r.ownTick=RiderChunkGate.tick-31;r.gate=System.nanoTime();empty(c,w,"real FAST wall-clock linger");r.gate=System.nanoTime()-10000000000L;r.gateTick=RiderChunkGate.tick-1;empty(c,w,"real FAST tick linger");r.gateTick=RiderChunkGate.tick-31;original(c,w,"fully expired stationary history preserves original");track(p,true);
   w.cache.full=new ChunkAccess();original(c,w,"FULL original preserved");reads=w.rainReads;check(p.isInRain()&&w.rainReads==reads+1,"ready rain true preserves first-call OR short circuit");w.raining=false;reads=w.rainReads;check(!p.isInRain()&&w.rainReads==reads+2,"ready false executes exactly two original calls");check(w.rainPositions.get(w.rainPositions.size()-1).equals(new BlockPos(0,101,0)),"head cell uses floor(maxY)");w.raining=true;w.cache.full=null;
   int history=RiderChunkGate.history;w.server.same=false;original(c,w,"off-thread column original");check(p.isInRain(),"off-thread rain original");check(history==RiderChunkGate.history,"off-thread validation rejects before history map reads");w.server.same=true;
   w.debug=true;original(c,w,"debug original");w.debug=false;VsAheadConfig.enabled=false;original(c,w,"disabled option original");VsAheadConfig.enabled=true;VS2ReflectionHelper.official=true;original(c,w,"official shipyard original");VS2ReflectionHelper.official=false;
   Entity seat=p.seat;p.seat=null;original(c,w,"dismounted after constructor original");check(p.isInRain(),"dismounted rain original");p.seat=seat;
   p.body=p.body.move(5,0,0);original(c,w,"body moved after iterator creation original");p.body=p.body.move(-5,0,0);p.world=new ServerLevel();original(c,w,"world changed after iterator creation original");p.world=w;
   p.seat.type=new ResourceLocation("other","seat");original(c,w,"different mount type original");p.seat.type=new ResourceLocation(type[0],type[1]);p.seat.pos=new BlockPos(0,100,0);original(c,w,"world seat original");p.seat.pos=new BlockPos(30000000,100,0);
   p.pos=new BlockPos(30000000,100,0);original(c,w,"player in shipyard original");p.pos=new BlockPos(0,100,0);
   var fake=new FakePlayer();fake.world=w;fake.seat=p.seat;track(fake,true);original(iterator(w,fake,fake.body),w,"FakePlayer constructor excludes body");check(fake.isInRain(),"FakePlayer rain original");
   var proxy=new ServerLevel(){};p.world=proxy;original(iterator(proxy,p,p.body),proxy,"non-real Level constructor original");check(p.isInRain(),"non-real Level rain original");p.world=w;
   original(iterator(w,p,p.body.inflate(1.00001)),w,"large sweep excluded");empty(iterator(w,p,p.body.inflate(1)),w,"inclusive one-block sweep boundary");
   var swept=iterator(w,p,p.body.expandTowards(4,0,0));
   w.cache.holder=new ChunkHolder(ChunkStatus.FULL);
   int priorDeferred=FlightWorkPressure.deferred, priorColumns=w.columns;
   check(swept.radaraddon$column(w,0,0,0,0)==null&&!w.cache.holder.future.isDone()
     &&FlightWorkPressure.deferred==priorDeferred+1&&w.columns==priorColumns,"pending anchored sweep defers without synchronous load");
   var ready=new ChunkAccess();w.cache.holder.future.complete(new Value(ready));
   check(swept.radaraddon$column(w,0,0,0,0)==ready&&FlightWorkPressure.deferred==priorDeferred+1
     &&w.columns==priorColumns,"completed FULL sweep keeps original column");
   w.cache.full=ready;original(swept,w,"resident FULL sweep retains installed reader");w.cache.full=null;w.cache.holder=null;
   original(iterator(w,p,p.body.expandTowards(33,0,0)),w,"overlong sweep excluded");
   original(iterator(w,p,p.body.move(3,0,0)),w,"detached sweep excluded");
   track(p,false);original(swept,w,"stationary sweep unchanged");track(p,true);
   for(double bad:new double[]{Double.NaN,Double.POSITIVE_INFINITY,Double.NEGATIVE_INFINITY})for(int axis=0;axis<6;axis++){double[] v={.2,100,.2,.8,101.8,.8};v[axis]=bad;AABB invalid=new AABB(v[0],v[1],v[2],v[3],v[4],v[5]);original(iterator(w,p,invalid),w,"nonfinite input bounds original");AABB saved=p.body;p.body=invalid;original(c,w,"nonfinite body after construction original");p.body=saved;}
   check(!FlightPassengerRead.missingBodyColumn(p,w,p.body,3,0),"far column rejected");check(c.radaraddon$column(w,1875000,0,30000000,0)==w,"transformed far ship column original");
   reads=w.rainReads;check(p.radaraddon$rainNamed(w,new BlockPos(1,100,0),a->((Level)a[0]).isRainingAt((BlockPos)a[1]))&&w.rainReads==reads+1,"non-exact rain X retained");check(!FlightPassengerRead.missingRainCell(p,w,new BlockPos(0,102,0)),"non-exact rain Y retained");
   p.body=new AABB(-1,100,-1,0,102,0);p.pos=new BlockPos(-1,100,-1);check(FlightPassengerRead.missingRainCell(p,w,new BlockPos(-1,102,-1)),"integer top and negative rain coordinates accepted exactly");
   var unknown=new Entity();unknown.world=w;original(iterator(w,unknown,unknown.body),w,"ordinary entity unchanged");
  }
  // These old branches remain valid without new passenger history, including a large support query.
  var w=new ServerLevel();var p=player(w,"radaraddon","seat_2");track(p,false);Object prior=FlightReadScope.enterSupport(p);empty(iterator(w,p,p.body.inflate(4)),w,"old support priority and broad scope retained");FlightReadScope.leaveSupport(prior);
  empty(iterator(w,p,new AABB(.2,400,.2,.8,402,.8)),w,"old outside-height fast path retained");
  var chair=new EscapeSeat();chair.active=true;chair.passenger=p;p.seat=chair;
  empty(iterator(w,p,p.body),w,"active occupied escape seat uses no-wait path without VS history");
  chair.distance2=36;original(iterator(w,p,p.body),w,"escape seat distance bound preserved");
  chair.distance2=0;chair.passenger=null;original(iterator(w,p,p.body),w,"wrong escape passenger preserved");
  chair.passenger=p;chair.active=false;original(iterator(w,p,p.body),w,"inactive escape seat preserved");
  System.out.println("PASS "+checks+" production passenger/rain/collision/history checks, original rain OR and old support/height branches; explicit Level/VS fixtures");
 }
}
'''

def classpath():
    path=Path(os.environ.get('FLIGHT_TEST_CLASSPATH_FILE', ROOT/'build/ammo-height-review/classpath.txt'))
    text=path.read_text(encoding='utf-8-sig').strip()
    # Accept either the original plain classpath or a single quoted JDK classpath argument.
    match=re.fullmatch(r'(?:-cp|-classpath|--class-path)\s+"([^"]+)"',text)
    return match[1] if match else text


def javap(*args):
    # The constant pool may contain non-UTF8 localized text on Windows. Assertions use ASCII descriptors.
    return subprocess.run(['javap',*args],check=True,capture_output=True,text=True,
                          encoding='utf-8',errors='backslashreplace').stdout


def main():
    paths=[SRC/'world/FlightPassengerRead.java',SRC/'mixin/MixinEntityRiderRainNoWait.java',
           SRC/'mixin/MixinRiderWorldBlockCollisions.java',SRC/'world/RiderWorldHeight.java',
           SRC/'world/RiderChunkGate.java']
    helper,rain,collision,world,history=[p.read_text(encoding='utf-8') for p in paths]
    paths.extend([SRC/'world/FlightSweepBounds.java', SRC/'world/FlightReadyChunks.java',
                  SRC/'mixin/MixinServerChunkCacheRiderNoWait.java'])
    hashes={str(p):hashlib.sha256(p.read_bytes()).hexdigest() for p in paths}
    for dep in [PACK.parents[1]/'libraries/net/minecraftforge/forge/1.20.1-47.3.32/forge-1.20.1-47.3.32-client.jar',Path.home()/'.gradle/caches/forge_gradle/minecraft_user_repo/net/minecraftforge/forge/1.20.1-47.2.0/forge-1.20.1-47.2.0-srg.jar']:
        text=javap('-p','-c','-classpath',str(dep),'net.minecraft.world.entity.Entity')
        method=re.split(r'\n  (?=\S)',text[text.index('private boolean m_20285_();'):])[0]
        assert method.count('Level.m_46758_')==2 and 'ifne' in method
    sd=javap('-p','-c','-v','-classpath',str(PACK/'mods/sliceanddice-forge-3.2.0.jar'),'com.possible_triangle.sliceanddice.mixins.LevelMixin')
    assert 'getWET_AIR' in sd and 'value="HEAD"' in sd and 'Level.m_8055_' in sd and 'BlockPos.m_6630_:(I)' in sd
    assert rain.count('@Group(name = "radaraddonPassengerRain", min = 2, max = 2)')==2
    assert json.loads((ROOT/'src/main/resources/mixins.radaraddon.json').read_text(encoding='utf-8'))['mixins'].count('MixinEntityRiderRainNoWait')==1
    print('PASS actual Forge47.2/47.3 exactly two short-circuited rain calls; Slice&Dice real HEAD wet-air reader; named/SRG group and registration',flush=True)
    sourcejar=Path.home()/'.gradle/caches/forge_gradle/minecraft_user_repo/net/minecraftforge/forge/1.20.1-47.2.0_mapped_official_1.20.1/forge-1.20.1-47.2.0_mapped_official_1.20.1-sources.jar'
    with zipfile.ZipFile(sourcejar) as z:expression=java_block(z.read('net/minecraft/world/entity/Entity.java').decode(),'private boolean isInRain()')
    code=JAVA.replace('__RAIN_EXPRESSION__',expression.replace('private ','').replace('this.level().isRainingAt(','this.rain(')).replace('__RAIN_OLD__',expression.replace('isInRain()','isInRainBefore()').replace('private ',''))
    code=code.replace('__RAIN__','\n'.join(java_block(rain,s) for s in ['private boolean radaraddon$rainSrg(','private boolean radaraddon$rainNamed(','private boolean radaraddon$rain(']).replace('private ',''))
    code=code.replace('__HELPER__','\n'.join(java_block(helper,s) for s in ['public static boolean bodyQuery(','public static boolean seatedSweep(','private static boolean finite(','public static boolean missingBodyColumn(','public static boolean missingRainCell(','private static boolean missing(']))
    code=code.replace('__WORLD__','\n'.join(java_block(world,s) for s in ['public static boolean isFlightSeat(','public static boolean missingWorldColumn(']))
    old_collision=run(['git','-C',str(ROOT),'show','bfcba9888:src/main/java/com/yourname/radaraddon/mixin/MixinRiderWorldBlockCollisions.java']).stdout
    old_column=java_block(old_collision,'private BlockGetter radaraddon$column(').replace('radaraddon$column(','radaraddon$columnBefore(')
    code=code.replace('__COLLISION__','\n'.join(java_block(collision,s) for s in ['private void radaraddon$worldBox(','private BlockGetter radaraddon$column('])+old_column)
    code=code.replace('__HISTORY__',java_block(history,'private static boolean gateOn(')+java_block(history,'private static byte carried(')+java_block(history,'public static boolean movingSeat(').replace(' movingSeat(',' actualMoving('))
    bounds=(SRC/'world/FlightSweepBounds.java').read_text(encoding='utf-8')
    code=code.replace('__SWEEP__',java_block(bounds,'static boolean includes(')+java_block(bounds,'private static boolean axis('))
    code=test_read_scopes.adapt_harness(code,SRC)
    cp=classpath()
    with tempfile.TemporaryDirectory(prefix='passenger-review-') as td:
        work=Path(td);file=work/'PassengerProbe.java';file.write_text(code,encoding='utf-8');out=work/'classes';out.mkdir()
        run(['java','-m','jdk.compiler/com.sun.tools.javac.Main','-proc:none','-encoding','UTF-8','-cp',cp,'-d',str(out),str(SRC/'world/FlightReadScope.java'),str(SRC/'world/RiderTrack.java'),str(file)])
        print(run(['java','-ea','-Xverify:all','-cp',str(out)+os.pathsep+cp,'PassengerProbe']).stdout.strip())
        with zipfile.ZipFile(ROOT/'libs/embeddium-0.3.31+mc1.20.1.jar') as z:
            with zipfile.ZipFile(io.BytesIO(z.read('META-INF/jarjar/mixinextras-forge-0.3.5.jar'))) as nested:extras=nested.read('META-INF/jars/MixinExtras-0.3.5.jar')
        jar=work/'extras.jar';jar.write_bytes(extras)
        run(['java','-m','jdk.compiler/com.sun.tools.javac.Main','-proc:none','-encoding','UTF-8','-cp',str(jar)+os.pathsep+cp,'-d',str(out),*map(str,paths[:3]+paths[5:7])])
        print('PASS complete production helper/rain/collision classes compile against actual MC + MixinExtras0.3.5')
    assert hashes=={str(p):hashlib.sha256(p.read_bytes()).hexdigest() for p in paths}

if __name__=='__main__':main()
