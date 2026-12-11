#!/usr/bin/env python3
"""Inside-block residency: original Forge loop plus production hooks; explicit callback/world fixtures."""
from pathlib import Path
import hashlib,io,json,os,re,subprocess,tempfile,zipfile
import test_passenger_reads as passenger
from contact_adapter_probe import java_block
ROOT,SRC,PACK=passenger.ROOT,passenger.SRC,passenger.PACK
def run(args):
    # Java's Windows locale can differ from Python's UTF-8 mode; pin both sides.
    flags=['-J-Dfile.encoding=UTF-8','-J-Duser.language=en'] if args[0]=='javap' else ['-Dfile.encoding=UTF-8','-Duser.language=en']
    result=subprocess.run([args[0],*flags,*args[1:]],encoding='utf-8',capture_output=True)
    if result.returncode:raise RuntimeError(' '.join(args)+'\n'+result.stdout+result.stderr)
    return result
EXTRA=r'''
 static class Missing extends RuntimeException{}
 static class CrashReport{Throwable cause;static CrashReport forThrowable(Throwable t,String why){var r=new CrashReport();r.cause=t;return r;}CrashReportCategory addCategory(String s){return new CrashReportCategory();}}
 static class CrashReportCategory{static void populateBlockDetails(CrashReportCategory c,Level w,BlockPos p,BlockState s){w.events.add("report:"+p);}}
 static class ReportedException extends RuntimeException{CrashReport report;ReportedException(CrashReport r){super(r.cause);report=r;}}
 static class BlockState{BlockPos pos;BlockState(BlockPos p){pos=p.immutable();}void entityInside(Level w,BlockPos p,Entity e){w.events.add("inside:"+p);if(w.failure!=null)throw w.failure;}}
 static BlockPos from(Entity p){return BlockPos.containing(p.body.minX+1e-7,p.body.minY+1e-7,p.body.minZ+1e-7);}
 static BlockPos to(Entity p){return BlockPos.containing(p.body.maxX-1e-7,p.body.maxY-1e-7,p.body.maxZ-1e-7);}
 static boolean gate(Entity p,Level w,BlockPos a,BlockPos b){return p.radaraddon$insideNamed(w,a,b,args->{check(args.length==3&&args[0]==w&&args[1]==a&&args[2]==b,"original identity");return w.hasChunksAt(a,b);});}
 static void place(Entity p,double x,double y,double z){p.pos=BlockPos.containing(x,y,z);p.body=new AABB(x-.3,y,z-.3,x+.3,y+1.8,z+.3);}
 static void retained(Entity p,Level w,String why){int before=w.guards;check(gate(p,w,from(p),to(p))&&w.guards==before+1,why);}
 public static void main(String[] args)throws Exception{
  for(String[] type:new String[][]{{"create","seat"},{"radaraddon","seat_2"}}){
   var w=new ServerLevel();var p=player(w,type[0],type[1]);place(p,16,100,16);w.cache.full=new Object();w.cache.missing.add("1,1");
   try{p.checkInsideBlocksBefore();throw new AssertionError("old pending read absent");}catch(Missing expected){check(true,"real old loop gets through ticket guard then waits");}
   w.events.clear();p.checkInsideBlocks();check(w.events.isEmpty(),"mixed ready/pending body defers whole callback loop as original unloaded guard");
   check(!p.radaraddon$insideSrg(w,from(p),to(p),a->true),"SRG missing path");
   w.cache.missing.clear();
   for(double x:new double[]{-16,-.00000009,0,.00000011,15.9999999,16,16.0000001,31.99})for(double y:new double[]{-64,-.0000001,0,100.2})for(double z:new double[]{-16,0,15.9999999,16}){
    place(p,x,y,z);w.events.clear();p.checkInsideBlocksBefore();var old=new ArrayList<>(w.events);w.events.clear();p.checkInsideBlocks();check(old.equals(w.events)&&!old.isEmpty(),"FULL original loop read/callback ordering and exact epsilon corners");
   }
   place(p,16,100,16);RuntimeException failure=new RuntimeException("callback");w.failure=failure;
   for(boolean old:new boolean[]{true,false}){w.events.clear();try{if(old)p.checkInsideBlocksBefore();else p.checkInsideBlocks();throw new AssertionError();}catch(ReportedException e){check(e.getCause()==failure&&w.events.get(w.events.size()-1).startsWith("report:"),"callback exception retains original crash report wrapping");}}
   w.failure=null;w.loaded=false;int checksBefore=w.cache.calls;w.events.clear();p.checkInsideBlocks();check(w.cache.calls==checksBefore&&w.events.isEmpty(),"original false short circuits readiness and callbacks");w.loaded=true;
   w.cache.full=null;check(!gate(p,w,from(p),to(p)),"missing all columns");
   for(double edge:new double[]{-16,0,16})for(double epsilon:new double[]{-.00000011,-.00000009,0,.00000009,.00000011}){
    p.body=new AABB(edge+epsilon,100,edge+epsilon,edge+1+epsilon,102,edge+1+epsilon);p.pos=BlockPos.containing(edge,100,edge);
    check(!gate(p,w,from(p),to(p)),"pending exact epsilon corners accepted");
    retainedGate(p,w,from(p).below(),to(p),"pending lower epsilon corner off by one excluded");
    retainedGate(p,w,from(p),to(p).above(),"pending upper epsilon corner off by one excluded");
   }
   place(p,16,100,16);
   checksBefore=w.cache.calls;check(!p.radaraddon$insideNamed(w,from(p),to(p),a->false)&&w.cache.calls==checksBefore,"false custom callback once no lookup");
   try{p.radaraddon$insideNamed(w,from(p),to(p),a->{throw failure;});throw new AssertionError();}catch(RuntimeException e){check(e==failure,"original guard exception identity");}
   w.cache.full=new Object();check(!p.radaraddon$insideNamed(w,from(p),to(p),a->{w.cache.full=null;return true;}),"readiness observes original guard side effect");
   for(BlockPos a:new BlockPos[]{from(p).above(),from(p).east(),from(p).north()})retainedGate(p,w,a,to(p),"nonmatching from corner");
   for(BlockPos b:new BlockPos[]{to(p).below(),to(p).west(),to(p).south()})retainedGate(p,w,from(p),b,"nonmatching to corner");
   AABB saved=p.body;p.body=new AABB(-1,100,-1,48,102,48);retained(p,w,"large area original path");
   for(double bad:new double[]{Double.NaN,Double.POSITIVE_INFINITY,Double.NEGATIVE_INFINITY})for(int axis=0;axis<6;axis++){double[] v={15.7,100,15.7,16.3,101.8,16.3};v[axis]=bad;p.body=new AABB(v[0],v[1],v[2],v[3],v[4],v[5]);retained(p,w,"nonfinite body every endpoint");}p.body=saved;
   track(p,false);retained(p,w,"stationary without carry history");track(p,true);
   w.server.same=false;retained(p,w,"off server thread");w.server.same=true;
   Throwable[] err={null};Thread worker=new Thread(()->retained(p,w,"actual worker thread"));worker.setUncaughtExceptionHandler((t,e)->err[0]=e);worker.start();worker.join();check(err[0]==null,"worker assertions propagated");
   retained(p,new ServerLevel(),"different world");retained(p,new Level(),"client world");var proxy=new ServerLevel(){};p.world=proxy;retained(p,proxy,"nonreal server level");p.world=w;
   var fake=new FakePlayer();fake.world=w;fake.seat=p.seat;fake.pos=p.pos;fake.body=p.body;track(fake,true);retained(fake,w,"FakePlayer");var ordinary=new Entity();ordinary.world=w;ordinary.body=p.body;retained(ordinary,w,"nonplayer");
   var seat=p.seat;p.seat=null;retained(p,w,"dismounted");p.seat=seat;seat.type=new ResourceLocation("other","seat");retained(p,w,"unrecognized mount");seat.type=new ResourceLocation(type[0],type[1]);seat.pos=p.pos;retained(p,w,"seat in world");seat.pos=new BlockPos(30000000,100,0);
   VS2ReflectionHelper.official=true;retained(p,w,"official ship columns");VS2ReflectionHelper.official=false;place(p,30000000,100,0);retained(p,w,"player shipyard");place(p,16,100,16);
   w.debug=true;retained(p,w,"debug world");w.debug=false;VsAheadConfig.enabled=false;retained(p,w,"config off");VsAheadConfig.enabled=true;
   w.cache.calls=0;w.cache.full=new Object();retained(p,w,"all four columns ready");check(w.cache.calls==4,"bounded four readiness lookups");
  }
  System.out.println("PASS "+checks+" original inside-loop and production readiness checks; explicit world/callback fixtures");
 }
 static void retainedGate(Entity p,Level w,BlockPos a,BlockPos b,String why){check(gate(p,w,a,b),why);}
}
'''

def main():
    paths=[SRC/'world/FlightPassengerRead.java',SRC/'mixin/MixinEntityRiderMovementReads.java',SRC/'world/RiderWorldHeight.java',SRC/'world/RiderChunkGate.java']
    helper,hook,world,history=[p.read_text(encoding='utf-8') for p in paths]
    hashes={str(p):hashlib.sha256(p.read_bytes()).hexdigest() for p in paths}
    for jar in [PACK.parents[1]/'libraries/net/minecraftforge/forge/1.20.1-47.3.32/forge-1.20.1-47.3.32-client.jar',Path.home()/'.gradle/caches/forge_gradle/minecraft_user_repo/net/minecraftforge/forge/1.20.1-47.2.0/forge-1.20.1-47.2.0-srg.jar']:
        text=run(['javap','-p','-c','-classpath',str(jar),'net.minecraft.world.entity.Entity']).stdout
        body=re.split(r'\n  (?=\S)',text[text.index('protected void m_20101_();'):])[0]
        assert body.count('Level.m_46832_')==1 and body.count('Level.m_8055_')==1 and body.index('Level.m_46832_')<body.index('Level.m_8055_')
        caller=re.split(r'\n  (?=\S)',text[text.index('protected void m_146872_();'):])[0]
        assert caller.count('Method m_20101_:()V')==1
    assert hook.count('@Group(name = "radaraddonInsideReady", min = 1, max = 1)')==2
    assert json.loads((ROOT/'src/main/resources/mixins.radaraddon.json').read_text(encoding='utf-8'))['mixins'].count('MixinEntityRiderMovementReads')==1
    vs=run(['javap','-p','-c','-v','-classpath',str(PACK/'mods/valkyrienskies-120-2.3.0-beta.10.jar'),'org.valkyrienskies.mod.mixin.feature.entity_collision.MixinEntity']).stdout
    (ROOT/'build/inside-vs-bytecode.txt').write_text(vs,encoding='utf-8')
    redirect=re.split(r'\n  (?=\S)',vs[vs.index('  private void redirectSetVelocity(')+2:])[0]
    assert redirect.count('Method m_146872_:()V')==1 and redirect.index('Method m_146872_:()V')<redirect.index('CallbackInfo.cancel:()V')
    assert 'method=["move"]' in redirect and 'target="Lnet/minecraft/world/entity/Entity;setDeltaMovement(DDD)V"' in redirect and 'cancellable=true' in redirect
    print('PASS actual Forge47.2/47.3 inside guard uniquely precedes block read; actual VS movement callback path',flush=True)
    sourcejar=Path.home()/'.gradle/caches/forge_gradle/minecraft_user_repo/net/minecraftforge/forge/1.20.1-47.2.0_mapped_official_1.20.1/forge-1.20.1-47.2.0_mapped_official_1.20.1-sources.jar'
    with zipfile.ZipFile(sourcejar) as z:entity=z.read('net/minecraft/world/entity/Entity.java').decode()
    loop=java_block(entity,'protected void checkInsideBlocks()')
    code=passenger.JAVA[:passenger.JAVA.index(' static class CollisionHook')].replace('PassengerProbe','InsideProbe')
    start=code.index('  boolean rain(BlockPos pos)');end=code.index('  __RAIN_EXPRESSION__',start);code=code[:start]+code[end:]
    methods=loop.replace('checkInsideBlocks()','checkInsideBlocksBefore()')+loop.replace('this.level().hasChunksAt(blockpos, blockpos1)','gate(this,world,blockpos,blockpos1)')+'void onInsideBlock(BlockState s){world.events.add("on:"+s.pos);}'
    code=code.replace('__RAIN_EXPRESSION__',methods).replace('__RAIN_OLD__','')
    code=code.replace('  int columns,rainReads,wetReads;', '  boolean loaded=true;int guards;RuntimeException failure;List<String> events=new ArrayList<>();boolean hasChunksAt(BlockPos a,BlockPos b){guards++;return loaded;}BlockState getBlockState(BlockPos p){if(this instanceof ServerLevel s&&s.cache.getChunkNow(p.getX()>>4,p.getZ()>>4)==null)throw new Missing();events.add("read:"+p);return new BlockState(p);}\n  int columns,rainReads,wetReads;')
    code=code.replace('Object full;Object getChunkNow(int x,int z){return full;}','Object full;int calls;Set<String> missing=new HashSet<>();Object getChunkNow(int x,int z){calls++;return missing.contains(x+","+z)?null:full;}')
    code=code.replace('boolean isSameThread(){return same;}','Thread owner=Thread.currentThread();boolean isSameThread(){return same&&owner==Thread.currentThread();}')
    code=code.replace('__RAIN__','\n'.join(java_block(hook,s) for s in ['private boolean radaraddon$insideSrg(','private boolean radaraddon$insideNamed(','private boolean radaraddon$insideReady(']).replace('private ',''))
    code=code.replace('__HELPER__','\n'.join(java_block(helper,s) for s in ['public static boolean bodyQuery(','private static boolean finite(','public static boolean missingInsideArea(','private static boolean missing(']))
    code=code.replace('__WORLD__','\n'.join(java_block(world,s) for s in ['public static boolean isFlightSeat(','public static boolean missingWorldColumn(']))
    code=code.replace('__HISTORY__',java_block(history,'private static boolean gateOn(')+java_block(history,'private static byte carried(')+java_block(history,'public static boolean movingSeat(').replace(' movingSeat(',' actualMoving('))
    code+=java_block(passenger.JAVA,'static ServerPlayer player(')+java_block(passenger.JAVA,'static RiderTrack track(')+EXTRA
    cp=(ROOT/'build/ammo-height-review/classpath.txt').read_text(encoding='utf-8').strip()
    with tempfile.TemporaryDirectory(prefix='inside-review-') as td:
        work=Path(td);file=work/'InsideProbe.java';file.write_text(code,encoding='utf-8');out=work/'classes';out.mkdir()
        run(['java','-m','jdk.compiler/com.sun.tools.javac.Main','-proc:none','-encoding','UTF-8','-cp',cp,'-d',str(out),str(file)])
        print(run(['java','-ea','-Xverify:all','-cp',str(out)+os.pathsep+cp,'InsideProbe']).stdout.strip())
        with zipfile.ZipFile(ROOT/'libs/embeddium-0.3.31+mc1.20.1.jar') as z:
            with zipfile.ZipFile(io.BytesIO(z.read('META-INF/jarjar/mixinextras-forge-0.3.5.jar'))) as nested:extras=nested.read('META-INF/jars/MixinExtras-0.3.5.jar')
        jar=work/'extras.jar';jar.write_bytes(extras)
        run(['java','-m','jdk.compiler/com.sun.tools.javac.Main','-proc:none','-encoding','UTF-8','-cp',str(jar)+os.pathsep+cp,'-d',str(out),*map(str,paths[:2])])
        print('PASS complete production helper/movement classes compile with actual MC and MixinExtras0.3.5')
    assert hashes=={str(p):hashlib.sha256(p.read_bytes()).hexdigest() for p in paths}

if __name__=='__main__':main()
