#!/usr/bin/env python3
"""Actual Slice & Dice handler + production ASM transform; separate production bridge boundary test."""
from pathlib import Path
import argparse
import hashlib
import os
import sys
import tempfile
import zipfile
import test_read_scopes as scopes

ROOT = Path(__file__).resolve().parents[3]
sys.path.insert(0, str(ROOT / 'tools/ai/airborne_reliability_regression'))
from contact_adapter_probe import java_block
from track_probe import compile_probe, run

ASM_TEST = r'''
import java.nio.file.*;import java.util.*;import java.util.zip.*;
import org.objectweb.asm.*;import org.objectweb.asm.tree.*;import org.objectweb.asm.tree.analysis.*;
import com.yourname.radaraddon.compat.WetAirReadTransform;
public class WetAirAsmProbe {
 static int checks;static byte[] original,entity;
 static final String ENTITY="net/minecraft/world/entity/Entity",SOURCE="com.possible_triangle.sliceanddice.mixins.EntityMixin";
 static void check(boolean ok,String why){checks++;if(!ok)throw new AssertionError(why);}
 static ClassNode read(byte[] bytes){ClassNode n=new ClassNode();new ClassReader(bytes).accept(n,0);return n;}
 static MethodNode handler(ClassNode n){return n.methods.stream().filter(m->m.name.startsWith("handler$")).findFirst().orElseThrow();}
 static ClassNode fixture(){
  ClassNode n=read(entity);MethodNode m=read(original).methods.stream().filter(x->x.name.equals("baseTick")).findFirst().orElseThrow();
  m.name="handler$bej000$baseTick";m.visibleAnnotations=new ArrayList<>();m.invisibleAnnotations=null;
  AnnotationNode origin=new AnnotationNode("Lorg/spongepowered/asm/mixin/transformer/meta/MixinMerged;");origin.values=new ArrayList<>(List.of("mixin",SOURCE,"priority",1000));m.visibleAnnotations.add(origin);n.methods.add(m);return n;
 }
 static byte[] bytes(ClassNode n){ClassWriter w=new ClassWriter(0);n.accept(w);return w.toByteArray();}
 static List<String> calls(MethodNode m){List<String> out=new ArrayList<>();for(var i:m.instructions)if(i instanceof MethodInsnNode c)out.add(c.getOpcode()+":"+c.owner+"."+c.name+c.desc);return out;}
 static void reject(ClassNode n,String why){byte[] before=bytes(n);try{WetAirReadTransform.apply(n);throw new AssertionError("accepted "+why);}catch(IllegalStateException good){checks++;}check(Arrays.equals(before,bytes(n)),"rejected transform is atomic: "+why);}
 static class Loader extends ClassLoader {byte[] data;Loader(byte[] d){super(WetAirAsmProbe.class.getClassLoader());data=d;}protected Class<?> loadClass(String name,boolean resolve)throws ClassNotFoundException{if(name.equals(ENTITY.replace('/','.'))){Class<?> c=findLoadedClass(name);if(c==null)c=defineClass(name,data,0,data.length);if(resolve)resolveClass(c);return c;}return super.loadClass(name,resolve);}}
 static void execute(ClassNode n,boolean patched,boolean wet)throws Exception{
  Class<?> c=new Loader(bytes(n)).loadClass(ENTITY.replace('/','.'));Object e=c.getConstructor().newInstance();
  c.getField("skip").setBoolean(e,patched);
  net.minecraft.world.level.Level level=(net.minecraft.world.level.Level)c.getField("level").get(e);level.wet=wet;
  c.getMethod("handler$bej000$baseTick",org.spongepowered.asm.mixin.injection.callback.CallbackInfo.class).invoke(e,new org.spongepowered.asm.mixin.injection.callback.CallbackInfo());
  check(c.getField("cleared").getInt(e)==(!patched&&wet?1:0),"original clearFire semantics preserved");check(level.reads==(patched?0:1),"exactly one read or narrow skip");
 }
 public static void main(String[] args)throws Exception{
  try(ZipFile z=new ZipFile(args[0])){original=z.getInputStream(z.getEntry("com/possible_triangle/sliceanddice/mixins/EntityMixin.class")).readAllBytes();}
  entity=Files.readAllBytes(Path.of(args[1]));
  ClassNode n=fixture();List<String> before=calls(handler(n));WetAirReadTransform.apply(n);List<String> after=calls(handler(n));
  check(before.size()==after.size(),"call count preserved");int changed=0;for(int i=0;i<before.size();i++)if(!before.get(i).equals(after.get(i)))changed++;
  check(changed==1,"only wet-air read replaced");check(after.stream().filter(s->s.contains(".m_20095_")).count()==1,"clearFire retained exactly once");
  MethodInsnNode bridge=null;for(var i:handler(n).instructions)if(i instanceof MethodInsnNode c&&c.name.equals("radaraddon$wetAir"))bridge=c;
  check(bridge!=null&&bridge.getOpcode()==Opcodes.INVOKESTATIC&&bridge.getPrevious() instanceof VarInsnNode v&&v.getOpcode()==Opcodes.ALOAD&&v.var==0,"receiver added for static bridge");
  new Analyzer<>(new BasicVerifier()).analyze(n.name,handler(n));checks++;
  for(boolean wet:new boolean[]{false,true}){execute(fixture(),false,wet);execute(n,false,wet);execute(n,true,wet);}
  ClassNode wrong=fixture();handler(wrong).visibleAnnotations.get(0).values.set(1,"other.mod.EntityMixin");reject(wrong,"wrong origin");
  ClassNode missing=fixture();missing.methods.removeIf(m->m.name.equals("radaraddon$wetAir"));reject(missing,"missing bridge");
  ClassNode duplicate=fixture();MethodNode m=handler(duplicate);for(var i:m.instructions)if(i instanceof MethodInsnNode c&&c.name.equals("m_8055_")){m.instructions.insert(c,new MethodInsnNode(c.getOpcode(),c.owner,c.name,c.desc,c.itf));break;}reject(duplicate,"two reads");
  ClassNode extra=fixture();MethodNode source=handler(extra);MethodNode clone=new MethodNode(source.access,"handler$other$baseTick",source.desc,source.signature,null);source.accept(clone);extra.methods.add(clone);reject(extra,"two source handlers");
  ClassNode wrongTarget=fixture();wrongTarget.name="other/Entity";reject(wrongTarget,"wrong target");
  reject(n,"already transformed");
  System.out.println("PASS "+checks+" actual Slice & Dice ASM/JVM execution checks");
 }
}
'''

FIXTURES = {
    'net/minecraft/core/BlockPos.java': 'package net.minecraft.core;public class BlockPos {}',
    'net/minecraft/world/level/block/Block.java': 'package net.minecraft.world.level.block;public class Block {}',
    'net/minecraft/world/level/block/state/BlockState.java': 'package net.minecraft.world.level.block.state;public class BlockState {public net.minecraft.world.level.block.Block block;public BlockState(net.minecraft.world.level.block.Block b){block=b;}public boolean m_60713_(net.minecraft.world.level.block.Block b){return block==b;}}',
    'net/minecraft/world/level/Level.java': 'package net.minecraft.world.level;public class Level {public boolean wet;public int reads;public net.minecraft.world.level.block.state.BlockState m_8055_(net.minecraft.core.BlockPos p){reads++;return new net.minecraft.world.level.block.state.BlockState(wet?com.possible_triangle.sliceanddice.Content.WET:null);}}',
    'com/tterrag/registrate/util/entry/BlockEntry.java': 'package com.tterrag.registrate.util.entry;public class BlockEntry {public Object get(){return com.possible_triangle.sliceanddice.Content.WET;}}',
    'com/possible_triangle/sliceanddice/Content.java': 'package com.possible_triangle.sliceanddice;public class Content {public static final Content INSTANCE=new Content();public static final net.minecraft.world.level.block.Block WET=new net.minecraft.world.level.block.Block();public com.tterrag.registrate.util.entry.BlockEntry getWET_AIR(){return new com.tterrag.registrate.util.entry.BlockEntry();}}',
    'org/spongepowered/asm/mixin/injection/callback/CallbackInfo.java': 'package org.spongepowered.asm.mixin.injection.callback;public class CallbackInfo {}',
    'net/minecraft/world/entity/Entity.java': '''package net.minecraft.world.entity;public class Entity {
public net.minecraft.world.level.Level level=new net.minecraft.world.level.Level();public boolean skip;public int cleared;
public net.minecraft.world.level.Level m_9236_(){return level;}public net.minecraft.core.BlockPos m_20183_(){return new net.minecraft.core.BlockPos();}public void m_20095_(){cleared++;}
private static net.minecraft.world.level.block.state.BlockState radaraddon$wetAir(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p,Entity e){return e.skip?new net.minecraft.world.level.block.state.BlockState(null):l.m_8055_(p);}}''',
}

BRIDGE_MAIN = r'''public static void main(String[] args){
 for(ResourceLocation seatType:new ResourceLocation[]{new ResourceLocation("create","seat"),new ResourceLocation("radaraddon","seat_2")}){
 var world=new ServerLevel();var p=new ServerPlayer();p.level=world;
 p.pos.x=-17;p.pos.z=48;
 check(WetHook.radaraddon$wetAir(world,p.pos,p)==Blocks.AIR.state&&world.reads==0,"on-foot teleport skips missing column");
 check(world.cache.cx==-2&&world.cache.cz==3,"teleport uses destination chunk");
 p.pos.x=p.pos.z=0;
 for (Entity actor:new Entity[]{new Mob(),new ItemEntity()}) {
  actor.level=world;
  check(WetHook.radaraddon$wetAir(world,actor.pos,actor)==Blocks.AIR.state,"pending mob or item wet read");
 }p.seat=new Entity();p.seat.type=seatType;p.seat.pos.shipyard=true;
 check(WetHook.radaraddon$wetAir(world,p.pos,p)==Blocks.AIR.state&&world.reads==0,"qualified missing column skips only read: "+seatType.value);
 check(WetHook.radaraddon$wetAir(world,new BlockPos(false),p)==Blocks.AIR.state&&world.reads==0,"equal coordinates do not require identical BlockPos object");
 world.cache.full=new ChunkAccess();check(WetHook.radaraddon$wetAir(world,p.pos,p)==world.state&&world.reads==1,"ready column original read");world.cache.full=null;
 var shot=new Projectile();shot.level=world;
 check(WetHook.radaraddon$wetAir(world,shot.pos,shot)==Blocks.AIR.state&&world.reads==1,"unloaded projectile column skips read");
 world.cache.full=new ChunkAccess();check(WetHook.radaraddon$wetAir(world,shot.pos,shot)==world.state,"loaded projectile column original");world.cache.full=null;
 shot.pos.shipyard=true;check(WetHook.radaraddon$wetAir(world,shot.pos,shot)==world.state,"shipyard projectile original");
 var away=new BlockPos(false);away.x=16;check(WetHook.radaraddon$wetAir(world,away,p)==world.state,"other queried position original");
 RiderChunkGate.moving=false;check(WetHook.radaraddon$wetAir(world,p.pos,p)==Blocks.AIR.state,"stationary missing column");RiderChunkGate.moving=true;
 Entity seat=p.seat;p.seat=null;check(WetHook.radaraddon$wetAir(world,p.pos,p)==Blocks.AIR.state,"on foot without travel history");p.seat=seat;
 p.seat.type=new ResourceLocation("other","seat");check(WetHook.radaraddon$wetAir(world,p.pos,p)==Blocks.AIR.state,"other seat missing column");p.seat.type=seatType;
 p.pos.shipyard=true;check(WetHook.radaraddon$wetAir(world,p.pos,p)==world.state,"shipyard player original");p.pos.shipyard=false;
 world.server.same=false;check(WetHook.radaraddon$wetAir(world,p.pos,p)==world.state,"off-thread original");world.server.same=true;
 VsAheadConfig.enabled=false;check(WetHook.radaraddon$wetAir(world,p.pos,p)==Blocks.AIR.state,"independent of rider optimization");VsAheadConfig.enabled=true;
 world.debug=true;check(WetHook.radaraddon$wetAir(world,p.pos,p)==world.state,"debug world original");world.debug=false;
 p.seat.pos.shipyard=false;check(WetHook.radaraddon$wetAir(world,p.pos,p)==Blocks.AIR.state,"world seat missing column");p.seat.pos.shipyard=true;
 VS2ReflectionHelper.official=true;check(WetHook.radaraddon$wetAir(world,p.pos,p)==world.state,"official shipyard column original");VS2ReflectionHelper.official=false;
 var special=new ServerLevel(){};p.level=special;check(WetHook.radaraddon$wetAir(special,p.pos,p)==special.state,"special ServerLevel subclass original");p.level=world;
 var other=new ServerLevel();check(WetHook.radaraddon$wetAir(other,p.pos,p)==other.state,"wrong world original");
 var client=new Level();check(WetHook.radaraddon$wetAir(client,p.pos,p)==client.state,"client original");
 var fake=new FakePlayer();fake.level=world;fake.seat=p.seat;check(WetHook.radaraddon$wetAir(world,fake.pos,fake)==world.state,"fake player original");
 RiderChunkGate.moving=false;
 RiderTrack r=new RiderTrack();r.dimension=world.dimension().hashCode();r.ownTick=RiderChunkGate.tick-1;
 RiderChunkGate.PLAYERS.put(p,r);
 check(RiderChunkGate.recentTravel(p),"tick grace");
 r.dimension++;check(!RiderChunkGate.recentTravel(p),"wrong dimension");r.dimension--;
 r.ownTick=-500;r.gateTick=RiderChunkGate.tick-30;
 check(RiderChunkGate.recentTravel(p),"last fast tick grace");
 check(WetHook.radaraddon$wetAir(world,p.pos,p)==Blocks.AIR.state,"speed sample lost");
 p.seat=null;int reads=world.reads;
 check(WetHook.radaraddon$wetAir(world,p.pos,p)==Blocks.AIR.state&&world.reads==reads,"recent dismount missing column");
 world.cache.full=new ChunkAccess();check(WetHook.radaraddon$wetAir(world,p.pos,p)==world.state&&world.reads==reads+1,"immediate arrival after dismount");world.cache.full=null;
 p.pos.shipyard=true;check(WetHook.radaraddon$wetAir(world,p.pos,p)==world.state,"recent shipyard");p.pos.shipyard=false;
 VS2ReflectionHelper.official=true;check(WetHook.radaraddon$wetAir(world,p.pos,p)==world.state,"official shipyard while recent");VS2ReflectionHelper.official=false;
 check(WetHook.radaraddon$wetAir(world,away,p)==world.state,"recent remote read");
 check(WetHook.radaraddon$wetAir(world,fake.pos,fake)==world.state,"recent fake");
 r.gateTick--;check(!RiderChunkGate.recentTravel(p),"expired fast tick grace");
 r.gateTick=Long.MIN_VALUE/2;r.gate=System.nanoTime();check(!RiderChunkGate.recentTravel(p),"reset dimension with stale wall clock");
 r.own=System.nanoTime();check(RiderChunkGate.recentTravel(p),"wall clock grace");
 RiderChunkGate.PLAYERS.clear();RiderChunkGate.moving=true;
 check(WetHook.radaraddon$wetAir(world,p.pos,p)==Blocks.AIR.state,"expired dismount missing column");
 var ordinary=new Entity();check(WetHook.radaraddon$wetAir(world,ordinary.pos,ordinary)==world.state,"ordinary entity original");
 }
 System.out.println("PASS "+checks+" production wet-air bridge boundary checks");
}'''


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--before-ref', help='Check that the earlier bridge fails on foot at an unloaded destination.')
    args = parser.parse_args()
    src = ROOT / 'src/main/java/com/yourname/radaraddon'
    jar = Path('C:/Users/3k9s/Desktop/mcmc/.minecraft/versions/大冒险海权论V2.3 海猴V1.0/mods/sliceanddice-forge-3.2.0.jar')
    with zipfile.ZipFile(jar) as z:
        assert hashlib.sha256(z.read('com/possible_triangle/sliceanddice/mixins/EntityMixin.class')).hexdigest() == 'f7c6d1aab81d8ac4b14ce49c819faa9f01869e4febcd7c8afa9960aeeb9e71fe'
    cache = Path.home() / '.gradle/caches/modules-2/files-2.1/org.ow2.asm'
    asm = [next((cache / name).rglob(name + '-9.5.jar')) for name in ('asm', 'asm-tree', 'asm-analysis')]
    with tempfile.TemporaryDirectory(prefix='wet-air-review-') as td:
        work = Path(td);out = work / 'classes';out.mkdir()
        files = [src / 'compat/WetAirReadTransform.java']
        for relative, content in {**FIXTURES, 'WetAirAsmProbe.java': ASM_TEST}.items():
            file = work / relative;file.parent.mkdir(parents=True, exist_ok=True);file.write_text(content, encoding='utf-8');files.append(file)
        cp = os.pathsep.join(map(str, asm))
        run(['java', '-m', 'jdk.compiler/com.sun.tools.javac.Main', '-proc:none', '-encoding', 'UTF-8', '-cp', cp, '-d', str(out), *map(str, files)])
        print(run(['java', '-Xverify:all', '-cp', str(out) + os.pathsep + cp, 'WetAirAsmProbe', str(jar), str(out / 'net/minecraft/world/entity/Entity.class')]).stdout.strip())
        # Reuse explicit MC fixtures; replace only the FakePlayer type name to its fixture alias.
        track = (src / 'world/RiderChunkGate.java').read_text(encoding='utf-8')
        recent = java_block(track, 'public static boolean recentTravel(')
        gate = java_block(track, 'private static boolean gateOn(')
        harness = scopes.JAVA.replace('static class Level implements CollisionGetter {', 'static class Level implements CollisionGetter {Object dimension(){return this;}')
        harness = harness.replace('static class RiderChunkGate {', """
        static class RiderTrack {int dimension;long gate=-1000000000000000000L,own=gate,gateTick=gate,ownTick=gate;}
        static class RiderChunkGate {
            static long tick=200,LINGER=1500000000L,LINGER_TICKS=30;
            static Map<ServerPlayer,RiderTrack> PLAYERS=new IdentityHashMap<>();
        """ + recent + gate)
        harness = harness.replace('int getZ(){return z;}}', 'int getZ(){return z;}public boolean equals(Object other){return other instanceof BlockPos p&&x==p.x&&z==p.z;}public int hashCode(){return 31*x+z;}}')
        harness = harness.replace(java_block(harness, 'public static void main(String[] args)'), BRIDGE_MAIN)
        harness = harness.replace('static class Level implements CollisionGetter {', 'static class Level implements CollisionGetter {int reads;BlockState state=new BlockState();BlockState getBlockState(BlockPos p){reads++;return state;}')
        def extract_bridge(source):
            return java_block(source, 'private static BlockState radaraddon$wetAir(').replace('net.minecraftforge.common.util.FakePlayer', 'FakePlayer').replace('net.minecraft.world.entity.projectile.Projectile','Projectile').replace('net.minecraft.world.entity.item.ItemEntity','ItemEntity').replace('net.minecraft.world.entity.Mob','Mob')
        bridge_path = src / 'mixin/MixinEntityWetAirNoWait.java'
        bridge = extract_bridge(bridge_path.read_text(encoding='utf-8'))
        harness = harness.replace('public class ReadScopesProbe {', 'public class ReadScopesProbe {static class Projectile extends Entity {Level level;Level level(){return level;}} static class Mob extends Entity {} static class ItemEntity extends Entity {} static class FakePlayer extends ServerPlayer {} static class BlockState {} static class Block {BlockState state=new BlockState();BlockState defaultBlockState(){return state;}} static class Blocks {static final Block AIR=new Block();}static class WetHook {' + bridge + '}')
        harness = harness.replace('__CACHE__','static class ServerChunkCache { ChunkAccess full; int cx,cz; ChunkAccess getChunkNow(int x,int z){cx=x;cz=z;return full;} }')
        for marker in ('__WEATHER__', '__SUPPORT__', '__COLUMN__'):
            harness = harness.replace(marker, '')
        missing = java_block((src / 'world/RiderWorldHeight.java').read_text(encoding='utf-8'), 'public static boolean missingWorldColumn(')
        harness = harness.replace('__MISSING__', missing)
        harness = harness.replace('__SEAT__', java_block((src / 'world/RiderWorldHeight.java').read_text(encoding='utf-8'), 'public static boolean isFlightSeat('))
        harness = harness.replace('com.yourname.radaraddon.testflight.craft.EscapeSeat', 'EscapeSeat')
        harness = harness.replace('static class Entity {', 'static class EscapeSeat extends Entity {boolean carrying(){return false;}} static class Entity {Level level;Level level(){return level;}')
        compiled = compile_probe(work / 'bridge', [src / 'world/FlightReadScope.java'], {'ReadScopesProbe': harness})
        print(run(['java', '-cp', str(compiled), 'ReadScopesProbe']).stdout.strip())
        if args.before_ref:
            old_source = run(['git', '-C', str(ROOT), 'show', args.before_ref + ':' + bridge_path.relative_to(ROOT).as_posix()]).stdout
            old_harness = harness.replace(bridge, extract_bridge(old_source))
            old_compiled = compile_probe(work / 'before-bridge', [src / 'world/FlightReadScope.java'], {'ReadScopesProbe': old_harness})
            result = run(['java', '-cp', str(old_compiled), 'ReadScopesProbe'], check=False)
            assert result.returncode != 0 and 'on-foot teleport skips missing column' in result.stderr, result.stdout + result.stderr
            print('PASS previous bridge still reads an unloaded destination on foot')
    print('NOT_RUN complete Forge/Mixin weaving or live gameplay. Original Slice & Dice method bytes execute on explicit Level/Entity/fire fixtures; production bridge tested separately.')


if __name__ == '__main__':
    main()
