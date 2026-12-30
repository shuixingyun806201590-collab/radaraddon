#!/usr/bin/env python3
"""Compile/run the production DH collector against explicit boundary fixtures.

This verifies reflection, frame/world/camera lifetime and filtering. It is not a
Forge or DH runtime test; source-version hook checks are recorded separately.
"""
from pathlib import Path
import argparse
import os
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[3]
SOURCES = [ROOT / ('src/main/java/com/yourname/radaraddon/dhground/client/' + name + '.java')
           for name in ('DhGroundDhCoverage', 'DhGroundDhFootprint')]
SOURCES += [ROOT / ('src/main/java/com/yourname/radaraddon/mixin/dh/' + name + '.java')
            for name in ('MixinDhOpaqueFootprint', 'MixinDhTerrainOwnership')]

CONFIG = "com/yourname/radaraddon/dhground/DhGroundConfig.java"
STUBS = {
CONFIG: """package com.yourname.radaraddon.dhground;
public class DhGroundConfig { public static boolean legacy=true; public static boolean legacyTerrain(){return legacy;} }""",
'com/yourname/radaraddon/RadarAddonMod.java': '''package com.yourname.radaraddon;
public class RadarAddonMod { public static final String MOD_ID="radaraddon"; public static final Log LOGGER=new Log();
 public static class Log {public void warn(String s,Throwable t){}}}''',
'com/yourname/radaraddon/client/ParticleWaterDepth.java': '''package com.yourname.radaraddon.client;
public class ParticleWaterDepth {public static boolean skip; public static boolean skipFrame(){return skip;}}''',
'com/yourname/radaraddon/client/ShaderPipelineCompat.java': '''package com.yourname.radaraddon.client;
public class ShaderPipelineCompat {public static boolean shadow; public static boolean shadowPass(){return shadow;}}''',
'net/minecraft/world/phys/Vec3.java': '''package net.minecraft.world.phys;
public class Vec3 {public final double x,y,z; public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}}''',
'net/minecraft/client/multiplayer/ClientLevel.java': '''package net.minecraft.client.multiplayer;
public class ClientLevel {}''',
'net/minecraft/client/Minecraft.java': '''package net.minecraft.client;
import net.minecraft.client.multiplayer.ClientLevel; import net.minecraft.world.phys.Vec3;
public class Minecraft {private static final Minecraft INSTANCE=new Minecraft(); public static Minecraft getInstance(){return INSTANCE;}
 public ClientLevel level=new ClientLevel(); public GameRenderer gameRenderer=new GameRenderer();
 public static class GameRenderer {public Camera getMainCamera(){return new Camera();}}
 public static class Camera {public static float yaw;public float getXRot(){return 0;}public float getYRot(){return yaw;}public Vec3 getPosition(){return new Vec3(32,128,-64);}}}''',
'net/minecraftforge/api/distmarker/Dist.java': '''package net.minecraftforge.api.distmarker; public enum Dist{CLIENT}''',
'net/minecraftforge/client/event/ClientPlayerNetworkEvent.java': '''package net.minecraftforge.client.event;
public class ClientPlayerNetworkEvent {public static class LoggingOut {}}''',
'net/minecraftforge/event/TickEvent.java': '''package net.minecraftforge.event;
public class TickEvent {public enum Phase{START,END} public static class RenderTickEvent {public Phase phase;}}''',
'net/minecraftforge/eventbus/api/EventPriority.java': '''package net.minecraftforge.eventbus.api; public enum EventPriority{HIGHEST}''',
'net/minecraftforge/eventbus/api/SubscribeEvent.java': '''package net.minecraftforge.eventbus.api;
public @interface SubscribeEvent {EventPriority priority() default EventPriority.HIGHEST;}''',
'net/minecraftforge/fml/common/Mod.java': '''package net.minecraftforge.fml.common;
import net.minecraftforge.api.distmarker.Dist; public @interface Mod {public @interface EventBusSubscriber {String modid(); Dist[] value();}}''',
'com/seibel/distanthorizons/core/pos/DhSectionPos.java': '''package com.seibel.distanthorizons.core.pos;
public class DhSectionPos {public static int getMinCornerBlockX(long p){return (short)(p>>32);}
 public static int getMinCornerBlockZ(long p){return (short)(p>>16);} public static int getBlockWidth(long p){return (int)(p&65535);}}''',
'CoverageProbe.java': '''import com.yourname.radaraddon.dhground.client.DhGroundDhCoverage;
import com.yourname.radaraddon.dhground.client.DhGroundDhFootprint;
import com.yourname.radaraddon.client.*;
import net.minecraft.client.Minecraft; import net.minecraft.client.multiplayer.ClientLevel;
import java.util.*; import java.nio.*; import java.util.concurrent.*;
public class CoverageProbe {
 static int assertions;
 static void check(boolean b,String m){assertions++; if(!b)throw new AssertionError(m);}
 public static class Position {public double x=32,y=128,z=-64;}
 public static class Wrapper {public ClientLevel level; Wrapper(ClientLevel l){level=l;} public Object getWrappedMcObject(){return level;}}
 public static class Projection {public float m00=1,m11=1,m22=-(32768f+7.5f)/(32768f-7.5f),m23=-(2f*32768f*7.5f)/(32768f-7.5f),m32=-1,m33=0,m20=0,m21=0;}
 public static class Params {public Wrapper clientLevelWrapper=new Wrapper(Minecraft.getInstance().level); public Position exactCameraPosition=new Position(); public Projection dhProjectionMatrix=new Projection(); public float nearClipPlane=128,farClipPlane=32768;}
 public static class Ibo {int id=9;public int getId(){return id;}}
 public static class Vbo {int count,id=7;Ibo ibo=new Ibo(); Vbo(int c){count=c;} public int getVertexCount(){return count;}public int getId(){return id;}public Ibo getQuadIBO(){return ibo;}}
 public static class LegacyVbo {public int getVertexCount(){return 4;}public int getId(){return 7;}}
 static long pos(int x,int z,int w){return ((long)(x&65535)<<32)|((long)(z&65535)<<16)|w;}
 static ByteBuffer quad(int x,int z,int w,int h,ByteOrder order){ByteBuffer b=ByteBuffer.allocate(64).order(order);int[][] corners={{x,z},{x+w,z},{x+w,z+h},{x,z+h}};for(int i=0;i<4;i++){b.putShort(i*16,(short)corners[i][0]);b.putShort(i*16+2,(short)100);b.putShort(i*16+4,(short)corners[i][1]);b.put(i*16+13,(byte)1);}return b;}
 static Object footprint(long p,ByteBuffer...quads){return DhGroundDhFootprint.capture(p,Arrays.asList(quads));}
 static void apply(Modern m,ByteBuffer...quads){m.radaraddon$farMeshOpaqueFootprint=footprint(m.pos,quads);m.vboOpaqueWrappers=new Vbo[quads.length];for(int i=0;i<quads.length;i++)m.vboOpaqueWrappers[i]=new Vbo(quads[i].remaining()/16);}
 public static class Modern {public long pos;public boolean buffersUploaded=true;public Vbo[] vboOpaqueWrappers;public volatile Object radaraddon$farMeshOpaqueFootprint; Modern(int x,int z,int w,int n){pos=pos(x,z,w);vboOpaqueWrappers=new Vbo[]{new Vbo(n)};radaraddon$farMeshOpaqueFootprint=footprint(pos,quad(0,0,w,w,ByteOrder.LITTLE_ENDIAN));}}
 public static class Legacy {public long pos=pos(128,-128,128);public boolean buffersUploaded=true;public LegacyVbo[] vbos={new LegacyVbo()};public volatile Object radaraddon$farMeshOpaqueFootprint=footprint(pos,quad(0,0,128,128,ByteOrder.BIG_ENDIAN));}
 public static class SetLike {int reads;List<Object> all=new ArrayList<>();public int size(){return all.size();} public Object get(int i){reads++;return all.get(i);}}
 public static class Handler {public SetLike buffers=new SetLike();public SetLike getColumnRenderBuffers(){return buffers;}}
 public static void main(String[] args){
  Handler h=new Handler();Params p=new Params();DhGroundDhCoverage.beginFrame();
  if(args.length>0){
   if(args[0].equals("overflow")){for(int i=0;i<16385;i++)h.buffers.all.add(null);}
   if(args[0].equals("unaligned"))h.buffers.all.add(new Modern(1,0,64,4));
   if(args[0].equals("small"))h.buffers.all.add(new Modern(0,0,32,4));
   if(args[0].equals("planes"))p.dhProjectionMatrix.m23=Float.NaN;
   if(args[0].equals("reverse")){p.dhProjectionMatrix.m22=0;p.dhProjectionMatrix.m23=7.5f;}
   if(args[0].equals("oblique"))p.dhProjectionMatrix.m20=0.1f;
   DhGroundDhCoverage.capture(h,p);check(!DhGroundDhCoverage.ready(),"invalid observation must not publish");check(DhGroundDhCoverage.count()==0,"invalid clears ownership");check(DhGroundDhCoverage.status().contains("failures 1")||DhGroundDhCoverage.status().contains("invalid:"),"failure reported");
   System.out.println(args[0]+": "+assertions+" checks passed");return;
  }
  check(!DhGroundDhCoverage.ready(),"frame begins unavailable");
  DhGroundDhCoverage.capture(h,p);check(DhGroundDhCoverage.ready(),"empty observation is valid");check(DhGroundDhCoverage.count()==0,"empty count");check(DhGroundDhCoverage.observed(),"bridge observation recorded");
  Modern unuploaded=new Modern(64,0,64,4);unuploaded.buffersUploaded=false;
  h.buffers.all.addAll(Arrays.asList(new Modern(-128,-256,128,4),unuploaded,new Modern(0,64,64,0),null,new Legacy()));
  DhGroundDhCoverage.capture(h,p);check(DhGroundDhCoverage.count()==2,"only uploaded nonempty opaque buffers included");
  check(DhGroundDhCoverage.minX(0)==-128&&DhGroundDhCoverage.minZ(0)==-256&&DhGroundDhCoverage.width(0)==128,"negative exact bounds");
  check(DhGroundDhCoverage.minX(1)==128&&DhGroundDhCoverage.minZ(1)==-128,"legacy buffer route");
  check(p.nearClipPlane==128&&Math.abs(DhGroundDhCoverage.nearPlane()-7.5f)<0.00001f&&DhGroundDhCoverage.farPlane()==32768,"actual clamped matrix near captured instead of raw 128 field");
  DhGroundDhCoverage.beginFrame();check(!DhGroundDhCoverage.ready()&&!DhGroundDhCoverage.hasFrame()&&DhGroundDhCoverage.count()==0,"next frame cannot reuse old ownership or planes");
  p.clientLevelWrapper=new Wrapper(new ClientLevel());DhGroundDhCoverage.capture(h,p);check(!DhGroundDhCoverage.ready(),"foreign same-dimension world rejected");p.clientLevelWrapper=new Wrapper(Minecraft.getInstance().level);
  p.exactCameraPosition.x+=1;DhGroundDhCoverage.capture(h,p);check(!DhGroundDhCoverage.ready(),"nested different camera rejected");p.exactCameraPosition.x-=1;
  ShaderPipelineCompat.shadow=true;DhGroundDhCoverage.capture(h,p);check(!DhGroundDhCoverage.ready(),"shadow pass rejected");ShaderPipelineCompat.shadow=false;
  ParticleWaterDepth.skip=true;DhGroundDhCoverage.capture(h,p);check(!DhGroundDhCoverage.ready(),"nested skip rejected");ParticleWaterDepth.skip=false;
  DhGroundDhCoverage.capture(h,p);check(DhGroundDhCoverage.count()==2,"main view still accepted");
  h.buffers.all.clear(); Modern partial=new Modern(0,0,64,8);h.buffers.all.add(partial);
  apply(partial,quad(0,0,16,16,ByteOrder.LITTLE_ENDIAN),quad(32,0,16,16,ByteOrder.BIG_ENDIAN));
  DhGroundDhCoverage.capture(h,p);check(DhGroundDhCoverage.ready()&&DhGroundDhCoverage.count()==2,"separate actual chunks survive compression");
  check(DhGroundDhCoverage.minX(0)==0&&DhGroundDhCoverage.width(0)==16&&DhGroundDhCoverage.minX(1)==32&&DhGroundDhCoverage.width(1)==16,"missing chunk is not section ownership");
  apply(partial,quad(0,0,8,8,ByteOrder.LITTLE_ENDIAN));
  DhGroundDhCoverage.capture(h,p);check(DhGroundDhCoverage.ready()&&DhGroundDhCoverage.count()==0,"isolated subchunk face cannot swallow unknown rest");
  apply(partial,quad(0,0,16,16,ByteOrder.LITTLE_ENDIAN),quad(16,0,16,16,ByteOrder.LITTLE_ENDIAN),quad(0,16,16,16,ByteOrder.LITTLE_ENDIAN),quad(16,16,16,16,ByteOrder.LITTLE_ENDIAN));
  DhGroundDhCoverage.capture(h,p);check(DhGroundDhCoverage.count()==1&&DhGroundDhCoverage.width(0)==32,"only all-four known siblings merge");
  Modern far=new Modern(-2048,-4096,2048,4);far.radaraddon$farMeshOpaqueFootprint=footprint(far.pos,quad(32,64,32,32,ByteOrder.LITTLE_ENDIAN));h.buffers.all.set(0,far);
  DhGroundDhCoverage.capture(h,p);check(DhGroundDhCoverage.count()==1&&DhGroundDhCoverage.minX(0)==-2016&&DhGroundDhCoverage.minZ(0)==-4032&&DhGroundDhCoverage.width(0)==32,"coarse source columns keep exact negative world coordinates");
  ByteBuffer padded=ByteBuffer.allocate(128).order(ByteOrder.LITTLE_ENDIAN);padded.position(64);padded.put(quad(0,0,64,64,ByteOrder.LITTLE_ENDIAN));padded.position(64);int before=padded.position();
  apply(partial,padded);check(padded.position()==before&&padded.limit()==128&&padded.order()==ByteOrder.LITTLE_ENDIAN,"capture cannot mutate producer buffer state");h.buffers.all.set(0,partial);
  DhGroundDhCoverage.capture(h,p);check(DhGroundDhCoverage.count()==1&&DhGroundDhCoverage.width(0)==64,"nonzero buffer position decoded");
  Object token=partial.radaraddon$farMeshOpaqueFootprint;Modern failedBuffer=new Modern(0,0,64,4);failedBuffer.radaraddon$farMeshOpaqueFootprint=null;
  h.buffers.all.set(0,failedBuffer);DhGroundDhCoverage.capture(h,p);check(!DhGroundDhCoverage.ready()&&DhGroundDhCoverage.count()==0,"same section replacement without matching snapshot invalidates instead of inheriting");
  check(DhGroundDhCoverage.hasFrame()&&Math.abs(DhGroundDhCoverage.nearPlane()-7.5f)<0.00001f&&DhGroundDhCoverage.farPlane()==32768,"missing footprint cannot discard actual DH depth planes");
  ByteBuffer invalidQuad=quad(0,0,64,64,ByteOrder.LITTLE_ENDIAN);invalidQuad.put(13,(byte)7);partial.radaraddon$farMeshOpaqueFootprint=footprint(partial.pos,invalidQuad);h.buffers.all.set(0,partial);DhGroundDhCoverage.capture(h,p);check(!DhGroundDhCoverage.ready(),"unsupported layout is explicit unavailable");
  partial.radaraddon$farMeshOpaqueFootprint=token;DhGroundDhCoverage.capture(h,p);check(DhGroundDhCoverage.ready(),"a later matching valid snapshot recovers");
  partial.vboOpaqueWrappers[0].count=8;DhGroundDhCoverage.capture(h,p);check(!DhGroundDhCoverage.ready()&&DhGroundDhCoverage.hasFrame(),"GPU vertex count mismatch cannot claim old footprint");partial.vboOpaqueWrappers[0].count=4;
  partial.vboOpaqueWrappers[0].id=0;DhGroundDhCoverage.capture(h,p);check(!DhGroundDhCoverage.ready(),"deleted vertex buffer cannot claim chunks");partial.vboOpaqueWrappers[0].id=7;
  partial.vboOpaqueWrappers[0].ibo.id=0;DhGroundDhCoverage.capture(h,p);check(!DhGroundDhCoverage.ready(),"deleted index buffer cannot claim chunks");partial.vboOpaqueWrappers[0].ibo.id=9;
  DhGroundDhCoverage.capture(h,p);check(DhGroundDhCoverage.ready(),"matching live GPU buffers recover");
  h.buffers.all.clear(); for(int i=0;i<128;i++)h.buffers.all.add(new Modern(64*i,0,64,4));
  DhGroundDhCoverage.beginFrame(); DhGroundDhCoverage.capture(h,p);
  check(DhGroundDhCoverage.count()==128,"fresh full list");
  h.buffers.reads=0; DhGroundDhCoverage.beginFrame(); DhGroundDhCoverage.capture(h,p);
  check(h.buffers.reads==16&&DhGroundDhCoverage.count()==128,"stable view skips full scan");
  h.buffers.reads=0; DhGroundDhCoverage.beginFrame(); DhGroundDhCoverage.capture(h,p);
  check(h.buffers.reads>=128,"skip at most one frame");
  h.buffers.reads=0; Minecraft.Camera.yaw=25; DhGroundDhCoverage.beginFrame(); DhGroundDhCoverage.capture(h,p);
  check(h.buffers.reads>=128,"fast turn invalidates");
  h.buffers.reads=0; p.dhProjectionMatrix.m00=2; DhGroundDhCoverage.beginFrame(); DhGroundDhCoverage.capture(h,p);
  check(h.buffers.reads>=128,"zoom invalidates");
  h.buffers.all.set(1,new Modern(-512,0,64,4)); DhGroundDhCoverage.beginFrame(); DhGroundDhCoverage.capture(h,p);
  check(DhGroundDhCoverage.minX(1)==-512,"upload outside sampled indices invalidates");
  Collections.swap(h.buffers.all,0,1); DhGroundDhCoverage.beginFrame(); DhGroundDhCoverage.capture(h,p);
  check(DhGroundDhCoverage.minX(0)==-512,"in-place list change invalidates");
  h.buffers.all.remove(1); DhGroundDhCoverage.beginFrame(); DhGroundDhCoverage.capture(h,p);
  check(DhGroundDhCoverage.count()==127,"size change invalidates");
  h.buffers.reads=0; com.yourname.radaraddon.dhground.DhGroundConfig.legacy=false;
  DhGroundDhCoverage.beginFrame(); DhGroundDhCoverage.capture(h,p);
  check(h.buffers.reads==0&&DhGroundDhCoverage.hasFrame()&&!DhGroundDhCoverage.ready(),"native depth only");
  com.yourname.radaraddon.dhground.DhGroundConfig.legacy=true;
  DhGroundDhCoverage.beginFrame(); DhGroundDhCoverage.capture(h,p);
  check(h.buffers.reads>=127,"resume with complete scan");
  Minecraft.getInstance().level=new ClientLevel();check(!DhGroundDhCoverage.ready()&&DhGroundDhCoverage.count()==0,"world replacement invalidates immediately");
  DhGroundDhCoverage.reset();check(DhGroundDhCoverage.count()==0,"logout reset");
  System.out.println("boundaries: "+assertions+" checks passed");
 }
}'''
}

STUBS.update({
'org/spongepowered/asm/mixin/Mixin.java':'package org.spongepowered.asm.mixin;public @interface Mixin {String[] targets();boolean remap() default true;}',
'org/spongepowered/asm/mixin/Pseudo.java':'package org.spongepowered.asm.mixin;public @interface Pseudo {}',
'org/spongepowered/asm/mixin/Unique.java':'package org.spongepowered.asm.mixin;public @interface Unique {}',
'org/spongepowered/asm/mixin/injection/Coerce.java':'package org.spongepowered.asm.mixin.injection;public @interface Coerce {}',
'org/spongepowered/asm/mixin/injection/At.java':'package org.spongepowered.asm.mixin.injection;public @interface At {String value();String target() default "";int opcode() default -1;Shift shift() default Shift.NONE;enum Shift{NONE,BEFORE,AFTER}}',
'org/spongepowered/asm/mixin/injection/Inject.java':'package org.spongepowered.asm.mixin.injection;public @interface Inject {String[] method();At at();int require() default -1;boolean remap() default true;boolean cancellable() default false;}',
'org/spongepowered/asm/mixin/injection/ModifyVariable.java':'package org.spongepowered.asm.mixin.injection;public @interface ModifyVariable {String[] method();At at();int ordinal() default -1;int require() default -1;boolean remap() default true;}',
'org/spongepowered/asm/mixin/injection/callback/CallbackInfo.java':'package org.spongepowered.asm.mixin.injection.callback;public class CallbackInfo {}',
'org/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable.java':'package org.spongepowered.asm.mixin.injection.callback;public class CallbackInfoReturnable<T> extends CallbackInfo {private T value;public boolean replaced;public CallbackInfoReturnable(T value){this.value=value;}public T getReturnValue(){return value;}public void setReturnValue(T value){this.value=value;replaced=true;}}',
'com/yourname/radaraddon/mixin/dh/BridgeProbe.java':'''package com.yourname.radaraddon.mixin.dh;
import java.lang.reflect.*;import java.nio.*;import java.util.*;import java.util.concurrent.*;import org.spongepowered.asm.mixin.injection.callback.*;
public class BridgeProbe extends MixinDhOpaqueFootprint {
 public long pos=64; static int checks;
 static void check(boolean b,String s){checks++;if(!b)throw new AssertionError(s);}
 static Method method(String name,Class<?>...types)throws Exception{Method m=MixinDhOpaqueFootprint.class.getDeclaredMethod(name,types);m.setAccessible(true);return m;}
 public static void main(String[] args)throws Exception{
  ByteBuffer data=ByteBuffer.allocate(64).order(ByteOrder.nativeOrder());int[][] corners={{0,0},{64,0},{64,64},{0,64}};for(int i=0;i<4;i++){data.putShort(i*16,(short)corners[i][0]);data.putShort(i*16+2,(short)10);data.putShort(i*16+4,(short)corners[i][1]);data.put(i*16+13,(byte)1);}
  ArrayList<ByteBuffer> opaque=new ArrayList<>(List.of(data)),transparent=new ArrayList<>();CompletableFuture<Object> future=new CompletableFuture<>();CallbackInfoReturnable<CompletableFuture<?>> cir=new CallbackInfoReturnable<>(future);
  Method before=method("radaraddon$beforeUpload",long.class,Object.class,ArrayList.class,ArrayList.class,CallbackInfoReturnable.class);
  Method ctor=method("radaraddon$attachNewContainer",long.class,Object.class,CallbackInfo.class);
  Method after=method("radaraddon$afterUpload",long.class,Object.class,ArrayList.class,ArrayList.class,CallbackInfoReturnable.class);
  before.invoke(null,64L,null,opaque,transparent,cir);BridgeProbe wrong=new BridgeProbe();ctor.invoke(wrong,128L,null,null);check(wrong.radaraddon$farMeshOpaqueFootprint==null,"thread token cannot attach to another section");
  BridgeProbe fresh=new BridgeProbe();ctor.invoke(fresh,64L,null,null);check(fresh.radaraddon$farMeshOpaqueFootprint!=null,"fresh matching modern container carries immutable CPU snapshot");
  after.invoke(null,64L,null,opaque,transparent,cir);check(cir.getReturnValue()==future&&!cir.replaced,"original future identity is preserved");future.cancel(true);check(future.isCancelled(),"original cancellation target is preserved");
  BridgeProbe unrelated=new BridgeProbe();ctor.invoke(unrelated,64L,null,null);check(unrelated.radaraddon$farMeshOpaqueFootprint==null,"returned upload cannot leak thread-local ownership");
  BridgeProbe legacy=new BridgeProbe();Object old=new Object();legacy.radaraddon$farMeshOpaqueFootprint=old;
  Method read=method("radaraddon$readLegacyOpaque",ArrayList.class),success=method("radaraddon$afterLegacyUpload",ArrayList.class,ArrayList.class,CallbackInfo.class);
  check(read.invoke(legacy,opaque)==opaque,"legacy CPU list identity and uploader input unchanged");check(legacy.radaraddon$farMeshOpaqueFootprint==null,"legacy reused container loses old ownership before new upload");
  success.invoke(legacy,opaque,transparent,null);check(legacy.radaraddon$farMeshOpaqueFootprint!=null&&legacy.radaraddon$farMeshOpaqueFootprint!=old,"legacy success attaches only matching new snapshot");
  Field broken=MixinDhOpaqueFootprint.class.getDeclaredField("radaraddon$footprintFailed");broken.setAccessible(true);broken.setBoolean(null,true);read.invoke(legacy,opaque);check(legacy.radaraddon$farMeshOpaqueFootprint==null,"failed collector cannot preserve stale reused-container snapshot");
  System.out.println("upload hook boundaries: "+checks+" checks passed");
 }
}'''
})

JAR_PROBE = '''package com.yourname.radaraddon.dhground.client;
import java.nio.*;import java.util.*;
public class JarFootprintProbe {
 static int checks;
 static void check(boolean b,String m){checks++;if(!b)throw new AssertionError(m);}
 static ByteBuffer quad(int x,int z,int w){ByteBuffer b=ByteBuffer.allocate(64).order(ByteOrder.nativeOrder());int[][] corners={{x,z},{x+w,z},{x+w,z+w},{x,z+w}};for(int i=0;i<4;i++){b.putShort(i*16,(short)corners[i][0]);b.putShort(i*16+2,(short)100);b.putShort(i*16+4,(short)corners[i][1]);b.put(i*16+13,(byte)1);}return b;}
 public static void main(String[] args)throws Exception {
  Class<?> dh=Class.forName("com.seibel.distanthorizons.core.pos.DhSectionPos");
  for(int width:new int[]{64,128,2048,32768}){
   int cell=Math.max(16,width/64);int sx=Math.floorDiv(-30000000,width),sz=Math.floorDiv(29900000,width);
   long pos=((Number)dh.getMethod("encode",byte.class,int.class,int.class).invoke(null,(byte)Integer.numberOfTrailingZeros(width),sx,sz)).longValue();
   DhGroundDhFootprint f=(DhGroundDhFootprint)DhGroundDhFootprint.capture(pos,List.of(quad(cell,2*cell,cell)));
   check(f.error==null,"actual DH layout valid at width "+width);
   check(f.rectangles.length==3&&f.rectangles[0]==sx*width+cell&&f.rectangles[1]==sz*width+2*cell&&f.rectangles[2]==cell,"actual DH pos/world conversion "+width);
   DhGroundDhFootprint full=(DhGroundDhFootprint)DhGroundDhFootprint.capture(pos,List.of(quad(0,0,width)));
   check(full.error==null&&full.rectangles.length==3&&full.rectangles[2]==width,"real DH pos full compression "+width);
  }
  System.out.println("official DH position ABI: "+checks+" checks passed");
 }
}'''

def main():
    parser=argparse.ArgumentParser()
    parser.add_argument('--dh-jar',action='append',default=[],help='Also run production footprint decoding against this official DH jar position ABI')
    args=parser.parse_args()
    with tempfile.TemporaryDirectory(prefix='farmesh-coverage-') as td:
        root=Path(td)
        files=[]
        for path, text in STUBS.items():
            dest=root/path
            dest.parent.mkdir(parents=True,exist_ok=True)
            dest.write_text(text)
            files.append(str(dest))
        classes=root/'classes'
        # This stripped runtime contains javac but no ct.sym release signatures.
        # Check Java 17 syntax/bytecode against explicit fixtures on the host JDK;
        # this is not a Java 17 API compatibility or full Forge build claim.
        subprocess.run(['java','-m','jdk.compiler/com.sun.tools.javac.Main','-source','17','-target','17','-Xlint:-options','-d',str(classes),*[str(s) for s in SOURCES],*files],check=True)
        for case in ['', 'overflow', 'unaligned', 'small', 'planes', 'reverse', 'oblique']:
            subprocess.run(['java','-cp',str(classes),'CoverageProbe',*([case] if case else [])],check=True)
        subprocess.run(['java','-cp',str(classes),'com.yourname.radaraddon.mixin.dh.BridgeProbe'],check=True)
        if args.dh_jar:
            probe=root/'JarFootprintProbe.java';probe.write_text(JAR_PROBE)
            jarclasses=root/'jarclasses'
            subprocess.run(['java','-m','jdk.compiler/com.sun.tools.javac.Main','-source','17','-target','17','-Xlint:-options','-d',str(jarclasses),str(SOURCES[1]),str(root/CONFIG),str(probe)],check=True)
            for jar in args.dh_jar:
                print(Path(jar).name,flush=True)
                subprocess.run(['java','-cp',str(jarclasses)+os.pathsep+str(Path(jar).resolve()),'com.yourname.radaraddon.dhground.client.JarFootprintProbe'],check=True)

if __name__=='__main__':main()
