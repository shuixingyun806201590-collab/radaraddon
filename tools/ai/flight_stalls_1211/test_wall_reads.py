#!/usr/bin/env python3
"""Production wall methods and complete real MC suffocation predicate/shapes; explicit world/VS fixtures."""
from pathlib import Path
import hashlib,io,json,os,re,tempfile,zipfile
from test_passenger_reads import classpath, javap
from contact_adapter_probe import java_block
from track_probe import run

ROOT=Path(__file__).resolve().parents[3];SRC=ROOT/'src/main/java/com/yourname/radaraddon'
PACK=Path('C:/Users/3k9s/Desktop/mcmc/.minecraft/versions/大冒险海权论V2.3 海猴V1.0')
JAVA=r'''
import java.util.*;import java.util.function.Predicate;import java.util.stream.Stream;
import net.minecraft.core.BlockPos;import net.minecraft.world.level.BlockGetter;import net.minecraft.world.level.block.*;import net.minecraft.world.level.block.state.BlockState;import net.minecraft.world.level.block.entity.BlockEntity;import net.minecraft.world.level.material.FluidState;import net.minecraft.world.phys.*;import net.minecraft.world.phys.shapes.*;import net.minecraft.resources.ResourceLocation;import com.yourname.radaraddon.world.FlightReadScope;import com.yourname.radaraddon.world.RiderTrack;
public class WallProbe {
 static int checks;static void check(boolean ok,String why){checks++;if(!ok)throw new AssertionError(why);}
 interface Operation<T>{T call(Object... args);}static final RuntimeException FAILURE=new RuntimeException("fixture");
 static class CallbackInfoReturnable<T>{T value;boolean cancelled;void setReturnValue(T v){value=v;cancelled=true;}}
 static class WallHook {__WALL__}
 static class LevelHook {__LEVEL__}
 static class Level extends LevelHook implements BlockGetter {
  String dimension(){return "overworld";}int reads;BlockState state=Blocks.STONE.defaultBlockState();
  public BlockState getBlockState(BlockPos pos){var cb=new CallbackInfoReturnable<BlockState>();radaraddon$wallCell(pos,cb);if(cb.cancelled)return cb.value;reads++;return state;}
  public BlockEntity getBlockEntity(BlockPos p){return null;}public FluidState getFluidState(BlockPos p){return state.getFluidState();}public int getHeight(){return 384;}public int getMinBuildHeight(){return -64;}
 }
 static class Server {boolean same=true;boolean isSameThread(){return same;}}
 static class ServerLevel extends Level {Server server=new Server();Cache cache=new Cache();boolean debug;Server getServer(){return server;}Cache getChunkSource(){return cache;}boolean isDebug(){return debug;}}
 static class Cache {Set<Long> ready=new HashSet<>();int ticketReads;Object getChunkNow(int x,int z){return ready.contains(key(x,z))?this:null;}boolean hasChunk(int x,int z){ticketReads++;return true;}static long key(int x,int z){return ((long)x<<32)|(z&0xffffffffL);}}
 static class Entity extends WallHook {
  boolean noPhysics;Dimensions dimensions=new Dimensions();Vec3 eye=new Vec3(.5,101.62,.5);AABB body=new AABB(.2,100,.2,.8,101.8,.8);BlockPos feet=new BlockPos(0,100,0);ResourceLocation type;Level world;
  Level level(){return world;}BlockPos blockPosition(){return feet;}ResourceLocation getType(){return type;}AABB getBoundingBox(){return body;}Vec3 getEyePosition(){return eye;}
  float getBbWidth(){return dimensions.width;}int getBlockX(){return feet.getX();}int getBlockZ(){return feet.getZ();}
  Entity getFirstPassenger(){return null;}double distanceToSqr(Entity other){return 0;}
  __PREDICATE__ __BEFORE__
 }
 static class EscapeSeat extends Entity{boolean carrying(){return false;}}
 static class Dimensions{float width=.6f;}static class ServerPlayer extends Entity {ServerLevel serverLevel(){return (ServerLevel)world;}Entity seat;Entity getVehicle(){return seat;}}static class FakePlayer extends ServerPlayer{}
 static class BuiltInRegistries {static final Registry ENTITY_TYPE=new Registry();}static class Registry {ResourceLocation getKey(ResourceLocation t){return t;}}
 static class VsPhysics {static boolean isShipyardBlock(ServerLevel l,BlockPos p){return p.getX()>20000000;}}
 static class VS2ReflectionHelper {static boolean official;static boolean isOfficialShipyardChunk(ServerLevel l,int x,int z){return official;}}
 static class VsAheadConfig {static boolean enabled=true;static boolean riders(){return enabled;}}
 static class RiderChunkGate {static boolean moving=true,thread=true;static boolean movingSeat(ServerPlayer p,Entity e){return moving;}static boolean onServerThread(){return thread;}
  static final Thread server=Thread.currentThread();static int strict,depth,ownDepth,top;
  static final int[] OWN_X={0},OWN_Z={0};static final byte OWN=2;static final byte[] STACK={OWN};
  static long tick=100;static Map<ServerPlayer,RiderTrack> PLAYERS=new IdentityHashMap<>();
  __HISTORY__
 }
 static class RiderWorldHeight {static final ResourceLocation SEAT=new ResourceLocation("create","seat"),FLIGHT_SEAT=new ResourceLocation("radaraddon","seat_2");static boolean NO_GRACE;__HELPER__}
 static ServerPlayer player(ServerLevel w,String namespace,String id){var p=new ServerPlayer();p.world=w;p.seat=new Entity();p.seat.type=new ResourceLocation(namespace,id);p.seat.feet=new BlockPos(30000000,100,0);return p;}
 static boolean call(Entity e,Predicate<BlockPos> predicate){return e.radaraddon$wallSrg(Stream.of(new BlockPos(0,101,0)),predicate,a->{check(a[1]==predicate,"installed predicate identity retained");return ((Stream<BlockPos>)a[0]).anyMatch((Predicate<BlockPos>)a[1]);});}
 static void unchanged(ServerPlayer p,ServerLevel w,String why){int before=w.reads;check(p.isInWall()&&w.reads>before,why);check(FlightReadScope.wall()==null,"scope closed");}
 public static void main(String[] args)throws Exception{
  net.minecraft.SharedConstants.tryDetectVersion();net.minecraft.server.Bootstrap.bootStrap();for(var b:net.minecraft.core.registries.BuiltInRegistries.BLOCK)for(var s:b.getStateDefinition().getPossibleStates())s.initCache();
  for(String[] type:new String[][]{{"create","seat"},{"radaraddon","seat_2"}}){
   var w=new ServerLevel();var p=player(w,type[0],type[1]);check(w.cache.hasChunk(0,0)&&w.cache.getChunkNow(0,0)==null,"pending ticket fixture");int ticketReads=w.cache.ticketReads;
   check(p.isInWallBefore()&&w.reads>0,"old complete predicate reaches blocking-capable original and sees fixture stone");int before=w.reads;check(!p.isInWall()&&w.reads==before,"new complete predicate defers only missing own cell");check(w.cache.ticketReads==ticketReads,"pending hasChunk never trusted");
   w.cache.ready.add(Cache.key(0,0));unchanged(p,w,"resident stone retains full predicate true");w.state=Blocks.WATER.defaultBlockState();before=w.reads;check(!p.isInWall()&&w.reads>before,"resident water remains false and read");w.state=Blocks.AIR.defaultBlockState();before=w.reads;check(!p.isInWall()&&w.reads>before,"resident air remains false and read");w.state=Blocks.OAK_SLAB.defaultBlockState();check(!p.isInWall(),"real non-suffocating shape predicate unchanged");w.state=Blocks.STONE.defaultBlockState();w.cache.ready.clear();
   p.eye=new Vec3(15.95,101.62,.5);p.body=new AABB(15.65,100,.2,16.25,101.8,.8);p.feet=new BlockPos(15,100,0);w.cache.ready.add(Cache.key(1,0));before=w.reads;check(p.isInWall()&&w.reads>before,"mixed missing x15 and resident solid x16 still suffocates");w.cache.ready.clear();check(!p.isInWall(),"both missing columns defer");p.eye=new Vec3(.5,101.62,.5);p.body=new AABB(.2,100,.2,.8,101.8,.8);p.feet=new BlockPos(0,100,0);
   // A transient seat offset puts the complete vanilla eye slab above the player body.
   p.eye=new Vec3(.5,102.2,.5);var probe=new BlockPos(0,102,0);
   check(!RiderWorldHeight.missingFluidCell(p,w,probe)&&RiderWorldHeight.missingWallCell(p,w,probe),"eye fallback distinct from body reader");
   before=w.reads;check(!p.isInWall()&&w.reads==before,"unknown eye slab outside body does not wait");
   w.cache.ready.add(Cache.key(0,0));unchanged(p,w,"resident eye-only stone still suffocates");w.cache.ready.clear();
   VS2ReflectionHelper.official=true;unchanged(p,w,"eye-only shipyard retained");VS2ReflectionHelper.official=false;
   check(!RiderWorldHeight.missingWallCell(p,w,new BlockPos(1,102,0))&&!RiderWorldHeight.missingWallCell(p,w,new BlockPos(0,102,1)),"neighboring cells outside eye width not masked");
   check(!RiderWorldHeight.missingWallCell(p,w,new BlockPos(0,103,0)),"vertical neighbor not masked");
   p.eye=new Vec3(.5,101.9999996,.5);check(RiderWorldHeight.missingWallCell(p,w,probe),"thin slab enters next cell");
   p.eye=new Vec3(.5,101.9999994,.5);check(!RiderWorldHeight.missingWallCell(p,w,probe),"thin slab stops before next cell");
   p.eye=new Vec3(.759,102.2,.5);check(!RiderWorldHeight.missingWallCell(p,w,new BlockPos(1,102,0)),"horizontal slab excludes next cell");
   p.eye=new Vec3(.761,102.2,.5);check(RiderWorldHeight.missingWallCell(p,w,new BlockPos(1,102,0)),"horizontal slab spans next cell");
   p.eye=new Vec3(.5,102.2,-.1);w.cache.ready.add(Cache.key(0,-1));unchanged(p,w,"negative resident eye column retained");w.cache.ready.clear();
   before=w.reads;check(!p.isInWall()&&w.reads==before,"both missing eye-only columns defer");
   for(var far:new Vec3[]{new Vec3(1.81,102.2,.5),new Vec3(.5,102.81,.5),new Vec3(.5,102.2,-.81)}){
    p.eye=far;unchanged(p,w,"detached eye beyond body plus one preserved");
   }
   p.eye=new Vec3(.5,102.2,.5);RiderChunkGate.moving=false;
   var track=new RiderTrack();track.dimension=w.dimension().hashCode();track.own=System.nanoTime()-10000000000L;
   track.ownTick=RiderChunkGate.tick-RiderChunkGate.LINGER_TICKS;RiderChunkGate.PLAYERS.put(p,track);
   unchanged(p,w,"recent passenger outside movement scope preserved");
   RiderChunkGate.ownDepth=1;RiderChunkGate.top=1;
   before=w.reads;check(!p.isInWall()&&w.reads==before,"current movement scope survives wall-clock stall at grace boundary");
   RiderChunkGate.strict=1;unchanged(p,w,"strict nested read overrides grace");RiderChunkGate.strict=0;
   RiderWorldHeight.NO_GRACE=true;unchanged(p,w,"grace disabled preserves original");RiderWorldHeight.NO_GRACE=false;
   track.dimension++;unchanged(p,w,"dimension change expires history");track.dimension--;
   track.ownTick--;unchanged(p,w,"expired grace no longer defers");
   RiderChunkGate.PLAYERS.remove(p);RiderChunkGate.top=RiderChunkGate.ownDepth=0;
   p.eye=new Vec3(.5,101.62,.5);
   RiderChunkGate.moving=false;unchanged(p,w,"stationary passenger original");RiderChunkGate.moving=true;Entity seat=p.seat;p.seat=null;unchanged(p,w,"walking player original");p.seat=seat;
   w.server.same=false;unchanged(p,w,"off-thread world original");w.server.same=true;RiderChunkGate.thread=false;unchanged(p,w,"outside server tick scope original");RiderChunkGate.thread=true;w.debug=true;unchanged(p,w,"debug original");w.debug=false;
   VsAheadConfig.enabled=false;unchanged(p,w,"rider option off original");VsAheadConfig.enabled=true;VS2ReflectionHelper.official=true;unchanged(p,w,"shipyard column original");VS2ReflectionHelper.official=false;p.seat.feet=new BlockPos(0,100,0);unchanged(p,w,"world seat original");p.seat.feet=new BlockPos(30000000,100,0);
   var fake=new FakePlayer();fake.world=w;fake.seat=p.seat;unchanged(fake,w,"FakePlayer original");var proxy=new ServerLevel(){};p.world=proxy;unchanged(p,proxy,"non-real ServerLevel original");p.world=w;
   Object outer=FlightReadScope.enterWall(p);var ordinary=new Entity();ordinary.world=w;check(call(ordinary,pos->{check(FlightReadScope.wall()==null,"ordinary nested masks outer");return w.getBlockState(pos)==w.state;}),"nested ordinary original preserved");check(FlightReadScope.wall()==p,"ordinary restores outer");
   var other=player(w,type[0],type[1]);check(call(other,pos->{check(FlightReadScope.wall()==other,"other player owns nested scope");return true;}),"nested player result true");check(FlightReadScope.wall()==p,"different player restores outer");check(!call(p,pos->{check(FlightReadScope.wall()==p,"same player nested scope");return false;}),"original false preserved");
   try{call(ordinary,pos->{throw FAILURE;});throw new AssertionError("exception swallowed");}catch(RuntimeException ex){check(ex==FAILURE&&FlightReadScope.wall()==p,"exception identity and masked finally restore");}
   var thread=new Thread(()->{if(FlightReadScope.wall()!=null)throw new AssertionError("leaked across thread");});final Throwable[] fail={null};thread.setUncaughtExceptionHandler((t,e)->fail[0]=e);thread.start();thread.join();check(fail[0]==null,"thread-local separation");
   Object fluid=FlightReadScope.enterFluid(other),weather=FlightReadScope.enterWeather(w),support=FlightReadScope.enterSupport(other);check(FlightReadScope.wall()==p&&FlightReadScope.fluid()==other&&FlightReadScope.weather(w)&&FlightReadScope.support(other),"all four scopes independent");FlightReadScope.leaveFluid(fluid);FlightReadScope.leaveWeather(weather);FlightReadScope.leaveSupport(support);
   p.noPhysics=true;before=w.reads;check(!p.isInWall()&&w.reads==before&&FlightReadScope.wall()==p,"actual noPhysics early false never traverses stream or changes outer scope");p.noPhysics=false;FlightReadScope.leaveWall(outer);check(FlightReadScope.wall()==null,"final scope releases player");before=w.reads;check(w.getBlockState(new BlockPos(0,101,0))==w.state&&w.reads==before+1,"outside wall scope original read");
  }
  ejectionProbe();
  System.out.println("PASS "+checks+" actual wall hooks/helpers and complete MC predicate with real BlockState/Shapes; explicit Level/VS fixtures, no live mixin claim");
 }
}
'''

EJECTION=r'''
 static class ParachuteEntity extends Entity {
  static final byte FLYING=0; int age;byte state;boolean removed;ServerPlayer passenger;double distance2;
  ParachuteEntity(ServerPlayer p){world=p.world;type=new ResourceLocation("radaraddon","parachute");passenger=p;p.seat=this;}
  Entity getFirstPassenger(){return passenger;}double distanceToSqr(Entity other){return distance2;}
  byte state(){return state;}boolean isRemoved(){return removed;}
  __CANOPY__
 }
 static void ejectionProbe(){
  var w=new ServerLevel();var p=player(w,"radaraddon","seat_2");var c=new ParachuteEntity(p);
  RiderChunkGate.moving=false;w.time=822;
  unchanged(p,w,"ordinary parachute without an ejection uses original reads");
  c.markEjection(p);
  int before=w.reads;
  check(!p.isInWall()&&before==w.reads&&w.cache.ticketReads==0,"first ejection probe cannot synchronously load a pending column");
  check(!RiderWorldHeight.isFlightSeat(c)&&!RiderWorldHeight.fluidPassenger(p,c)&&!RiderWorldHeight.missingWorldColumn(p,w,0,0),"no other seat permissions");
  check(!RiderWorldHeight.missingWallCell(p,w,p.feet),"body outside the eye slab remains solid");
  check(w.getBlockState(new BlockPos(0,101,0))==w.state&&w.reads==before+1,"normal block reads still work");
  w.cache.ready.add(Cache.key(0,0));unchanged(p,w,"ready ejection column still suffocates");w.cache.ready.clear();
  p.eye=new Vec3(15.95,101.62,.5);p.body=new AABB(15.65,100,.2,16.25,101.8,.8);p.feet=new BlockPos(15,100,0);
  w.cache.ready.add(Cache.key(1,0));unchanged(p,w,"resident stone across pending chunk edge still suffocates");w.cache.ready.clear();
  before=w.reads;check(!p.isInWall()&&w.reads==before,"pending cells on both sides defer");
  c.feet=new BlockPos(30000000,100,0);unchanged(p,w,"canopy in shipyard");c.feet=p.feet;
  VS2ReflectionHelper.official=true;unchanged(p,w,"official shipyard column");VS2ReflectionHelper.official=false;
  var oldFeet=p.feet;p.feet=new BlockPos(30000000,100,0);unchanged(p,w,"player in shipyard");p.feet=oldFeet;
  w.server.same=false;unchanged(p,w,"off thread");w.server.same=true;
  VsAheadConfig.enabled=false;unchanged(p,w,"feature disabled");VsAheadConfig.enabled=true;
  w.debug=true;unchanged(p,w,"debug level");w.debug=false;
  c.distance2=36;unchanged(p,w,"detached canopy");c.distance2=0;
  c.state=1;unchanged(p,w,"landed canopy");c.state=0;
  c.removed=true;unchanged(p,w,"removed canopy");c.removed=false;
  var other=player(w,"radaraddon","seat_2");other.id=2;other.seat=c;c.passenger=other;
  unchanged(other,w,"unmarked rider cannot inherit the opening");unchanged(p,w,"pilot must be the actual passenger");c.passenger=p;
  var fake=new FakePlayer();fake.world=w;var fakeChute=new ParachuteEntity(fake);fakeChute.markEjection(fake);
  unchanged(fake,w,"fake player excluded");
  int duration=ParachuteMath.DEPLOY_TICKS;
  w.time+=duration-1;check(!p.isInWall(),"still protected while opening");w.time++;
  unchanged(p,w,"world time expires even a non-ticking canopy");
  c=new ParachuteEntity(p);c.markEjection(p);c.age=duration;unchanged(p,w,"deployed canopy");
  c=new ParachuteEntity(p);c.markEjection(p);c.removePassenger(p);
  unchanged(p,w,"dismount revokes even a same-player remount");RiderChunkGate.moving=true;
 }
'''

def main():
    paths=[SRC/'world/FlightReadScope.java',SRC/'world/RiderWorldHeight.java',SRC/'mixin/MixinEntityRiderWallScope.java',SRC/'mixin/MixinLevelRiderWallNoWait.java']
    paths.extend([SRC/'world/RiderChunkGate.java', SRC/'world/RiderTrack.java',SRC/'parachute/ParachuteEntity.java',
                  SRC/'testflight/craft/EscapeSeat.java',SRC/'parachute/ParachuteMath.java'])
    hashes={str(p):hashlib.sha256(p.read_bytes()).hexdigest() for p in paths}
    scope,helper,wrapper,level,gate,track,canopy,seat,_=[p.read_text(encoding='utf-8') for p in paths]
    tick=java_block(seat,'public void tick()')
    assert tick.index('rider.removeVehicle()') < tick.index('EjectionReserve.arm(rider,getId())')
    reserve=(SRC/'parachute/EjectionReserve.java').read_text(encoding='utf-8')
    separation=tick+java_block(reserve,'static void arm(')
    assert 'ParachuteEntity.deploy(' not in separation and 'SLOW_FALLING' not in separation
    pull=java_block(reserve,'static void pull(')
    failure='if(!canopy.isAddedToWorld() || pilot.getVehicle()!=canopy)'
    assert pull.index('ParachuteEntity.deploy(') < pull.index(failure) < pull.index('}else{') < pull.index('canopy.markEjection(pilot)')
    deps=[PACK.parents[1]/'libraries/net/minecraftforge/forge/1.20.1-47.3.32/forge-1.20.1-47.3.32-client.jar',Path.home()/'.gradle/caches/forge_gradle/minecraft_user_repo/net/minecraftforge/forge/1.20.1-47.2.0/forge-1.20.1-47.2.0-srg.jar']
    for dep in deps:
        out=javap('-p','-c','-classpath',str(dep),'net.minecraft.world.entity.Entity')
        body=re.split(r'\n  (?=\S)',out[out.index('public boolean m_5830_();'):])[0]
        assert body.count('Stream.anyMatch:(Ljava/util/function/Predicate;)Z')==1 and 'Field f_19794_:Z' in body
        assert body.index('ireturn')<body.index('Stream.anyMatch:')
    vs=PACK/'mods/valkyrienskies-120-2.3.0-beta.10.jar'
    with zipfile.ZipFile(vs) as z:
        targets=[n for n in z.namelist() if n.endswith('.class') and '/mixin/' in n and any(v in z.read(n) for v in [b'isInWall',b'm_5830_'])]
        assert targets==[],targets
    registered=json.loads((ROOT/'src/main/resources/mixins.radaraddon.json').read_text(encoding='utf-8'))['mixins']
    assert registered.count('MixinEntityRiderWallScope')==registered.count('MixinLevelRiderWallNoWait')==1
    assert wrapper.count('@Group(name = "radaraddonWallRead", min = 1, max = 1)')==2
    print('PASS actual Forge 47.2/47.3 unique anyMatch/noPhysics entry; actual VS mixins have no wall target; JSON exact-once')
    source_jar=Path.home()/'.gradle/caches/forge_gradle/minecraft_user_repo/net/minecraftforge/forge/1.20.1-47.2.0_mapped_official_1.20.1/forge-1.20.1-47.2.0_mapped_official_1.20.1-sources.jar'
    with zipfile.ZipFile(source_jar) as z:original=java_block(z.read('net/minecraft/world/entity/Entity.java').decode(),'public boolean isInWall()')
    patched=original.replace('return BlockPos.betweenClosedStream(aabb).anyMatch(', 'return radaraddon$wallNamed(BlockPos.betweenClosedStream(aabb), (Predicate<BlockPos>) ')
    assert patched!=original
    patched=patched.replace('});','}, a -> ((Stream<BlockPos>)a[0]).anyMatch((Predicate<BlockPos>)a[1]));')
    methods='\n'.join(java_block(wrapper,s) for s in ['private boolean radaraddon$wallSrg(','private boolean radaraddon$wallNamed(','private boolean radaraddon$wall(','private static Object radaraddon$wallOwner(']).replace('private ','')
    code=JAVA.replace('__WALL__',methods).replace('__LEVEL__',java_block(level,'private void radaraddon$wallCell(').replace('private ',''))
    code=code.replace('__HELPER__','\n'.join(java_block(helper,s) for s in ['public static boolean isFlightSeat(','public static boolean missingWorldColumn(','public static boolean fluidPassenger(','public static boolean missingFluidCell(','public static boolean wallPassenger(','private static boolean missingWallColumn(','public static boolean missingWallCell(']))
    opening='\n'.join(java_block(canopy,s) for s in ['public void markEjection(', 'public boolean openingAfterEjection(', 'protected void removePassenger('])
    fields='\n'.join(re.findall(r'private (?:int ejectedPilotId|long ejectionUntil)[^;]*;',canopy))
    code=code.replace(' static class Dimensions',EJECTION.replace('__CANOPY__',fields+opening.replace('(Player pilot)','(ServerPlayer pilot)'))+' static class Dimensions')
    code=code.replace('String dimension(){','long time;long getGameTime(){return time;}String dimension(){')
    code=code.replace('boolean noPhysics;', 'int id=1;int getId(){return id;}boolean isAlive(){return true;}protected void removePassenger(Entity p){}boolean noPhysics;')
    code=code.replace('import java.util.*;','import java.util.*;import com.yourname.radaraddon.parachute.ParachuteMath;')
    code=code.replace('__PREDICATE__',patched).replace('__BEFORE__',original.replace('isInWall()','isInWallBefore()')).replace('net.minecraftforge.common.util.FakePlayer','FakePlayer')
    history='\n'.join(java_block(gate,s) for s in ['private static boolean gateOn(', 'public static boolean recentTravel(', 'public static boolean open(ServerLevel'])
    for name in ['LINGER','LINGER_TICKS','OWN_NEAR']:
        value=re.search(r'\b'+name+r'\s*=\s*([\d_]+L?)\b',gate)[1]
        history+='static final '+('long ' if name=='LINGER' else 'int ')+name+'='+value+';'
    code=code.replace('__HISTORY__',history).replace('com.yourname.radaraddon.testflight.craft.EscapeSeat','EscapeSeat')
    cp=classpath()
    with tempfile.TemporaryDirectory(prefix='wall-review-') as td:
        work=Path(td);java=work/'WallProbe.java';java.write_text(code,encoding='utf-8');classes=work/'classes';classes.mkdir()
        run(['java','-m','jdk.compiler/com.sun.tools.javac.Main','-proc:none','-encoding','UTF-8','-cp',cp,'-d',str(classes),str(paths[0]),str(paths[5]),str(java)])
        print(run(['java','-ea','-Xverify:all','-Xmx384m','-XX:ActiveProcessorCount=2','-cp',str(classes)+os.pathsep+cp,'WallProbe']).stdout.strip())
        with zipfile.ZipFile(ROOT/'libs/embeddium-0.3.31+mc1.20.1.jar') as z:
            with zipfile.ZipFile(io.BytesIO(z.read('META-INF/jarjar/mixinextras-forge-0.3.5.jar'))) as nested:extras=nested.read('META-INF/jars/MixinExtras-0.3.5.jar')
        jar=work/'mixinextras.jar';jar.write_bytes(extras)
        run(['java','-m','jdk.compiler/com.sun.tools.javac.Main','-proc:none','-encoding','UTF-8','-cp',str(jar)+os.pathsep+str(classes)+os.pathsep+cp,'-d',str(classes),*map(str,paths[1:4]+paths[6:])])
        print('PASS actual full production wall mixin classes compile against MixinExtras 0.3.5 and mapped Minecraft')
    assert hashes=={str(p):hashlib.sha256(p.read_bytes()).hexdigest() for p in paths},'Product changed during review'

if __name__=='__main__':main()
