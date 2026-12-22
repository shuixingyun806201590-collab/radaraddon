#!/usr/bin/env python3
"""Production scope + hook method probes; MC/VS/chunk-holder boundaries are explicit fixtures."""
from pathlib import Path
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[3]
sys.path.insert(0, str(ROOT / 'tools/ai/airborne_reliability_regression'))
from contact_adapter_probe import java_block
from track_probe import compile_probe, run

# Both harnesses exercise the same production peek, with an explicit holder boundary.
CACHE = r'''
 static class ChunkPos {static long asLong(int x,int z){return (x&0xffffffffL)|((long)z<<32);}}
 static class ChunkStatus {static final ChunkStatus BIOMES=new ChunkStatus(), FULL=new ChunkStatus();}
 static class Value {ChunkAccess chunk;Value(ChunkAccess c){chunk=c;}Optional<ChunkAccess> left(){return Optional.ofNullable(chunk);}}
 static class ChunkHolder {
  static final Value UNLOADED_CHUNK=new Value(null);
  CompletableFuture<Value> future=new CompletableFuture<>();int reads; final ChunkStatus expected;
  ChunkHolder(ChunkStatus expected){this.expected=expected;}
  CompletableFuture<Value> getFutureIfPresent(ChunkStatus s){check(s==expected,"only requested stage queried");reads++;return future;}
 }
 __READY__
 static class ServerChunkCache implements FlightReadyChunks {
  ChunkAccess full;ChunkAccess getChunkNow(int x,int z){return full;}
  ChunkHolder holder;int holderReads;long column;
  private ChunkHolder getVisibleChunkIfPresent(long p){holderReads++;column=p;return holder;}
  __PEEK__
 }
 static class EscapeSeat extends Entity {boolean active;boolean carrying(){return active;}}
 static class FlightWorkPressure {static int deferred;static void deferredSweep(){deferred++;}}
'''


def adapt_harness(code, sources):
    mixin = (sources / 'mixin/MixinServerChunkCacheRiderNoWait.java').read_text(encoding='utf-8')
    ready = (sources / 'world/FlightReadyChunks.java').read_text(encoding='utf-8')
    cache = CACHE.replace('__READY__', java_block(ready, 'public interface FlightReadyChunks'))
    cache = cache.replace('__PEEK__', java_block(mixin, 'public ChunkAccess radaraddon$peek('))
    code = code.replace('__CACHE__', cache)
    # Only remap fully qualified names to their nested fixtures. Keep all method bodies.
    for name in ('com.yourname.radaraddon.testflight.craft.EscapeSeat',
                 'com.yourname.radaraddon.world.RiderChunkGate',
                 'com.yourname.radaraddon.world.FlightReadyChunks',
                 'com.yourname.radaraddon.world.FlightWorkPressure',
                 'net.minecraft.world.level.chunk.ChunkStatus'):
        code = code.replace(name, name.rsplit('.', 1)[1])
    return code


JAVA = r'''
import java.util.*;
import java.util.concurrent.*;
import com.yourname.radaraddon.world.FlightReadScope;
public class ReadScopesProbe {
 static int checks;
 static void check(boolean v,String label){checks++;if(!v)throw new AssertionError(label);}
 static final RuntimeException FAILURE=new RuntimeException("fixture failure");
 interface Operation<T>{T call(Object... args);}
 static class Holder<T>{}
 static class Biome{}
 static class BlockPos {boolean shipyard;int x,z;BlockPos(boolean s){shipyard=s;}int getX(){return x;}int getZ(){return z;}}
 static class Vec3{}
 static class AABB {double minY=100,maxY=101;}
 static class Cursor {int nextY(){return 100;}}
 interface BlockGetter{}
 interface CollisionGetter {BlockGetter getChunkForCollisions(int x,int z);}
 static class EmptyBlockGetter implements BlockGetter {static final EmptyBlockGetter INSTANCE=new EmptyBlockGetter();}
 static class ChunkAccess implements BlockGetter {}
 static class Level implements CollisionGetter {
  int supports,columns; boolean fail;Entity expected;BlockGetter resident=new ChunkAccess();
  Optional<BlockPos> findSupportingBlock(Entity e,AABB box){supports++;check(FlightReadScope.support(e)==(e==expected),"support scope visible only for expected entity");if(fail)throw FAILURE;return Optional.of(new BlockPos(false));}
  public BlockGetter getChunkForCollisions(int x,int z){columns++;return resident;}
 }
 static class Server {boolean same=true;boolean isSameThread(){return same;}}
 static class ServerLevel extends Level {
  Server server=new Server();ServerChunkCache cache=new ServerChunkCache();boolean debug;Server getServer(){return server;}boolean isDebug(){return debug;}ServerChunkCache getChunkSource(){return cache;}
  int getMinBuildHeight(){return -64;}int getMaxBuildHeight(){return 320;}
 }
 static class Entity {Entity passenger;double distance2;Entity getFirstPassenger(){return passenger;}double distanceToSqr(Entity ignored){return distance2;}BlockPos pos=new BlockPos(false);Object type;BlockPos blockPosition(){return pos;}Object getType(){return type;}}
 static class ServerPlayer extends Entity {Level level;Entity seat;Level level(){return level;}Entity getVehicle(){return seat;}}
 static class ResourceLocation {String value;ResourceLocation(String a,String b){value=a+":"+b;}public boolean equals(Object o){return o instanceof ResourceLocation r&&value.equals(r.value);}}
 static class Registry {ResourceLocation getKey(Object t){return (ResourceLocation)t;}}
 static class BuiltInRegistries {static final Registry ENTITY_TYPE=new Registry();}
 static class VsPhysics {static boolean isShipyardBlock(ServerLevel l,BlockPos p){return p.shipyard;}}
 static class RiderChunkGate {static boolean thread=true,moving=true;static boolean onServerThread(){return thread;}static boolean fast(Entity e){throw new AssertionError("unexpected sweep history");}static boolean movingSeat(ServerPlayer p,Entity s){return moving;}}
 static class VsAheadConfig {static boolean enabled=true;static boolean riders(){return enabled;}}
 static class RiderSupportHeight {static boolean outside(double a,double b,int min,int max){return b<=min||a>=max;}}
 static class VS2ReflectionHelper {static boolean official;static boolean isOfficialShipyardChunk(ServerLevel l,int x,int z){return official;}}
 static class RiderWorldHeight {static final ResourceLocation SEAT=new ResourceLocation("create","seat"),FLIGHT_SEAT=new ResourceLocation("radaraddon","seat_2");static final boolean TRACE=false;__SEAT__ __MISSING__ static void trace(int i,ServerPlayer p,ServerLevel l,int x,int y,int z,AABB box){}}
 __CACHE__
 static class WeatherHook {__WEATHER__}
 static class SupportHook {
  static final ResourceLocation radaraddon$createSeat=new ResourceLocation("create","seat");
  __SUPPORT__
 }
 static class CollisionHook {
  ServerPlayer radaraddon$supportRider,radaraddon$heightRider,radaraddon$bodyRider,radaraddon$sweepRider;AABB box=new AABB();Cursor cursor=new Cursor();
  __COLUMN__
 }
 // This legacy probe never initializes the new body-reader field; its old support/height assertions stay unchanged.
 static class FlightPassengerRead {static boolean seatedSweep(ServerPlayer p,AABB b){throw new AssertionError("unexpected sweep");}static boolean missingBodyColumn(ServerPlayer p,ServerLevel l,AABB b,int x,int z){throw new AssertionError("legacy support/height probe unexpectedly reached new body branch");}}
 public static void main(String[] args)throws Exception {
  Object a=new Object(),b=new Object();
  check(!FlightReadScope.weather(a)&&!FlightReadScope.support(a),"scope initially closed");
  Object outer=FlightReadScope.enterWeather(a);Object nested=FlightReadScope.enterWeather(b);
  check(FlightReadScope.weather(b)&&!FlightReadScope.weather(a),"nested world identity");
  FlightReadScope.leaveWeather(nested);check(FlightReadScope.weather(a),"nested restore");
  Thread t=new Thread(()->{if(FlightReadScope.weather(a)||FlightReadScope.support(a))throw new AssertionError("thread leak");});
  final Throwable[] failure={null};t.setUncaughtExceptionHandler((thread,err)->failure[0]=err);t.start();t.join();check(failure[0]==null,"thread local separation");
  FlightReadScope.leaveWeather(outer);check(!FlightReadScope.weather(a),"scope closed");
  var weather=new WeatherHook();var world=new ServerLevel();var biome=new Holder<Biome>();var pos=new BlockPos(false);
  check(weather.radaraddon$biome(world,pos,call->{check(call[0]==world&&call[1]==pos,"original operation coordinates unchanged");check(FlightReadScope.weather(world),"weather operation scoped");return biome;})==biome,"original biome returned");
  check(!FlightReadScope.weather(world),"weather normal cleanup");
  outer=FlightReadScope.enterWeather(a);
  try{weather.radaraddon$biome(world,pos,call->{throw FAILURE;});throw new AssertionError("exception swallowed");}catch(RuntimeException ex){check(ex==FAILURE,"original exception preserved");}
  check(FlightReadScope.weather(a)&&!FlightReadScope.weather(world),"weather finally restores enclosing scope");FlightReadScope.leaveWeather(outer);
  world.server.same=false;weather.radaraddon$biome(world,pos,call->{check(!FlightReadScope.weather(world),"off-thread operation unscoped");return biome;});world.server.same=true;
  var hook=new ServerChunkCache();var ready=new ChunkAccess();hook.full=ready;
  check(hook.radaraddon$peek(1,2,ChunkStatus.BIOMES)==ready&&hook.holderReads==0,"resident FULL wins");hook.full=null;
  check(hook.radaraddon$peek(1,2,ChunkStatus.BIOMES)==null,"absent holder fallback");check(hook.column==ChunkPos.asLong(1,2),"same column requested");hook.holder=new ChunkHolder(ChunkStatus.BIOMES);
  check(hook.radaraddon$peek(1,2,ChunkStatus.BIOMES)==null&&!hook.holder.future.isDone(),"pending BIOMES not waited or completed");
  hook.holder.future.complete(new Value(ready));check(hook.radaraddon$peek(1,2,ChunkStatus.BIOMES)==ready,"completed BIOMES preserved before FULL");
  hook.holder.future=CompletableFuture.completedFuture(ChunkHolder.UNLOADED_CHUNK);check(hook.radaraddon$peek(1,2,ChunkStatus.BIOMES)==null,"unloaded future fallback");
  hook.holder.future=new CompletableFuture<>();hook.holder.future.completeExceptionally(FAILURE);check(hook.radaraddon$peek(1,2,ChunkStatus.BIOMES)==null,"failed future fallback");
  hook.holder.future=new CompletableFuture<>();hook.holder.future.cancel(false);check(hook.radaraddon$peek(1,2,ChunkStatus.BIOMES)==null,"cancelled future fallback");
  var player=new ServerPlayer();player.level=world;player.seat=new Entity();player.seat.type=new ResourceLocation("create","seat");player.seat.pos.shipyard=true;
  var support=new SupportHook();var box=new AABB();world.expected=player;
  check(support.radaraddon$support(world,player,box,true,null).isPresent(),"loaded support result preserved");check(!FlightReadScope.support(player),"support normal cleanup");
  outer=FlightReadScope.enterSupport(a);world.fail=true;
  try{support.radaraddon$support(world,player,box,true,null);throw new AssertionError("exception swallowed");}catch(RuntimeException ex){check(ex==FAILURE,"support exception preserved");}
  check(FlightReadScope.support(a)&&!FlightReadScope.support(player),"support finally restores outer scope");FlightReadScope.leaveSupport(outer);world.fail=false;
  world.expected=null;
  support.radaraddon$support(world,player,box,true,new Vec3());support.radaraddon$support(world,player,box,false,null);
  RiderChunkGate.moving=false;support.radaraddon$support(world,player,box,true,null);RiderChunkGate.moving=true;
  player.seat.type=new ResourceLocation("other","seat");support.radaraddon$support(world,player,box,true,null);player.seat.type=new ResourceLocation("create","seat");
  player.seat.pos.shipyard=false;support.radaraddon$support(world,player,box,true,null);player.seat.pos.shipyard=true;
  player.pos.shipyard=true;support.radaraddon$support(world,player,box,true,null);player.pos.shipyard=false;
  world.debug=true;support.radaraddon$support(world,player,box,true,null);world.debug=false;
  VsAheadConfig.enabled=false;support.radaraddon$support(world,player,box,true,null);VsAheadConfig.enabled=true;
  box.minY=400;box.maxY=401;int before=world.supports;check(support.radaraddon$support(world,player,box,true,null).isEmpty()&&world.supports==before,"old outside-height fast path retained");
  var columns=new CollisionHook();columns.radaraddon$supportRider=player;outer=FlightReadScope.enterSupport(player);
  before=world.columns;check(columns.radaraddon$column(world,1,2,16,32)==EmptyBlockGetter.INSTANCE&&world.columns==before,"scoped missing world column does not request chunk");
  world.cache.full=new ChunkAccess();check(columns.radaraddon$column(world,1,2,16,32)==world.resident&&world.columns==before+1,"resident column keeps installed reader");world.cache.full=null;
  FlightReadScope.leaveSupport(outer);check(columns.radaraddon$column(world,1,2,16,32)==world.resident,"expired scope never skips collision column");
  outer=FlightReadScope.enterSupport(b);check(columns.radaraddon$column(world,1,2,16,32)==world.resident,"other player scope never skips collision column");FlightReadScope.leaveSupport(outer);
  check(!RiderWorldHeight.missingWorldColumn(player,world,3,0),"distant column preserved");
  VS2ReflectionHelper.official=true;check(!RiderWorldHeight.missingWorldColumn(player,world,0,0),"official shipyard column preserved");VS2ReflectionHelper.official=false;
  Entity oldSeat=player.seat;player.seat=null;check(!RiderWorldHeight.missingWorldColumn(player,world,0,0),"dismounted player preserved");player.seat=oldSeat;
  player.seat.type=new ResourceLocation("other","seat");check(!RiderWorldHeight.missingWorldColumn(player,world,0,0),"other seat preserved");player.seat.type=new ResourceLocation("create","seat");
  world.server.same=false;check(!RiderWorldHeight.missingWorldColumn(player,world,0,0),"off-thread column preserved");world.server.same=true;
  ServerLevel otherWorld=new ServerLevel();check(!RiderWorldHeight.missingWorldColumn(player,otherWorld,0,0),"other world preserved");
  player.seat.type=new ResourceLocation("radaraddon","seat_2");world.expected=player;box.minY=100;box.maxY=101;
  check(RiderWorldHeight.missingWorldColumn(player,world,0,0),"actual F15 seat uses no-wait world column");
  check(support.radaraddon$support(world,player,box,true,null).isPresent(),"F15 support scope preserves loaded support");
  outer=FlightReadScope.enterSupport(player);check(columns.radaraddon$column(world,1,2,16,32)==EmptyBlockGetter.INSTANCE,"F15 missing collision column does not load");FlightReadScope.leaveSupport(outer);
  world.cache.full=new ChunkAccess();check(!RiderWorldHeight.missingWorldColumn(player,world,0,0),"F15 resident column preserved");world.cache.full=null;
  player.seat.pos.shipyard=false;check(!RiderWorldHeight.missingWorldColumn(player,world,0,0),"F15 ground seat preserved");player.seat.pos.shipyard=true;
  player.seat.type=new ResourceLocation("radaraddon","bread_hmg_seat");check(!RiderWorldHeight.isFlightSeat(player.seat),"unreviewed seat remains excluded");
  System.out.println("PASS "+checks+" production scope/hook-method checks");
 }
}
'''


def main():
    sources = ROOT / 'src/main/java/com/yourname/radaraddon'
    methods = {
        '__WEATHER__': ('MixinWeatherBiomeNoWait.java', 'private Holder<Biome> radaraddon$biome('),
        '__SUPPORT__': ('MixinEntityRiderNoSyncChunk.java', 'private Optional<BlockPos> radaraddon$support('),
        '__COLUMN__': ('MixinRiderWorldBlockCollisions.java', 'private BlockGetter radaraddon$column('),
    }
    harness = JAVA
    for marker, (filename, signature) in methods.items():
        harness = harness.replace(marker, java_block((sources / 'mixin' / filename).read_text(encoding='utf-8'), signature))
    harness = harness.replace('__MISSING__', java_block((sources / 'world/RiderWorldHeight.java').read_text(encoding='utf-8'), 'public static boolean missingWorldColumn('))
    harness = harness.replace('__SEAT__', java_block((sources / 'world/RiderWorldHeight.java').read_text(encoding='utf-8'), 'public static boolean isFlightSeat('))
    harness = adapt_harness(harness, sources)
    route = java_block((sources / 'mixin/MixinServerChunkCacheRiderNoWait.java').read_text(encoding='utf-8'), 'private void radaraddon$riderNoWait(')
    assert 'FlightReadScope.weather(' in route and 'radaraddon$peek(x, z, ChunkStatus.BIOMES)' in route
    with tempfile.TemporaryDirectory(prefix='flight-read-scopes-') as td:
        work = Path(td)
        out = compile_probe(work, [sources / 'world/FlightReadScope.java'], {'ReadScopesProbe': harness})
        print(run(['java', '-cp', str(out), 'ReadScopesProbe']).stdout.strip())
        relative = 'src/main/java/com/yourname/radaraddon/mixin/MixinEntityRiderNoSyncChunk.java'
        old = run(['git', '-C', str(ROOT), 'show', '750307567:' + relative]).stdout
        signature = methods['__SUPPORT__'][1]
        current_method = java_block((ROOT / relative).read_text(encoding='utf-8'), signature)
        before_harness = harness.replace(current_method, java_block(old, signature))
        before_out = compile_probe(work / 'before', [sources / 'world/FlightReadScope.java'], {'ReadScopesProbe': before_harness})
        before = run(['java', '-cp', str(before_out), 'ReadScopesProbe'], check=False)
        if before.returncode == 0 or 'support scope visible only for expected entity' not in before.stderr:
            raise AssertionError('old support method did not fail the in-height scope assertion: ' + before.stdout + before.stderr)
        print('PASS negative control: 750307567 support method fails in-height no-wait scope assertion')
    print('NOT_RUN Mixin transformation/refmap, Forge/VS integration and live performance; MC/VS/chunk readers are explicit fixtures.')


if __name__ == '__main__':
    main()
