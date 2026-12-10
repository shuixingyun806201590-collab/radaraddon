#!/usr/bin/env python3
"""Production wall methods and complete real MC suffocation predicate/shapes; explicit world/VS fixtures."""
from pathlib import Path
import hashlib,io,json,os,re,tempfile,zipfile
import test_read_scopes
from contact_adapter_probe import java_block
from track_probe import run

ROOT=Path(__file__).resolve().parents[3];SRC=ROOT/'src/main/java/com/yourname/radaraddon'
PACK=Path('C:/Users/3k9s/Desktop/mcmc/.minecraft/versions/大冒险海权论V2.3 海猴V1.0')
JAVA=r'''
import java.util.*;import java.util.function.Predicate;import java.util.stream.Stream;
import net.minecraft.core.BlockPos;import net.minecraft.world.level.BlockGetter;import net.minecraft.world.level.block.*;import net.minecraft.world.level.block.state.BlockState;import net.minecraft.world.level.block.entity.BlockEntity;import net.minecraft.world.level.material.FluidState;import net.minecraft.world.phys.*;import net.minecraft.world.phys.shapes.*;import net.minecraft.resources.ResourceLocation;import com.yourname.radaraddon.world.FlightReadScope;
public class WallProbe {
 static int checks;static void check(boolean ok,String why){checks++;if(!ok)throw new AssertionError(why);}
 interface Operation<T>{T call(Object... args);}static final RuntimeException FAILURE=new RuntimeException("fixture");
 static class CallbackInfoReturnable<T>{T value;boolean cancelled;void setReturnValue(T v){value=v;cancelled=true;}}
 static class WallHook {__WALL__}
 static class LevelHook {__LEVEL__}
 static class Level extends LevelHook implements BlockGetter {
  int reads;BlockState state=Blocks.STONE.defaultBlockState();
  public BlockState getBlockState(BlockPos pos){var cb=new CallbackInfoReturnable<BlockState>();radaraddon$wallCell(pos,cb);if(cb.cancelled)return cb.value;reads++;return state;}
  public BlockEntity getBlockEntity(BlockPos p){return null;}public FluidState getFluidState(BlockPos p){return state.getFluidState();}public int getHeight(){return 384;}public int getMinBuildHeight(){return -64;}
 }
 static class Server {boolean same=true;boolean isSameThread(){return same;}}
 static class ServerLevel extends Level {Server server=new Server();Cache cache=new Cache();boolean debug;Server getServer(){return server;}Cache getChunkSource(){return cache;}boolean isDebug(){return debug;}}
 static class Cache {Set<Long> ready=new HashSet<>();int ticketReads;Object getChunkNow(int x,int z){return ready.contains(key(x,z))?this:null;}boolean hasChunk(int x,int z){ticketReads++;return true;}static long key(int x,int z){return ((long)x<<32)|(z&0xffffffffL);}}
 static class Entity extends WallHook {
  boolean noPhysics;Dimensions dimensions=new Dimensions();Vec3 eye=new Vec3(.5,101.62,.5);AABB body=new AABB(.2,100,.2,.8,101.8,.8);BlockPos feet=new BlockPos(0,100,0);ResourceLocation type;Level world;
  Level level(){return world;}BlockPos blockPosition(){return feet;}ResourceLocation getType(){return type;}AABB getBoundingBox(){return body;}Vec3 getEyePosition(){return eye;}
  __PREDICATE__ __BEFORE__
 }
 static class Dimensions{float width=.6f;}static class ServerPlayer extends Entity {Entity seat;Entity getVehicle(){return seat;}}static class FakePlayer extends ServerPlayer{}
 static class BuiltInRegistries {static final Registry ENTITY_TYPE=new Registry();}static class Registry {ResourceLocation getKey(ResourceLocation t){return t;}}
 static class VsPhysics {static boolean isShipyardBlock(ServerLevel l,BlockPos p){return p.getX()>20000000;}}
 static class VS2ReflectionHelper {static boolean official;static boolean isOfficialShipyardChunk(ServerLevel l,int x,int z){return official;}}
 static class VsAheadConfig {static boolean enabled=true;static boolean riders(){return enabled;}}
 static class RiderChunkGate {static boolean moving=true,thread=true;static boolean movingSeat(ServerPlayer p,Entity e){return moving;}static boolean onServerThread(){return thread;}}
 static class RiderWorldHeight {static final ResourceLocation SEAT=new ResourceLocation("create","seat"),FLIGHT_SEAT=new ResourceLocation("radaraddon","seat_2");__HELPER__}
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
  System.out.println("PASS "+checks+" actual wall hooks/helpers and complete MC predicate with real BlockState/Shapes; explicit Level/VS fixtures, no live mixin claim");
 }
}
'''

def main():
    paths=[SRC/'world/FlightReadScope.java',SRC/'world/RiderWorldHeight.java',SRC/'mixin/MixinEntityRiderWallScope.java',SRC/'mixin/MixinLevelRiderWallNoWait.java']
    hashes={str(p):hashlib.sha256(p.read_bytes()).hexdigest() for p in paths}
    scope,helper,wrapper,level=[p.read_text(encoding='utf-8') for p in paths]
    deps=[PACK.parents[1]/'libraries/net/minecraftforge/forge/1.20.1-47.3.32/forge-1.20.1-47.3.32-client.jar',Path.home()/'.gradle/caches/forge_gradle/minecraft_user_repo/net/minecraftforge/forge/1.20.1-47.2.0/forge-1.20.1-47.2.0-srg.jar']
    for dep in deps:
        out=run(['javap','-p','-c','-classpath',str(dep),'net.minecraft.world.entity.Entity']).stdout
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
    code=code.replace('__HELPER__','\n'.join(java_block(helper,s) for s in ['public static boolean isFlightSeat(','public static boolean missingWorldColumn(','public static boolean missingFluidCell(']))
    code=code.replace('__PREDICATE__',patched).replace('__BEFORE__',original.replace('isInWall()','isInWallBefore()')).replace('net.minecraftforge.common.util.FakePlayer','FakePlayer')
    cp=(ROOT/'build/ammo-height-review/classpath.txt').read_text(encoding='utf-8').strip()
    with tempfile.TemporaryDirectory(prefix='wall-review-') as td:
        work=Path(td);java=work/'WallProbe.java';java.write_text(code,encoding='utf-8');classes=work/'classes';classes.mkdir()
        run(['java','-m','jdk.compiler/com.sun.tools.javac.Main','-proc:none','-encoding','UTF-8','-cp',cp,'-d',str(classes),str(paths[0]),str(java)])
        print(run(['java','-ea','-Xverify:all','-Xmx1g','-XX:ActiveProcessorCount=2','-cp',str(classes)+os.pathsep+cp,'WallProbe']).stdout.strip())
        with zipfile.ZipFile(ROOT/'libs/embeddium-0.3.31+mc1.20.1.jar') as z:
            with zipfile.ZipFile(io.BytesIO(z.read('META-INF/jarjar/mixinextras-forge-0.3.5.jar'))) as nested:extras=nested.read('META-INF/jars/MixinExtras-0.3.5.jar')
        jar=work/'mixinextras.jar';jar.write_bytes(extras)
        run(['java','-m','jdk.compiler/com.sun.tools.javac.Main','-proc:none','-encoding','UTF-8','-cp',str(jar)+os.pathsep+str(classes)+os.pathsep+cp,'-d',str(classes),str(paths[2]),str(paths[3])])
        print('PASS actual full production wall mixin classes compile against MixinExtras 0.3.5 and mapped Minecraft')
    assert hashes=={str(p):hashlib.sha256(p.read_bytes()).hexdigest() for p in paths},'Product changed during review'

if __name__=='__main__':main()
