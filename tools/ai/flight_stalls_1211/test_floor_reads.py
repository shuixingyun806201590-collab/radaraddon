#!/usr/bin/env python3
"""Actual legacy-floor wrapper/helper with real MC BlockState/Mth and explicit level/seat fixtures."""
from pathlib import Path
import hashlib,io,json,os,re,tempfile,zipfile
import test_wall_reads as wall
from contact_adapter_probe import java_block
from track_probe import run

ROOT=wall.ROOT;SRC=wall.SRC;PACK=wall.PACK
MAIN=r'''
 static ServerPlayer player(ServerLevel w,String namespace,String id){var p=new ServerPlayer();p.world=w;p.seat=new Entity();p.seat.type=new ResourceLocation(namespace,id);p.seat.feet=new BlockPos(30000000,100,0);at(p,.5,100.2,.5);return p;}
 static void at(Entity p,double x,double y,double z){p.position=new Vec3(x,y,z);p.feet=BlockPos.containing(p.position);}
 static BlockPos floor(Entity p){return new BlockPos(p.getBlockX(),Mth.floor(p.getY()-(double)0.2F),p.getBlockZ());}
 static int calls;static BlockPos received;static Level receivedWorld;
 static BlockState read(Entity p,Level w,BlockPos pos){return p.radaraddon$floorSrg(w,pos,a->{calls++;check(a.length==2&&a[0]==w&&a[1]==pos,"original receiver/position identity unchanged");received=(BlockPos)a[1];receivedWorld=(Level)a[0];return ((Level)a[0]).getBlockState((BlockPos)a[1]);});}
 static void unchanged(Entity p,Level w,BlockPos pos,String why){int count=calls,reads=w.reads;check(read(p,w,pos)==w.state&&calls==count+1&&w.reads==reads+1,why);}
 static void empty(Entity p,Level w,BlockPos pos,String why){int count=calls,reads=w.reads;check(read(p,w,pos)==Blocks.AIR.defaultBlockState()&&calls==count&&w.reads==reads,why);}
 public static void main(String[] args)throws Exception{
  net.minecraft.SharedConstants.tryDetectVersion();net.minecraft.server.Bootstrap.bootStrap();for(var b:net.minecraft.core.registries.BuiltInRegistries.BLOCK)for(var s:b.getStateDefinition().getPossibleStates())s.initCache();
  for(String[] type:new String[][]{{"create","seat"},{"radaraddon","seat_2"}}){
   var w=new ServerLevel();var p=player(w,type[0],type[1]);BlockPos exact=floor(p);check(exact.getY()==99&&Mth.floor(p.getY()-0.2D)==100,"0.2F versus double 0.2 boundary actually differs");
   check(w.cache.hasChunk(0,0)&&w.cache.getChunkNow(0,0)==null,"pending ticket fixture");int tickets=w.cache.ticketReads;int before=w.reads;check(p.getBlockStateOnLegacyBefore()==w.state&&w.reads==before+1,"old actual legacy method always reads pending world column");
   empty(p,w,exact,"pending exact legacy cell skips original");check(w.cache.ticketReads==tickets,"ticket presence is never used as readiness");unchanged(p,w,new BlockPos(0,100,0),"double-0.2 wrong cell retained");
   check(p.radaraddon$floorNamed(w,exact,a->{throw new AssertionError("named wrapper called original for missing own cell");})==Blocks.AIR.defaultBlockState(),"named forwards same guarded implementation");
   for(double y:new double[]{-100.8,-1.8,-.8,.2,1.2,100.2,100.200000001,100.200000003,Math.nextDown(100.2),Math.nextUp(100.2)})for(double x:new double[]{-17.01,-16,-.001,0,15.999,16}){at(p,x,y,-x);empty(p,w,floor(p),"float-offset and negative coordinate matrix");}
   at(p,.5,100.2,.5);exact=floor(p);w.cache.ready.add(Cache.key(0,0));for(var block:List.of(Blocks.STONE,Blocks.WATER,Blocks.AIR,Blocks.OAK_SLAB)){w.state=block.defaultBlockState();unchanged(p,w,exact,"resident actual state retained exactly once");}w.cache.ready.clear();w.state=Blocks.STONE.defaultBlockState();
   unchanged(p,w,exact.offset(1,0,0),"cached support shifted X original");unchanged(p,w,exact.offset(0,-1,0),"cached support shifted Y original");unchanged(p,w,exact.offset(0,0,-1),"cached support shifted Z original");unchanged(p,w,new BlockPos(30000000,99,0),"VS-transformed ship support original");
   RiderChunkGate.moving=false;unchanged(p,w,exact,"stationary seat original");
   var track=new RiderTrack();track.dimension=w.dimension().hashCode();track.ownTick=RiderChunkGate.tick-30;
   track.sampleSeat(p.seat.getId(),true);track.sampleSeat(p.seat.getId(),false);
   RiderChunkGate.PLAYERS.put(p,track);
   unchanged(p,w,exact,"ambient reader outside passenger scope");
   RiderChunkGate.ownDepth=1;RiderChunkGate.top=1;RiderChunkGate.PLAYER_SCOPE[0]=p;
   int hits=FlightReadStats.hits;
   empty(p,w,exact,"own pending floor after carrier speed dropped in long tick");
   w.cache.ready.add(Cache.key(0,0));unchanged(p,w,exact,"FULL during grace wins");w.cache.ready.clear();
   unchanged(p,w,exact.offset(0,0,-1),"grace never redirects neighbouring support");
   RiderChunkGate.strict=1;unchanged(p,w,exact,"strict scope wins");RiderChunkGate.strict=0;
   RiderChunkGate.PLAYER_SCOPE[0]=new ServerPlayer();unchanged(p,w,exact,"nested reader wins");RiderChunkGate.PLAYER_SCOPE[0]=p;
   p.seat.id++;unchanged(p,w,exact,"another seat cannot inherit history");p.seat.id--;
   track.ownTick--;unchanged(p,w,exact,"expired grace");
   check(FlightReadStats.hits==hits+1,"count only actual deferral");
   RiderChunkGate.PLAYERS.clear();RiderChunkGate.ownDepth=RiderChunkGate.top=0;RiderChunkGate.PLAYER_SCOPE[0]=null;
   RiderChunkGate.moving=true;Entity seat=p.seat;p.seat=null;unchanged(p,w,exact,"walking original");p.seat=seat;
   p.seat.type=new ResourceLocation("other","seat");unchanged(p,w,exact,"unreviewed mount original");p.seat.type=new ResourceLocation(type[0],type[1]);p.seat.feet=new BlockPos(0,100,0);unchanged(p,w,exact,"world seat original");p.seat.feet=new BlockPos(30000000,100,0);
   VS2ReflectionHelper.official=true;unchanged(p,w,exact,"official shipyard target original");VS2ReflectionHelper.official=false;at(p,30000000,100.2,.5);unchanged(p,w,floor(p),"player in shipyard original");at(p,.5,100.2,.5);
   w.server.same=false;unchanged(p,w,exact,"off-thread original");w.server.same=true;w.debug=true;unchanged(p,w,exact,"debug original");w.debug=false;VsAheadConfig.enabled=false;unchanged(p,w,exact,"disabled option original");VsAheadConfig.enabled=true;
   var fake=new FakePlayer();fake.world=w;fake.seat=p.seat;at(fake,.5,100.2,.5);unchanged(fake,w,exact,"FakePlayer original");var entity=new Entity();entity.world=w;at(entity,.5,100.2,.5);unchanged(entity,w,exact,"ordinary entity original");unchanged(p,new Level(),exact,"client Level original");unchanged(p,new ServerLevel(),exact,"different ServerLevel original");var proxy=new ServerLevel(){};p.world=proxy;unchanged(p,proxy,exact,"non-real ServerLevel subclass original");p.world=w;
   try{p.radaraddon$floorNamed(w,exact.offset(1,0,0),a->{throw FAILURE;});throw new AssertionError("original error swallowed");}catch(RuntimeException e){check(e==FAILURE,"original exception identity preserved");}
   Object marker=new Object(),outer=FlightReadScope.enterWall(marker),fluid=FlightReadScope.enterFluid(marker);empty(p,w,exact,"floor does not depend on other scopes");check(FlightReadScope.wall()==marker&&FlightReadScope.fluid()==marker,"floor does not mutate wall/fluid scopes");FlightReadScope.leaveWall(outer);FlightReadScope.leaveFluid(fluid);
  }
  System.out.println("PASS "+checks+" actual floor/helper checks; float/negative/pending/loaded/original-once and old-code counterexample; explicit Level/VS fixture");
 }
'''

def main():
    paths=[SRC/'mixin/MixinEntityRiderFloorNoWait.java',SRC/'world/RiderWorldHeight.java']
    wrapper,helper=[p.read_text(encoding='utf-8') for p in paths];hashes={str(p):hashlib.sha256(p.read_bytes()).hexdigest() for p in paths}
    for dep in [PACK.parents[1]/'libraries/net/minecraftforge/forge/1.20.1-47.3.32/forge-1.20.1-47.3.32-client.jar',Path.home()/'.gradle/caches/forge_gradle/minecraft_user_repo/net/minecraftforge/forge/1.20.1-47.2.0/forge-1.20.1-47.2.0-srg.jar']:
        out=wall.javap('-p','-c','-classpath',str(dep),'net.minecraft.world.entity.Entity')
        body=re.split(r'\n  (?=\S)',out[out.index('protected net.minecraft.world.level.block.state.BlockState m_217002_();'):])[0]
        assert body.count('Level.m_8055_:(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;')==1
        assert 'Method m_216999_:()Lnet/minecraft/core/BlockPos;' in body
        onpos=re.split(r'\n  (?=\S)',out[out.index('public net.minecraft.core.BlockPos m_216999_();'):])[0]
        assert 'float 0.2f' in onpos and 'Method m_216986_:(F)Lnet/minecraft/core/BlockPos;' in onpos
        supporting=re.split(r'\n  (?=\S)',out[out.index('protected net.minecraft.core.BlockPos m_216986_(float);'):])[0]
        assert 'Level.m_8055_' in supporting and 'f2d' in supporting
    vs=PACK/'mods/valkyrienskies-120-2.3.0-beta.10.jar'
    with zipfile.ZipFile(vs) as z:
        assert not any(any(k in z.read(n) for k in [b'getBlockStateOnLegacy',b'm_217002_']) for n in z.namelist() if n.endswith('.class') and '/mixin/' in n)
    vsout=wall.javap('-p','-c','-v','-classpath',str(vs),'org.valkyrienskies.mod.mixin.feature.entity_collision.MixinEntity')
    assert 'method=["getOnPos"]' in vsout and 'private void preGetOnPos(' in vsout
    assert wrapper.count('@Group(name = "radaraddonFloorRead", min = 1, max = 1)')==2
    for token in ['m_217002_()Lnet/minecraft/world/level/block/state/BlockState;','getBlockStateOnLegacy()Lnet/minecraft/world/level/block/state/BlockState;','(double) 0.2F']:assert token in wrapper
    assert json.loads((ROOT/'src/main/resources/mixins.radaraddon.json').read_text(encoding='utf-8'))['mixins'].count('MixinEntityRiderFloorNoWait')==1
    print('PASS actual Forge 47.2/47.3 unique legacy read, preceding float-0.2 getOnPos chain; VS getOnPos hook preserved, no legacy target; JSON once')
    sourcejar=Path.home()/'.gradle/caches/forge_gradle/minecraft_user_repo/net/minecraftforge/forge/1.20.1-47.2.0_mapped_official_1.20.1/forge-1.20.1-47.2.0_mapped_official_1.20.1-sources.jar'
    with zipfile.ZipFile(sourcejar) as z:original=java_block(z.read('net/minecraft/world/entity/Entity.java').decode(),'protected BlockState getBlockStateOnLegacy()')
    code=wall.JAVA.replace(java_block(wall.JAVA,'public static void main(String[] args)'),MAIN)
    # MAIN includes its own helper declarations; remove the wall-only declarations before it.
    start=code.index(' static ServerPlayer player(');end=code.index(' static void at(')
    code=code[:start]+code[code.rfind(' static ServerPlayer player(',start,end):]
    code=code.replace('WallProbe','FloorProbe').replace('WallHook','FloorHook')
    code=code.replace('import java.util.*;','import net.minecraft.util.Mth;import java.util.*;')
    code=code.replace('boolean noPhysics;Dimensions dimensions=', 'Vec3 position=new Vec3(.5,100.2,.5);int id=4;int getId(){return id;}double getY(){return position.y;}BlockPos getOnPosLegacy(){return new BlockPos(getBlockX(),Mth.floor(getY()-(double)0.2F),getBlockZ());}boolean noPhysics;Dimensions dimensions=')
    code=code.replace('var cb=new CallbackInfoReturnable<BlockState>();radaraddon$wallCell(pos,cb);if(cb.cancelled)return cb.value;','')
    code=code.replace('__WALL__','\n'.join(java_block(wrapper,s) for s in ['private BlockState radaraddon$floorSrg(','private BlockState radaraddon$floorNamed(','private BlockState radaraddon$floor(']).replace('private ',''))
    code=code.replace('__LEVEL__','').replace('__PREDICATE__','').replace('__BEFORE__',original.replace('getBlockStateOnLegacy()','getBlockStateOnLegacyBefore()'))
    code=code.replace('__HELPER__','\n'.join(java_block(helper,s) for s in ['public static boolean isFlightSeat(','public static boolean missingWorldColumn('])).replace('net.minecraftforge.common.util.FakePlayer','FakePlayer')
    gate=(SRC/'world/RiderChunkGate.java').read_text(encoding='utf-8')
    history='\n'.join(java_block(gate,s) for s in [
        'static ServerPlayer currentPlayerRead(', 'public static boolean open(ServerLevel', 'public static boolean floorGrace('])
    history+='static ServerPlayer[] PLAYER_SCOPE=new ServerPlayer[1];'
    for name in ['LINGER_TICKS','OWN_NEAR']:
        history+='static final int '+name+'='+re.search(r'\b'+name+r'\s*=\s*([\d_]+)\b',gate)[1]+';'
    code='package com.yourname.radaraddon.world;\n'+code.replace('__HISTORY__',history)
    code=code.replace('com.yourname.radaraddon.testflight.craft.EscapeSeat','EscapeSeat')
    code=code.replace('static class RiderChunkGate {','static class FlightReadStats {static int hits;static void floorGrace(){hits++;}} static class RiderChunkGate {')
    cp=wall.classpath()
    with tempfile.TemporaryDirectory(prefix='floor-review-') as td:
        work=Path(td);java=work/'FloorProbe.java';java.write_text(code,encoding='utf-8');classes=work/'classes';classes.mkdir()
        run(['java','-m','jdk.compiler/com.sun.tools.javac.Main','-proc:none','-encoding','UTF-8','-cp',cp,'-d',str(classes),str(SRC/'world/FlightReadScope.java'),str(SRC/'world/RiderTrack.java'),str(java)])
        print(run(['java','-ea','-Xverify:all','-Xmx384m','-XX:ActiveProcessorCount=2','-cp',str(classes)+os.pathsep+cp,'com.yourname.radaraddon.world.FloorProbe']).stdout.strip())
        with zipfile.ZipFile(ROOT/'libs/embeddium-0.3.31+mc1.20.1.jar') as z:
            with zipfile.ZipFile(io.BytesIO(z.read('META-INF/jarjar/mixinextras-forge-0.3.5.jar'))) as nested:extras=nested.read('META-INF/jars/MixinExtras-0.3.5.jar')
        jar=work/'mixinextras.jar';jar.write_bytes(extras)
        run(['java','-m','jdk.compiler/com.sun.tools.javac.Main','-proc:none','-encoding','UTF-8','-cp',str(jar)+os.pathsep+cp,'-d',str(classes),str(paths[0]),str(SRC/'world/RiderChunkGate.java'),str(SRC/'world/RiderTrack.java'),str(SRC/'world/FlightReadStats.java')])
        print('PASS full production floor mixin compiles with actual MixinExtras 0.3.5 and mapped Minecraft')
    assert hashes=={str(p):hashlib.sha256(p.read_bytes()).hexdigest() for p in paths}

if __name__=='__main__':main()
