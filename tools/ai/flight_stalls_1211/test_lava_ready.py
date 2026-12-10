#!/usr/bin/env python3
"""Complete Forge lava ignition methods + production hooks; explicit world/block/event fixtures."""
from pathlib import Path
import hashlib, io, json, os, re, tempfile, zipfile
import test_passenger_reads as passenger
from contact_adapter_probe import java_block
from track_probe import run
ROOT,SRC,PACK=passenger.ROOT,passenger.SRC,passenger.PACK
JAVA=r'''
import java.util.*;import net.minecraft.core.BlockPos;import net.minecraft.core.Direction;import net.minecraft.util.RandomSource;
public class LavaReadyProbe {
 static int checks;static void check(boolean b,String why){checks++;if(!b)throw new AssertionError(why);}interface Operation<T>{T call(Object...args);}
 static long key(int x,int z){return ((long)x<<32)|(z&0xffffffffL);}
 static class Missing extends RuntimeException{}
 static class BlockState{String name;boolean air,solid,flammable;BlockState(String n,boolean a,boolean s,boolean f){name=n;air=a;solid=s;flammable=f;}boolean isAir(){return air;}boolean blocksMotion(){return solid;}boolean ignitedByLava(){return flammable;}boolean isFlammable(LevelReader l,BlockPos p,Direction d){l.trace.add("flammable "+p+" "+d);return flammable;}}
 static class Block{BlockState state;Block(BlockState s){state=s;}BlockState defaultBlockState(){return state;}}
 static final BlockState AIR=new BlockState("air",true,false,false),STONE=new BlockState("stone",false,true,false),WOOD=new BlockState("wood",false,true,true),FIRE=new BlockState("fire",false,false,false),MODDED=new BlockState("event-replacement",false,false,false);
 static class Blocks{static final Block FIRE=new Block(LavaReadyProbe.FIRE);}static class FluidState{}
 static class GameRules{static final Object RULE_DOFIRETICK=new Object();boolean enabled=true;boolean getBoolean(Object key){return enabled;}}
 static class Cache{int reads;Set<Long> missing=new HashSet<>();Object getChunkNow(int x,int z){reads++;return missing.contains(key(x,z))?null:this;}}
 static class LevelReader{Cache cache=new Cache();boolean ticket=true,throwMissing=true,pattern;int originalCalls;Map<BlockPos,BlockState> blocks=new HashMap<>();List<String> trace=new ArrayList<>();int getMinBuildHeight(){return -64;}int getMaxBuildHeight(){return 320;}
  boolean hasChunkAt(BlockPos p){originalCalls++;trace.add("has "+p);return ticket;}BlockState getBlockState(BlockPos p){trace.add("get "+p);if(p.getY()<getMinBuildHeight()||p.getY()>=getMaxBuildHeight())return AIR;if(throwMissing&&cache.missing.contains(key(p.getX()>>4,p.getZ()>>4)))throw new Missing();return blocks.getOrDefault(p,pattern?(Math.floorMod(p.getX()*31+p.getY()*7+p.getZ()*17,9)<3?WOOD:Math.floorMod(p.getX()+p.getZ(),11)==0?STONE:AIR):AIR);}}
 static class Level extends LevelReader{GameRules rules=new GameRules();List<String> events=new ArrayList<>(),writes=new ArrayList<>();boolean replaceEvent;GameRules getGameRules(){return rules;}boolean isLoaded(BlockPos p){originalCalls++;trace.add("loaded "+p);return ticket;}boolean isEmptyBlock(BlockPos p){return getBlockState(p).isAir();}void setBlockAndUpdate(BlockPos p,BlockState s){writes.add(p+"="+s.name);blocks.put(p,s);}}
 static class Server{Thread owner=Thread.currentThread();boolean isSameThread(){return Thread.currentThread()==owner;}}
 static class ServerLevel extends Level{Server server=new Server();Server getServer(){return server;}Cache getChunkSource(){return cache;}}
 static class ForgeEventFactory{static BlockState fireFluidPlaceBlockEvent(Level l,BlockPos target,BlockPos source,BlockState state){l.events.add(target+"<-"+source+"="+state.name);return l.replaceEvent?MODDED:state;}}
 static class Hook{__HOOK__boolean loaded(Level l,BlockPos p){return radaraddon$loadedNamed(l,p,a->{check(a.length==2&&a[0]==l&&a[1]==p,"loaded receiver/position identity");return l.isLoaded(p);});}boolean neighbour(LevelReader l,BlockPos p){return radaraddon$neighbourNamed(l,p,a->{check(a.length==2&&a[0]==l&&a[1]==p,"neighbour receiver/position identity");return l.hasChunkAt(p);});}}
 static class Before extends Hook{__BEFORE__}
 static class After extends Hook{__AFTER__}
 static RandomSource rng(long seed,List<String> trace,int...script){RandomSource original=RandomSource.create(seed);int[] cursor={0};return (RandomSource)java.lang.reflect.Proxy.newProxyInstance(LavaReadyProbe.class.getClassLoader(),new Class<?>[]{RandomSource.class},(o,m,args)->{if(m.getName().equals("nextInt")&&args.length==1){int b=(Integer)args[0];int v=script.length>0?script[cursor[0]++]:original.nextInt(b);check(v>=0&&v<b,"valid fixture RNG");trace.add(b+"="+v);return v;}return m.invoke(original,args);});}
 static void tick(Object algorithm,Level l,BlockPos p,RandomSource random){if(algorithm instanceof Before a)a.randomTick(l,p,new FluidState(),random);else ((After)algorithm).randomTick(l,p,new FluidState(),random);}
 public static void main(String[] args)throws Exception{
  Before old=new Before();After fixed=new After();Hook hook=new Hook();
  for(boolean replace:new boolean[]{false,true})for(int seed=0;seed<100;seed++){
   ServerLevel a=new ServerLevel(),b=new ServerLevel();a.pattern=b.pattern=true;a.replaceEvent=b.replaceEvent=replace;var ra=new ArrayList<String>();var rb=new ArrayList<String>();var pos=new BlockPos(seed%5==0?30000015:seed%2==0?15:-17,64,seed%3==0?-1:15);
   old.randomTick(a,pos,new FluidState(),rng(seed,ra));fixed.randomTick(b,pos,new FluidState(),rng(seed,rb));check(ra.equals(rb),"FULL RNG calls/values unchanged");check(a.trace.equals(b.trace),"FULL complete algorithm read/callback order unchanged");check(a.events.equals(b.events)&&a.writes.equals(b.writes),"FULL Forge event arguments/placement unchanged");
  }
  // Force each randomTick branch and a neighbour-only cross-column miss.
  for(int branch:new int[]{0,1,2}){var w=new ServerLevel();var origin=new BlockPos(15,64,0);w.cache.missing.add(key(1,0));int[] script=branch==0?new int[]{0,2,1}:new int[]{branch,2,1};try{old.randomTick(w,origin,new FluidState(),rng(1,new ArrayList<>(),script));throw new AssertionError("old pending guard counterexample missing");}catch(Missing expected){check(true,"old ticket-only guard reaches pending world read");}w.trace.clear();var random=new ArrayList<String>();fixed.randomTick(w,origin,new FluidState(),rng(1,random,script));check(w.trace.size()==1&&w.trace.get(0).startsWith("loaded "),"pending target never reaches getBlockState");check(random.size()==3,"pending target preserves random draws before original guard");check(w.events.isEmpty()&&w.writes.isEmpty(),"pending target no ignition/event");}
  {var w=new ServerLevel();var origin=new BlockPos(15,64,0);w.cache.missing.add(key(1,0));try{old.randomTick(w,origin,new FluidState(),rng(1,new ArrayList<>(),1,1,1));throw new AssertionError("old neighbour counterexample missing");}catch(Missing expected){check(true,"old adjacent flammability reads unready column");}w.trace.clear();fixed.randomTick(w,origin,new FluidState(),rng(1,new ArrayList<>(),1,1,1));check(w.trace.stream().noneMatch(s->s.startsWith("get BlockPos{x=16,")),"new adjacent guard never invokes missing getter");check(w.writes.isEmpty(),"missing neighbour alone does not ignite");}
  for(int branch:new int[]{0,1})for(boolean replace:new boolean[]{false,true}){var w=new ServerLevel();var origin=new BlockPos(-17,64,-1);w.blocks.put(origin,WOOD);w.replaceEvent=replace;int[] script=branch==0?new int[]{0,1,1,1,1,1,1}:new int[]{1,1,1};fixed.randomTick(w,origin,new FluidState(),rng(0,new ArrayList<>(),script));check(w.events.size()==1&&w.writes.size()==1,"ready flammable block ignites exactly once");check(w.writes.get(0).endsWith("="+(replace?MODDED.name:FIRE.name)),"Forge event replacement honored");check(w.events.get(0).equals(origin.above()+"<-"+origin+"=fire"),"Forge target/source/state preserved");}
  var w=new ServerLevel();var p=new BlockPos(-17,64,-1);w.cache.missing.add(key(-2,-1));int before=w.cache.reads;check(!hook.radaraddon$loadedNamed(w,p,a->false)&&w.cache.reads==before,"original false no FULL lookup");check(!hook.radaraddon$neighbourNamed(w,p,a->false)&&w.cache.reads==before,"hasChunk false no FULL lookup");check(!hook.radaraddon$loadedSrg(w,p,a->true)&&!hook.radaraddon$neighbourSrg(w,p,a->true),"SRG pending branches identical");
  check(hook.radaraddon$loadedNamed(w,p,a->{w.cache.missing.clear();return true;}),"external original side-effect makes column ready before check");check(!hook.radaraddon$neighbourNamed(w,p,a->{w.cache.missing.add(key(-2,-1));return true;}),"external original side-effect unloads before check");
  for(Level special:new Level[]{new Level(),new ServerLevel(){}}){check(hook.radaraddon$loadedNamed(special,p,a->true)&&special.cache.reads==0,"client/fake level retains original true");check(!hook.radaraddon$loadedNamed(special,p,a->false)&&special.cache.reads==0,"client/fake original false unchanged");}
  var nonWorld=new LevelReader();check(hook.radaraddon$neighbourNamed(nonWorld,p,a->true)&&nonWorld.cache.reads==0,"non-Level neighbour reader unchanged");
  for(int y:new int[]{-65,-64,319,320}){var l=new ServerLevel();l.cache.missing.add(key(-2,-1));var pos=new BlockPos(-17,y,-1);check(!fixed.isFlammable(l,pos)&&!fixed.isFlammable(l,pos,Direction.UP),"both flammability overloads guard pending or retain outside-height air");check(l.cache.reads==(y>=-64&&y<320?2:0),"original outside-height short circuit unchanged");}
  before=w.cache.reads;Throwable[] errors={null};Thread worker=new Thread(()->check(hook.radaraddon$loadedNamed(w,p,a->true),"offthread true unchanged"));worker.setUncaughtExceptionHandler((t,e)->errors[0]=e);worker.start();worker.join();check(errors[0]==null&&w.cache.reads==before,"offthread no residency access");
  RuntimeException failure=new RuntimeException();try{hook.radaraddon$loadedNamed(w,p,a->{throw failure;});throw new AssertionError("swallowed");}catch(RuntimeException e){check(e==failure,"original exception unchanged");}
  for(int x:new int[]{Integer.MIN_VALUE,-33,-17,-16,-1,0,15,16,31,Integer.MAX_VALUE})for(int z:new int[]{Integer.MIN_VALUE,-17,-1,0,15,16,Integer.MAX_VALUE}){var l=new ServerLevel();var pos=new BlockPos(x,64,z);l.cache.missing.add(key(x>>4,z>>4));check(!hook.radaraddon$loadedNamed(l,pos,a->true),"signed/int-limit column exact");l.cache.missing.clear();check(hook.radaraddon$loadedNamed(l,pos,a->true),"ready signed/int-limit column");}
  {var l=new ServerLevel();l.rules.enabled=false;var random=new ArrayList<String>();fixed.randomTick(l,p,new FluidState(),rng(1,random));check(random.isEmpty()&&l.trace.isEmpty()&&l.cache.reads==0,"disabled fire tick unchanged");}
  System.out.println("PASS "+checks+" production lava hooks/full Forge ignition algorithms; explicit world/block/event fixtures");
 }
}
'''

def main():
    product=SRC/'mixin/MixinLavaReadyCells.java';source=product.read_text(encoding='utf-8');before_hash=hashlib.sha256(product.read_bytes()).hexdigest()
    for jar in [PACK.parents[1]/'libraries/net/minecraftforge/forge/1.20.1-47.3.32/forge-1.20.1-47.3.32-client.jar',Path.home()/'.gradle/caches/forge_gradle/minecraft_user_repo/net/minecraftforge/forge/1.20.1-47.2.0/forge-1.20.1-47.2.0-srg.jar']:
        text=run(['javap','-p','-c','-classpath',str(jar),'net.minecraft.world.level.material.LavaFluid']).stdout
        method=re.split(r'\n  (?=\S)',text[text.index('public void m_213812_('):])[0]
        assert method.count('Level.m_46749_')==2 and method.count('ForgeEventFactory.fireFluidPlaceBlockEvent')==2
        assert text.count('LevelReader.m_46805_')==2
    assert source.count('min = 2, max = 2')==4
    assert json.loads((ROOT/'src/main/resources/mixins.radaraddon.json').read_text(encoding='utf-8'))['mixins'].count('MixinLavaReadyCells')==1
    print('PASS actual Forge47.2/47.3 two loaded guards + two neighbour guards and event call sites',flush=True)
    vs=run(['javap','-p','-c','-v','-classpath',str(PACK/'mods/valkyrienskies-120-2.3.0-beta.10.jar'),'org.valkyrienskies.mod.mixin.feature.fire_between_ship_and_world.LavaFluidMixin']).stdout
    assert 'value="TAIL"' in vs and 'transformToNearbyShipsAndWorld' in vs and 'Method m_213812_:' in vs
    assert 'Level.m_46749_' not in vs and 'LevelReader.m_46805_' not in vs
    print('PASS actual VS only adds TAIL ship/world recursion; no target guard replacement',flush=True)
    sourcejar=Path.home()/'.gradle/caches/forge_gradle/minecraft_user_repo/net/minecraftforge/forge/1.20.1-47.2.0_mapped_official_1.20.1/forge-1.20.1-47.2.0_mapped_official_1.20.1-sources.jar'
    with zipfile.ZipFile(sourcejar) as z:lava=z.read('net/minecraft/world/level/material/LavaFluid.java').decode()
    methods='\n'.join(java_block(lava,s) for s in ['public void randomTick(','private boolean hasFlammableNeighbours(','private boolean isFlammable(LevelReader p_76246_','private boolean isFlammable(LevelReader level,'])
    methods=methods.replace('net.minecraftforge.event.ForgeEventFactory','ForgeEventFactory')
    after=methods.replace('p_230572_.isLoaded(blockpos)','this.loaded(p_230572_, blockpos)').replace('p_230572_.isLoaded(blockpos1)','this.loaded(p_230572_, blockpos1)').replace('p_76246_.hasChunkAt(p_76247_)','this.neighbour(p_76246_, p_76247_)').replace('level.hasChunkAt(pos)','this.neighbour(level, pos)')
    assert after!=methods
    hook='\n'.join(java_block(source,s) for s in ['private boolean radaraddon$loadedSrg(','private boolean radaraddon$loadedNamed(','private boolean radaraddon$neighbourSrg(','private boolean radaraddon$neighbourNamed(','private static boolean radaraddon$ready('])
    code=JAVA.replace('__HOOK__',hook.replace('private ','')).replace('__BEFORE__',methods).replace('__AFTER__',after)
    cp=(ROOT/'build/ammo-height-review/classpath.txt').read_text(encoding='utf-8').strip()
    with tempfile.TemporaryDirectory(prefix='lava-review-') as td:
        work=Path(td);file=work/'LavaReadyProbe.java';file.write_text(code,encoding='utf-8');out=work/'classes';out.mkdir()
        run(['java','-m','jdk.compiler/com.sun.tools.javac.Main','-proc:none','-encoding','UTF-8','-cp',cp,'-d',str(out),str(file)])
        print(run(['java','-ea','-Xverify:all','-cp',str(out)+os.pathsep+cp,'LavaReadyProbe']).stdout.strip())
        with zipfile.ZipFile(ROOT/'libs/embeddium-0.3.31+mc1.20.1.jar') as z:
            with zipfile.ZipFile(io.BytesIO(z.read('META-INF/jarjar/mixinextras-forge-0.3.5.jar'))) as nested:extras=nested.read('META-INF/jars/MixinExtras-0.3.5.jar')
        jar=work/'extras.jar';jar.write_bytes(extras)
        run(['java','-m','jdk.compiler/com.sun.tools.javac.Main','-proc:none','-encoding','UTF-8','-cp',str(jar)+os.pathsep+cp,'-d',str(out),str(product)])
        print('PASS complete production lava class compiles against actual MC + MixinExtras0.3.5')
    assert before_hash==hashlib.sha256(product.read_bytes()).hexdigest()

if __name__=='__main__':main()
