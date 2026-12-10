#!/usr/bin/env python3
"""Actual passenger/bubble methods and vanilla OR expressions; explicit world/VS fixtures."""
from pathlib import Path
import hashlib, io, json, os, re, tempfile, zipfile
import test_passenger_reads as passenger
from contact_adapter_probe import java_block
from track_probe import run
ROOT, SRC, PACK = passenger.ROOT, passenger.SRC, passenger.PACK

TESTS = r'''
 static Class<?> externalWrapper(String jar)throws Exception{
  String owner="io/github/xiewuzhiying/vs_addition/forge/mixin/valkyrienskies/water/MixinEntity";
  org.objectweb.asm.tree.ClassNode original=new org.objectweb.asm.tree.ClassNode();
  try(var zip=new java.util.zip.ZipFile(jar)){new org.objectweb.asm.ClassReader(zip.getInputStream(zip.getEntry(owner+".class"))).accept(original,0);}
  var method=original.methods.stream().filter(m->m.name.equals("onIsInBubbleColumn")).findFirst().orElseThrow();
  check(method.desc.equals("(Lcom/llamalad7/mixinextras/injector/wrapoperation/Operation;)Z"),"actual external wrapper descriptor");
  int fields=0,calls=0;for(var insn:method.instructions){if(insn instanceof org.objectweb.asm.tree.FieldInsnNode field){check(field.name.equals("isTouchFakeAirPocket")&&field.owner.equals(owner),"only actual air-pocket field");field.owner="ExternalBubbleWrapper";fields++;}if(insn instanceof org.objectweb.asm.tree.MethodInsnNode call){check(call.owner.equals("com/llamalad7/mixinextras/injector/wrapoperation/Operation")||call.owner.equals("java/lang/Boolean"),"actual wrapper original-call/unboxing only");calls++;}}
  check(fields==1&&calls==2,"actual wrapper bytecode fingerprint");method.access=org.objectweb.asm.Opcodes.ACC_PUBLIC;method.visibleAnnotations=null;method.invisibleAnnotations=null;
  var writer=new org.objectweb.asm.ClassWriter(org.objectweb.asm.ClassWriter.COMPUTE_FRAMES|org.objectweb.asm.ClassWriter.COMPUTE_MAXS);writer.visit(61,org.objectweb.asm.Opcodes.ACC_PUBLIC,"ExternalBubbleWrapper",null,"java/lang/Object",null);writer.visitField(org.objectweb.asm.Opcodes.ACC_PUBLIC,"isTouchFakeAirPocket","Z",null,null).visitEnd();
  var ctor=writer.visitMethod(org.objectweb.asm.Opcodes.ACC_PUBLIC,"<init>","()V",null,null);ctor.visitCode();ctor.visitVarInsn(org.objectweb.asm.Opcodes.ALOAD,0);ctor.visitMethodInsn(org.objectweb.asm.Opcodes.INVOKESPECIAL,"java/lang/Object","<init>","()V",false);ctor.visitInsn(org.objectweb.asm.Opcodes.RETURN);ctor.visitMaxs(0,0);ctor.visitEnd();method.accept(writer);writer.visitEnd();byte[] bytes=writer.toByteArray();
  return new ClassLoader(BubbleProbe.class.getClassLoader()){Class<?> load(){return defineClass("ExternalBubbleWrapper",bytes,0,bytes.length);}}.load();
 }
 static void retained(Entity p,Level w,BlockPos pos,String why){int n=w.reads;BlockState state=p.radaraddon$bubbleNamed(w,pos,a->{check(a.length==2&&a[0]==w&&a[1]==pos,"same receiver and position exactly");return ((Level)a[0]).getBlockState((BlockPos)a[1]);});check(state==w.state&&w.reads==n+1,why);}
 public static void main(String[] args)throws Exception{
  net.minecraft.SharedConstants.tryDetectVersion();net.minecraft.server.Bootstrap.bootStrap();
  for(var block:net.minecraft.core.registries.BuiltInRegistries.BLOCK)for(var state:block.getStateDefinition().getPossibleStates())state.initCache();
  Class<?> wrapper=externalWrapper(args[0]);Object shell=wrapper.getConstructor().newInstance();var wrap=wrapper.getMethod("onIsInBubbleColumn",com.llamalad7.mixinextras.injector.wrapoperation.Operation.class);var pocket=wrapper.getField("isTouchFakeAirPocket");
  for(String[] type:new String[][]{{"create","seat"},{"radaraddon","seat_2"}}){
   var w=new ServerLevel();var p=player(w,type[0],type[1]);w.state=Blocks.BUBBLE_COLUMN.defaultBlockState();
   check(p.isInBubbleColumnBefore()&&w.reads==1,"old real method invokes blocking terrain getter");int n=w.reads;
   check(!p.isInBubbleColumn()&&w.reads==n,"pending FULL column skips original read");
   check(p.radaraddon$bubbleSrg(w,p.pos,a->{throw new AssertionError("SRG must skip pending");})==Blocks.AIR.defaultBlockState(),"SRG bridge same result");
   int[] outerCalls={0};com.llamalad7.mixinextras.injector.wrapoperation.Operation<Boolean> body=a->{outerCalls[0]++;check(a.length==0,"actual outer wrapper retains zero-arg original method");return p.isInBubbleColumn();};
   pocket.setBoolean(shell,true);check(!(Boolean)wrap.invoke(shell,body)&&outerCalls[0]==0,"actual VS Addition air-pocket short circuit never calls inner body");pocket.setBoolean(shell,false);check(!(Boolean)wrap.invoke(shell,body)&&outerCalls[0]==1,"actual outer wrapper pending body false");w.cache.full=new Object();check((Boolean)wrap.invoke(shell,body)&&outerCalls[0]==2,"actual outer wrapper FULL bubble true");w.state=Blocks.WATER.defaultBlockState();check(!(Boolean)wrap.invoke(shell,body)&&outerCalls[0]==3,"actual outer wrapper FULL water false");w.cache.full=null;
   for(var block:new net.minecraft.world.level.block.Block[]{Blocks.BUBBLE_COLUMN,Blocks.WATER,Blocks.AIR,Blocks.STONE}){w.state=block.defaultBlockState();w.cache.full=new Object();n=w.reads;check(p.isInBubbleColumn()==p.isInBubbleColumnBefore()&&w.reads==n+2,"FULL preserves actual block predicate "+block);retained(p,w,p.pos,"FULL returns original exact state");}w.cache.full=null;w.state=Blocks.BUBBLE_COLUMN.defaultBlockState();
   p.water=true;n=w.reads;int rains=w.rainReads;check(p.isInWaterRainOrBubble()&&w.reads==n&&w.rainReads==rains,"original water OR avoids both later readers");check(p.isInWaterOrBubble()&&w.reads==n,"water/bubble original OR avoids bubble");p.water=false;p.rain=true;check(p.isInWaterRainOrBubble()&&w.reads==n,"rain OR avoids bubble");p.rain=false;check(!p.isInWaterRainOrBubble()&&w.reads==n,"false water/rain reaches scoped bubble without world read");
   for(BlockPos q:new BlockPos[]{p.pos.above(),p.pos.below(),p.pos.east(),p.pos.west(),p.pos.north(),p.pos.south(),new BlockPos(30000000,100,0)})retained(p,w,q,"non-exact/shipyard transformed cell original");
   var r=track(p,false);retained(p,w,p.pos,"stationary expired original");r.own=System.nanoTime()-10000000000L;r.ownTick=RiderChunkGate.tick-1;check(!p.isInBubbleColumn(),"OWN tick linger survives long wall stall");r.ownTick=RiderChunkGate.tick-31;r.gate=System.nanoTime();check(!p.isInBubbleColumn(),"FAST wall linger");r.gate=System.nanoTime()-10000000000L;r.gateTick=RiderChunkGate.tick-1;check(!p.isInBubbleColumn(),"FAST tick linger");r.gateTick=RiderChunkGate.tick-31;retained(p,w,p.pos,"fully expired history original");track(p,true);
   int history=RiderChunkGate.history;w.server.same=false;retained(p,w,p.pos,"off server thread original");check(history==RiderChunkGate.history,"thread guard before history access");w.server.same=true;
   Throwable[] failures={null};Thread worker=new Thread(()->retained(p,w,p.pos,"real second thread original"));worker.setUncaughtExceptionHandler((t,e)->failures[0]=e);worker.start();worker.join();check(failures[0]==null,"second-thread assertions propagated");
   var originalWorld=p.world;p.world=new ServerLevel();retained(p,w,p.pos,"different world original");p.world=originalWorld;
   var proxy=new ServerLevel(){};p.world=proxy;proxy.state=w.state;retained(p,proxy,p.pos,"non-real server level original");p.world=w;
   var client=new Level();client.state=w.state;retained(p,client,p.pos,"client/nonserver level original");
   w.debug=true;retained(p,w,p.pos,"debug world original");w.debug=false;VsAheadConfig.enabled=false;retained(p,w,p.pos,"config disabled original");VsAheadConfig.enabled=true;
   Entity seat=p.seat;p.seat=null;retained(p,w,p.pos,"walking/dismounted original");p.seat=seat;p.seat.type=new ResourceLocation("other","seat");retained(p,w,p.pos,"unknown seat original");p.seat.type=new ResourceLocation(type[0],type[1]);
   p.seat.pos=new BlockPos(0,100,0);retained(p,w,p.pos,"seat in world coordinates original");p.seat.pos=new BlockPos(30000000,100,0);p.pos=new BlockPos(30000000,100,0);retained(p,w,p.pos,"player in shipyard original");p.pos=new BlockPos(0,100,0);VS2ReflectionHelper.official=true;retained(p,w,p.pos,"official shipyard column original");VS2ReflectionHelper.official=false;
   var fake=new FakePlayer();fake.world=w;fake.seat=p.seat;track(fake,true);retained(fake,w,fake.pos,"FakePlayer original");var entity=new Entity();entity.world=w;retained(entity,w,entity.pos,"ordinary entity original");
   p.pos=new BlockPos(-17,-1,-33);check(!p.isInBubbleColumn(),"exact negative feet coordinates");retained(p,w,new BlockPos(-16,-1,-33),"negative boundary adjacent cell original");
   w.cache.full=new Object();try{p.radaraddon$bubbleNamed(w,p.pos,a->{throw new IllegalStateException("sentinel");});throw new AssertionError("exception swallowed");}catch(IllegalStateException ex){check(ex.getMessage().equals("sentinel"),"original exception propagated");}
  }
  System.out.println("PASS "+checks+" production bubble/helper/history checks, real vanilla OR and real block predicates; explicit Level/VS fixtures");
 }
}
'''

def main():
    paths=[SRC/'world/FlightPassengerRead.java',SRC/'mixin/MixinEntityRiderBubbleNoWait.java',SRC/'world/RiderWorldHeight.java',SRC/'world/RiderChunkGate.java']
    helper,bubble,world,history=[p.read_text(encoding='utf-8') for p in paths]
    hashes={str(p):hashlib.sha256(p.read_bytes()).hexdigest() for p in paths}
    for jar in [PACK.parents[1]/'libraries/net/minecraftforge/forge/1.20.1-47.3.32/forge-1.20.1-47.3.32-client.jar',Path.home()/'.gradle/caches/forge_gradle/minecraft_user_repo/net/minecraftforge/forge/1.20.1-47.2.0/forge-1.20.1-47.2.0-srg.jar']:
        text=run(['javap','-p','-c','-classpath',str(jar),'net.minecraft.world.entity.Entity']).stdout
        method=re.split(r'\n  (?=\S)',text[text.index('private boolean m_20305_();'):])[0]
        assert method.count('Level.m_8055_')==1 and 'BlockState.m_60713_' in method
    assert bubble.count('@Group(name = "radaraddonPassengerBubble", min = 1, max = 1)')==2
    assert json.loads((ROOT/'src/main/resources/mixins.radaraddon.json').read_text(encoding='utf-8'))['mixins'].count('MixinEntityRiderBubbleNoWait')==1
    print('PASS actual Forge47.2/47.3 unique bubble block read, named/SRG group and registration',flush=True)
    sourcejar=Path.home()/'.gradle/caches/forge_gradle/minecraft_user_repo/net/minecraftforge/forge/1.20.1-47.2.0_mapped_official_1.20.1/forge-1.20.1-47.2.0_mapped_official_1.20.1-sources.jar'
    with zipfile.ZipFile(sourcejar) as z:entity=z.read('net/minecraft/world/entity/Entity.java').decode()
    expression=java_block(entity,'private boolean isInBubbleColumn()')
    code=passenger.JAVA[:passenger.JAVA.index(' static class CollisionHook')].replace('PassengerProbe','BubbleProbe')
    code=code.replace('import java.util.*;','import java.util.*;import net.minecraft.world.level.block.Blocks;import net.minecraft.world.level.block.state.BlockState;')
    start=code.index('  boolean rain(BlockPos pos)');end=code.index('  __RAIN_EXPRESSION__',start)
    code=code[:start]+'''  boolean water,rain;boolean isInWater(){return water;}boolean isInRain(){world.rainReads++;return rain;}
  BlockState bubble(BlockPos pos){return radaraddon$bubbleNamed(world,pos,a->{check(a.length==2&&a[0]==world&&a[1]==pos,"same original operands");return ((Level)a[0]).getBlockState((BlockPos)a[1]);});}
'''+code[end:]
    code=code.replace('  int columns,rainReads,wetReads;', '  int reads;BlockState state;BlockState getBlockState(BlockPos p){reads++;return state;}\n  int columns,rainReads,wetReads;')
    code=code.replace('boolean isSameThread(){return same;}','Thread owner=Thread.currentThread();boolean isSameThread(){return same&&owner==Thread.currentThread();}')
    code=code.replace('__RAIN_EXPRESSION__',expression.replace('private ','').replace('this.level().getBlockState(', 'this.bubble('))
    code=code.replace('__RAIN_OLD__',expression.replace('isInBubbleColumn()','isInBubbleColumnBefore()').replace('private ','')+java_block(entity,'public boolean isInWaterRainOrBubble()')+java_block(entity,'public boolean isInWaterOrBubble()'))
    code=code.replace('__RAIN__','\n'.join(java_block(bubble,s) for s in ['private BlockState radaraddon$bubbleSrg(','private BlockState radaraddon$bubbleNamed(','private BlockState radaraddon$bubble(']).replace('private ',''))
    code=code.replace('__HELPER__','\n'.join(java_block(helper,s) for s in ['public static boolean missingFeetCell(','private static boolean missing(']))
    code=code.replace('__WORLD__','\n'.join(java_block(world,s) for s in ['public static boolean isFlightSeat(','public static boolean missingWorldColumn(']))
    code=code.replace('__HISTORY__',java_block(history,'private static boolean gateOn(')+java_block(history,'private static byte carried(')+java_block(history,'public static boolean movingSeat(').replace(' movingSeat(',' actualMoving('))
    code+=java_block(passenger.JAVA,'static ServerPlayer player(')+java_block(passenger.JAVA,'static RiderTrack track(')+TESTS
    cp=(ROOT/'build/ammo-height-review/classpath.txt').read_text(encoding='utf-8').strip()
    with tempfile.TemporaryDirectory(prefix='bubble-review-') as td:
        work=Path(td);file=work/'BubbleProbe.java';file.write_text(code,encoding='utf-8');out=work/'classes';out.mkdir()
        run(['java','-m','jdk.compiler/com.sun.tools.javac.Main','-proc:none','-encoding','UTF-8','-cp',cp,'-d',str(out),str(file)])
        print(run(['java','-ea','-Xverify:all','-cp',str(out)+os.pathsep+cp,'BubbleProbe',str(PACK/'mods/vs_addition_continue-1.20.1-forge-0.0.10.4+20260209030955.jar')]).stdout.strip())
        with zipfile.ZipFile(ROOT/'libs/embeddium-0.3.31+mc1.20.1.jar') as z:
            with zipfile.ZipFile(io.BytesIO(z.read('META-INF/jarjar/mixinextras-forge-0.3.5.jar'))) as nested:extras=nested.read('META-INF/jars/MixinExtras-0.3.5.jar')
        jar=work/'extras.jar';jar.write_bytes(extras)
        run(['java','-m','jdk.compiler/com.sun.tools.javac.Main','-proc:none','-encoding','UTF-8','-cp',str(jar)+os.pathsep+cp,'-d',str(out),*map(str,paths[:2])])
        print('PASS complete production helper/bubble classes compile against actual MC + MixinExtras0.3.5')
    assert hashes=={str(p):hashlib.sha256(p.read_bytes()).hexdigest() for p in paths}

if __name__=='__main__':main()
