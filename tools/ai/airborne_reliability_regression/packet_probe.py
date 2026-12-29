#!/usr/bin/env python3
"""Execute the complete production cockpit/FCR packet codecs against explicit API fixtures.

All three packet source files, AirborneScanWire, SensorFieldWire, EW payload, contacts,
missiles and FCR arms are compiled unchanged. Minecraft/Netty/Forge APIs, IR
handler services and the pylon payload are fixtures; no packet codec is rewritten or
extracted. This validates body/tail field alignment, valid-contact filtering,
caps and observation metadata, not real Netty/Forge ABI or game networking.
"""
from __future__ import annotations

import argparse
import hashlib
import subprocess
import tempfile
from pathlib import Path
from track_probe import compile_probe, run
from wire_probe import VECTOR

BASELINE_CUES_BLOB = "0eedb6f85c186b0ac351fc6b6d119af520472101"
BASELINE_CUES_REF = "a26e75e6b3ab0937be37748824fd3b57ca472ced"


BUFFER = r"""
package net.minecraft.network;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.UUID;
import net.minecraft.core.BlockPos;
public final class FriendlyByteBuf {
 private byte[] data=new byte[256]; private int read,write;
 public FriendlyByteBuf(){}
 public FriendlyByteBuf(io.netty.buffer.ByteBuf ignored){}
 public FriendlyByteBuf(byte[] bytes){data=bytes.clone();write=bytes.length;}
 private void room(int n){if(write+n>data.length)data=Arrays.copyOf(data,Math.max(write+n,data.length*2));}
 private void need(int n){if(n<0||read+n>write)throw new IndexOutOfBoundsException("packet boundary");}
 public int writerIndex(){return write;}
 public FriendlyByteBuf writerIndex(int n){if(n<read||n>write)throw new IndexOutOfBoundsException();write=n;return this;}
 public int readerIndex(){return read;}
 public FriendlyByteBuf readerIndex(int n){if(n<0||n>write)throw new IndexOutOfBoundsException();read=n;return this;}
 public int readableBytes(){return write-read;}
 public byte[] bytes(){return Arrays.copyOf(data,write);}
 public boolean release(){return true;}
 public FriendlyByteBuf skipBytes(int n){need(n);read+=n;return this;}
 public FriendlyByteBuf writeByte(int v){room(1);data[write++]=(byte)v;return this;}
 public byte readByte(){need(1);return data[read++];}
 public int readUnsignedByte(){return readByte()&255;}
 public FriendlyByteBuf writeBoolean(boolean v){return writeByte(v?1:0);}
 public boolean readBoolean(){return readByte()!=0;}
 public FriendlyByteBuf writeShort(int v){room(2);ByteBuffer.wrap(data,write,2).putShort((short)v);write+=2;return this;}
 public int readUnsignedShort(){need(2);int v=ByteBuffer.wrap(data,read,2).getShort()&65535;read+=2;return v;}
 public FriendlyByteBuf writeInt(int v){room(4);ByteBuffer.wrap(data,write,4).putInt(v);write+=4;return this;}
 public int readInt(){need(4);int v=ByteBuffer.wrap(data,read,4).getInt();read+=4;return v;}
 public FriendlyByteBuf writeLong(long v){room(8);ByteBuffer.wrap(data,write,8).putLong(v);write+=8;return this;}
 public long readLong(){need(8);long v=ByteBuffer.wrap(data,read,8).getLong();read+=8;return v;}
 public FriendlyByteBuf writeFloat(float v){return writeInt(Float.floatToIntBits(v));}
 public float readFloat(){return Float.intBitsToFloat(readInt());}
 public FriendlyByteBuf writeDouble(double v){return writeLong(Double.doubleToLongBits(v));}
 public double readDouble(){return Double.longBitsToDouble(readLong());}
 public FriendlyByteBuf writeVarInt(int v){while((v&~127)!=0){writeByte((v&127)|128);v>>>=7;}return writeByte(v);}
 public int readVarInt(){int v=0;for(int s=0;s<35;s+=7){int b=readUnsignedByte();v|=(b&127)<<s;if((b&128)==0)return v;}
  throw new IllegalArgumentException("VarInt too long");}
 public FriendlyByteBuf writeVarLong(long v){while((v&~127L)!=0){writeByte((int)(v&127L)|128);v>>>=7;}return writeByte((int)v);}
 public long readVarLong(){long v=0;for(int s=0;s<70;s+=7){int b=readUnsignedByte();v|=(long)(b&127)<<s;if((b&128)==0)return v;}
  throw new IllegalArgumentException("VarLong too long");}
 public FriendlyByteBuf writeUtf(String s){return writeUtf(s,32767);}
 public FriendlyByteBuf writeUtf(String s,int max){byte[] b=s.getBytes(StandardCharsets.UTF_8);
  if(s.length()>max||b.length>max*3)throw new IllegalArgumentException("UTF cap");
  writeVarInt(b.length);room(b.length);System.arraycopy(b,0,data,write,b.length);write+=b.length;return this;}
 public String readUtf(){return readUtf(32767);}
 public String readUtf(int max){int n=readVarInt();if(n<0||n>max*3)throw new IllegalArgumentException("UTF cap");
  need(n);String s=new String(data,read,n,StandardCharsets.UTF_8);read+=n;
  if(s.length()>max)throw new IllegalArgumentException("UTF cap");return s;}
 public FriendlyByteBuf writeBlockPos(BlockPos p){return writeLong(((long)p.x()&0x3ffffffL)<<38
   |((long)p.z()&0x3ffffffL)<<12|((long)p.y()&0xfffL));}
 public BlockPos readBlockPos(){long p=readLong();return new BlockPos((int)(p>>38),(int)(p<<52>>52),(int)(p<<26>>38));}
 public FriendlyByteBuf writeUUID(UUID id){writeLong(id.getMostSignificantBits());return writeLong(id.getLeastSignificantBits());}
 public UUID readUUID(){return new UUID(readLong(),readLong());}
 public FriendlyByteBuf writeBytes(FriendlyByteBuf source){int n=source.readableBytes();room(n);
  System.arraycopy(source.data,source.read,data,write,n);write+=n;source.read+=n;return this;}
 public FriendlyByteBuf readBytes(byte[] out){need(out.length);System.arraycopy(data,read,out,0,out.length);read+=out.length;return this;}
}
"""

FIXTURES = {
"net.minecraft.network.FriendlyByteBuf": BUFFER,
"net.minecraft.world.phys.Vec3": VECTOR,
"net.minecraft.core.BlockPos": r"""
 package net.minecraft.core;
 public record BlockPos(int x,int y,int z){public static final BlockPos ZERO=new BlockPos(0,0,0);}
""",
"io.netty.buffer.ByteBuf": "package io.netty.buffer; public final class ByteBuf {}",
"io.netty.buffer.Unpooled": r"""
 package io.netty.buffer; public final class Unpooled {public static ByteBuf buffer(){return new ByteBuf();}}
""",
"org.jetbrains.annotations.Nullable": "package org.jetbrains.annotations; public @interface Nullable {}",
"net.minecraftforge.network.NetworkEvent": r"""
 package net.minecraftforge.network;
 public final class NetworkEvent {public static final class Context {
  public void enqueueWork(Runnable task){throw new AssertionError("network handler outside codec test");}
  public net.minecraft.server.level.ServerPlayer getSender(){throw new AssertionError("server handler outside codec test");}
  public void setPacketHandled(boolean value){}
 }}
""",
"com.yourname.radaraddon.network.SafeClientDispatch": r"""
 package com.yourname.radaraddon.network;
 public final class SafeClientDispatch {public static void run(String s,Class<?> c,Object p){
  throw new AssertionError("client handler outside codec test");}}
""",
"com.yourname.radaraddon.RadarAddonMod": r"""
 package com.yourname.radaraddon;
 public final class RadarAddonMod {public static final Logger LOGGER=new Logger();
  public static final class Logger {public void warn(String text,Throwable error){}}
 }
""",
"com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity": r"""
 package com.yourname.radaraddon.block.entity;
 public final class AirborneRadarBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity {
  public void setCues(java.util.List<Long> ids,net.minecraft.server.level.ServerLevel level){throw new AssertionError("BE handler outside codec test");}
  public enum AirborneMode {TWS,SCR,STT,HMS;
  public static AirborneMode parse(String text){return valueOf(text);}
 }}
""",
"com.yourname.radaraddon.ew.EwShipState": r"""
 package com.yourname.radaraddon.ew;
 public final class EwShipState {public static final byte FLAG_DF=1,FLAG_BEAM=2,FLAG_SPOOF=4,FLAG_HDN=8;}
""",
"net.minecraft.world.level.Level": r"""
 package net.minecraft.world.level;
 public class Level {public boolean isClientSide;}
""",
"net.minecraft.world.level.block.entity.BlockEntity": r"""
 package net.minecraft.world.level.block.entity;
 public class BlockEntity {public net.minecraft.world.level.Level getLevel(){throw new AssertionError("world access outside codec test");}}
""",
"net.minecraft.server.level.ServerLevel": r"""
 package net.minecraft.server.level;
 import net.minecraft.core.BlockPos;import net.minecraft.world.level.block.entity.BlockEntity;
 public class ServerLevel extends net.minecraft.world.level.Level {
  public Object getBlockState(BlockPos p){throw new AssertionError("world access outside codec test");}
  public BlockEntity getBlockEntity(BlockPos p){throw new AssertionError("world access outside codec test");}
  public long getGameTime(){throw new AssertionError("world access outside codec test");}
 }
""",
"net.minecraft.server.level.ServerPlayer": r"""
 package net.minecraft.server.level;
 public class ServerPlayer {public Object containerMenu;
  public net.minecraft.world.level.Level level(){throw new AssertionError("player access outside codec test");}}
""",
"com.yourname.radaraddon.world.ExistingBlockEntities": r"""
 package com.yourname.radaraddon.world;
 import net.minecraft.server.level.ServerPlayer;import net.minecraft.core.BlockPos;
 import net.minecraft.world.level.block.entity.BlockEntity;
 public class ExistingBlockEntities {
  public static BlockEntity radarAction(ServerPlayer p,BlockPos at){throw new AssertionError("handler outside codec test");}
  public static boolean radarActionNear(ServerPlayer p,BlockPos at,BlockEntity be){throw new AssertionError("handler outside codec test");}
 }
""",
"com.yourname.radaraddon.network.NetworkGuards": r"""
 package com.yourname.radaraddon.network;
 public class NetworkGuards {public static final double DEFAULT_BLOCK_RANGE=64;
  public static boolean requireNearBlock(net.minecraft.server.level.ServerPlayer p,net.minecraft.core.BlockPos at,double range){
   throw new AssertionError("guard outside codec test");}}
""",
"com.yourname.radaraddon.menu.TrackingRadarMenu": r"""
 package com.yourname.radaraddon.menu;
 public class TrackingRadarMenu {
  public net.minecraft.core.BlockPos getBlockPos(){throw new AssertionError("menu outside codec test");}
  public boolean stillValid(net.minecraft.server.level.ServerPlayer p){throw new AssertionError("menu outside codec test");}}
""",
"com.yourname.radaraddon.LaserPodRackScan": r"""
 package com.yourname.radaraddon;
 public class LaserPodRackScan {
  public static CueRackFixture classify(net.minecraft.server.level.ServerLevel l,Object state,net.minecraft.core.BlockPos p,
   net.minecraft.world.level.block.entity.BlockEntity be){throw new AssertionError("rack outside codec test");}}
""",
"com.yourname.radaraddon.CueRackFixture": r"""
 package com.yourname.radaraddon;
 public class CueRackFixture {
  public CueRackFixture selectedRail(int rail,int kind){throw new AssertionError("rack outside codec test");}
  public int railKind(int rail){throw new AssertionError("rack outside codec test");}
  public int kind(){throw new AssertionError("rack outside codec test");}}
""",
"com.yourname.radaraddon.bread.cannon.ContraptionRackAccess": r"""
 package com.yourname.radaraddon.bread.cannon;
 public class ContraptionRackAccess {
  public static com.yourname.radaraddon.CueRackFixture classifyAt(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){
   throw new AssertionError("rack outside codec test");}}
""",
"com.yourname.radaraddon.fleet.FleetRackKinds": r"""
 package com.yourname.radaraddon.fleet;
 public class FleetRackKinds {
  public static int base(int kind){throw new AssertionError("rack outside codec test");}
  public static boolean isCloseIr(int kind){throw new AssertionError("rack outside codec test");}
 }
""",
"com.yourname.radaraddon.guidance.aam.IrLaunchCueService": r"""
 package com.yourname.radaraddon.guidance.aam;
 import net.minecraft.server.level.*;import net.minecraft.core.BlockPos;
 public class IrLaunchCueService {
  public static boolean racksAgree(ServerLevel l,BlockPos p,BlockPos r){throw new AssertionError("IR outside codec test");}
  public static CueViewFixture observeView(ServerLevel l,ServerPlayer p,BlockPos seat,BlockPos rack,long cue,boolean permitted,int kind){
   throw new AssertionError("IR outside codec test");}
  public static void logGuard(ServerPlayer p,BlockPos r,String why){throw new AssertionError("IR outside codec test");}}
""",
"com.yourname.radaraddon.guidance.aam.CueViewFixture": r"""
 package com.yourname.radaraddon.guidance.aam;
 public class CueViewFixture {public int code;public CueTargetFixture cue;public Object detail;
  public net.minecraft.world.phys.Vec3 axis;public boolean locked;public double signal;
  public boolean captured(){throw new AssertionError("IR outside codec test");}}
""",
"com.yourname.radaraddon.guidance.aam.CueTargetFixture": r"""
 package com.yourname.radaraddon.guidance.aam;
 public class CueTargetFixture {public long shipOrZero(){throw new AssertionError("IR outside codec test");}}
""",
"com.yourname.radaraddon.guidance.aam.IrCaptureDetail": r"""
 package com.yourname.radaraddon.guidance.aam;
 public class IrCaptureDetail {public static Object guard(String why){throw new AssertionError("IR outside codec test");}}
""",
"com.yourname.radaraddon.guidance.aam.IrCaptureRules": r"""
 package com.yourname.radaraddon.guidance.aam;public class IrCaptureRules {public static final int DENIED=1;}
""",
"com.yourname.radaraddon.network.RadarAddonNetwork": r"""
 package com.yourname.radaraddon.network;
 public class RadarAddonNetwork {public static void sendToClient(net.minecraft.server.level.ServerPlayer p,Object packet){
  throw new AssertionError("network send outside codec test");}}
""",
"com.yourname.radaraddon.network.ExtNetwork": r"""
 package com.yourname.radaraddon.network;
 public class ExtNetwork {public static void sendToClient(net.minecraft.server.level.ServerPlayer p,Object packet){
  throw new AssertionError("network send outside codec test");}}
""",
"com.yourname.radaraddon.network.HandoffAckPacket": r"""
 package com.yourname.radaraddon.network;
 public class HandoffAckPacket {public HandoffAckPacket(net.minecraft.core.BlockPos p,long ship,boolean capture,Object detail,
  int code,net.minecraft.core.BlockPos rack,int seq,int epoch){throw new AssertionError("IR outside codec test");}}
""",
"com.yourname.radaraddon.network.IrSeekerHudPacket": r"""
 package com.yourname.radaraddon.network;
 public class IrSeekerHudPacket {public IrSeekerHudPacket(net.minecraft.core.BlockPos p,int seq,int epoch,float x,float y,float z,
  boolean locked,int signal,int code){throw new AssertionError("IR outside codec test");}}
""",
# Pylons carry only a sentinel payload in this boundary test; their weapon/fleet
# codec is not part of the airborne contact change and is not claimed tested.
"com.yourname.radaraddon.network.AirbornePylonSnap": r"""
 package com.yourname.radaraddon.network;
 import net.minecraft.core.BlockPos;import net.minecraft.network.FriendlyByteBuf;
 public final class AirbornePylonSnap {
  public static final int MAX=64;public final BlockPos pos;public final int sentinel;
  public AirbornePylonSnap(BlockPos pos,int sentinel){this.pos=pos;this.sentinel=sentinel;}
  public static void write(FriendlyByteBuf b,AirbornePylonSnap p){b.writeBlockPos(p.pos);b.writeInt(p.sentinel);}
  public static AirbornePylonSnap read(FriendlyByteBuf b){return new AirbornePylonSnap(b.readBlockPos(),b.readInt());}
  public static void skip(FriendlyByteBuf b){read(b);}
 }
""",
}

HARNESS = r"""
import java.util.*;
import com.yourname.radaraddon.network.*;
import com.yourname.radaraddon.block.entity.*;
import com.yourname.radaraddon.ew.*;
import com.yourname.radaraddon.sensor.*;
import com.yourname.radaraddon.radar.AirborneRadarProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraft.network.FriendlyByteBuf;

public final class AirbornePacketProbe {
 private static int checks;
 private static void check(boolean ok,String message){checks++;if(!ok)throw new AssertionError(message);}
 private static void near(double a,double b,String message){check(Math.abs(a-b)<1e-6,message+" "+a+" != "+b);}
 private static void vec(Vec3 a,Vec3 b,String message){
  check(a!=null&&b!=null,message+" exists");near(a.x,b.x,message+" x");near(a.y,b.y,message+" y");near(a.z,b.z,message+" z");}
 private static AirborneRadarTarget target(int n){
  return new AirborneRadarTarget(1000+n,new Vec3(n+.125,200+n,-30-n),new Vec3(40+n,2.5,-3),100+n,
    n%3==0,n%7==0,n*3,(n%101)/100f,n%4,n%5,(n%101)/100f,12.5f+n,1.25f+n/10f).withClassification(n%3,n%4);}
 private static ArrayList<AirborneRadarTarget> targets(int count,boolean gaps){
  ArrayList<AirborneRadarTarget> out=new ArrayList<>();
  if(gaps){out.add(null);out.add(new AirborneRadarTarget(-1,null,Vec3.ZERO,0,false,false,255,.99f,0));}
  for(int n=0;n<count;n++){
   out.add(target(n));
   if(gaps&&n%9==0){out.add(null);out.add(new AirborneRadarTarget(-2,Vec3.ZERO,null,0,false,false,254,.98f,1));}
  }
  return out;
 }
 private static List<AirborneRadarTarget> expected(List<AirborneRadarTarget> input,int limit){
  ArrayList<AirborneRadarTarget> out=new ArrayList<>();
  for(AirborneRadarTarget t:input)if(t!=null&&t.pos()!=null&&t.vel()!=null&&out.size()<limit)out.add(t);
  return out;
 }
 private static void contacts(List<AirborneRadarTarget> actual,List<AirborneRadarTarget> input,int cap,String kind){
  List<AirborneRadarTarget> want=expected(input,cap);
  check(actual.size()==want.size(),kind+" filtered/capped count");
  for(int n=0;n<want.size();n++){
   AirborneRadarTarget a=actual.get(n),b=want.get(n);
   check(a.shipId()==b.shipId(),kind+" body ID/order "+n);vec(a.pos(),b.pos(),kind+" position "+n);
   vec(a.vel(),b.vel(),kind+" velocity "+n);near(a.distance(),b.distance(),kind+" distance "+n);
   check(a.jammed()==b.jammed()&&a.iffFriend()==b.iffFriend(),kind+" flags "+n);
   check(a.memoryAge()==Math.min(255,b.memoryAge()),kind+" age/order "+n);
   check(Math.abs(a.quality()-b.quality())<=.5/255+1e-7,kind+" quality/order "+n);
   check(a.trackState()==b.trackState(),kind+" state/order "+n);
   check(a.targetDomain==b.targetDomain&&a.sizeClass==b.sizeClass,kind+" classification/order "+n);
   check(a.captureState()==b.captureState(),kind+" server capture state/order "+n);
   check(Math.abs(a.captureProgress()-b.captureProgress())<=.5/255+1e-7,kind+" capture progress/order "+n);
   near(a.positionErrorMeters(),b.positionErrorMeters(),kind+" position uncertainty "+n);
   near(a.velocityErrorMps(),b.velocityErrorMps(),kind+" velocity uncertainty "+n);
  }
 }
 private static EwPodSnap ew(){return new EwPodSnap(true,EwMode.GST,71,43,true,3.125,6.5,-7.25,
     true,-83.5f,62,513,(byte)13);}
 private static void checkEw(EwPodSnap e){
  check(e.hasEw&&e.mode==EwMode.GST&&e.fePct==71&&e.effectPct==43,"EW header stays aligned");
  check(e.hasDesignate&&e.hasCue&&e.dfPct==62&&e.jamRemainSec==513&&e.flags==13,"EW suffix stays aligned");
  near(e.desX,3.125,"EW x");near(e.desY,6.5,"EW y");near(e.desZ,-7.25,"EW z");near(e.cueDeg,-83.5,"EW cue");
 }
 private static List<AirbornePylonSnap> pylons(){
  return List.of(new AirbornePylonSnap(new BlockPos(9,64,-12),0x12345678),
                new AirbornePylonSnap(new BlockPos(-7,31,44),0x24681357));
 }
 private static void checkPylons(List<AirbornePylonSnap> p){
  check(p.size()==2&&p.get(0).pos.equals(new BlockPos(9,64,-12))
   &&p.get(0).sentinel==0x12345678&&p.get(1).sentinel==0x24681357,"pylon boundary stays aligned");
 }
 private static AirborneRadarDataPacket radar(List<AirborneRadarTarget> ts,int profile,boolean ready,boolean mixed){
  RadarSpan span=new RadarSpan(901,2,3,400,500,.7f,.4f,1,2,3,4,5,6,7,8,9,10,"test",false,true,false);
  AirborneMissileTrack missile=new AirborneMissileTrack(new UUID(123,456),new Vec3(9,8,7),
    new Vec3(6,5,4),321,true,911,true,new Vec3(3,2,1));
  AirborneRadarDataPacket p=new AirborneRadarDataPacket(new BlockPos(-12,128,34),new Vec3(1,2,3),ts,
   List.of(1022L,1001L),1022,47.5,new Vec3(61,62,63),new Vec3(71,72,73),987.25,true,
   3,true,7,true,List.of(missile),true,AirborneRadarBlockEntity.AirborneMode.STT,66.25f,"波束A",
   List.of(1030L,1031L),"PROPORTIONAL",true,new BlockPos(17,27,-37),pylons(),true,
   List.of(span),List.of(new ClutterSample(8,9,201)),true,true,true,false,true,ew());
  p.scrScanEl=-7.25f;p.scanAuto=true;
  p.scan=new AirborneScanWire(132.25f,-6.75f,15,10,45,20,7,true,true,991,1234,
       profile,ready,mixed,252.5f,-13.25f,85000f);
  return p;
 }
 private static void checkRadar(AirborneRadarDataPacket p,List<AirborneRadarTarget> input,
                                int profile,boolean ready,boolean mixed){
  FriendlyByteBuf out=new FriendlyByteBuf();AirborneRadarDataPacket.encode(p,out);
  check(out.writerIndex()>0,"radar encode wrote payload");
  FriendlyByteBuf in=new FriendlyByteBuf(out.bytes());AirborneRadarDataPacket q=AirborneRadarDataPacket.decode(in);
  check(in.readableBytes()==0,"radar packet fully consumed");
  contacts(q.targets,input,96,"radar");
  check(q.pos.equals(p.pos)&&q.mode==p.mode&&q.powered,"radar body header");
  vec(q.radarPos,p.radarPos,"radar origin");vec(q.targetPos,p.targetPos,"radar primary position");
  vec(q.targetVel,p.targetVel,"radar primary velocity");near(q.targetDistance,p.targetDistance,"primary distance");
  check(q.lockedShipIds.equals(p.lockedShipIds)&&q.primaryLockedId==1022,"locked IDs follow target body");
  check(q.burnThrough&&q.threatDirection==3&&q.isLocked&&q.missileThreatDir==7&&q.missileThreatActive,"threat fields");
  check(q.missiles.size()==1&&q.missiles.get(0).id().equals(p.missiles.get(0).id()),"missile section");
  vec(q.missiles.get(0).aim(),p.missiles.get(0).aim(),"guided missile tail");
  check(q.channelShortName.equals("波束A")&&q.candidates.equals(p.candidates)
    &&q.guidanceMode.equals("PROPORTIONAL")&&q.headTrackEnabled,"radar middle fields");
  check(q.linkedLaserPod.equals(p.linkedLaserPod)&&q.aesa,"pod/AESA fields");checkPylons(q.pylons);
  check(q.spans.size()==1&&q.spans.get(0).shipId==901&&q.clutter.size()==1
       &&(q.clutter.get(0).power&255)==201,"real sensor-field codec");
  check(q.budgetExhausted&&q.lookDown&&q.raining&&!q.ducting&&q.thunderNoise,"sensor flags");
  checkEw(q.ew);near(q.scrScanEl,-7.25,"scan elevation after EW");check(q.scanAuto,"scan auto after EW");
  AirborneScanWire w=q.scan;
  check(w.profileId==profile&&w.rfReady==ready&&w.interleaved==mixed,"profile/ready/interleaved full packet");
  check(w.following&&w.eoAim&&w.eoLockId==991&&w.ownIff==1234&&w.stagger==7,"scan flags");
  near(w.volAzWorld,132.25,"active az");near(w.volElWorld,-6.75,"active el");
  near(w.volAzHalf,15,"active az width");near(w.volElHalf,10,"active el width");
  near(w.userAzHalf,45,"broad az width");near(w.userElHalf,20,"broad el width");
  near(w.userAzWorld,252.5,"broad world center az");near(w.userElWorld,-13.25,"broad world center el");
  near(w.queryEnvelopeMeters,85000,"public query-budget hint is not clipped to a profile range");
 }
 private static AirborneFcrDataPacket fcr(List<AirborneRadarTarget> ts){
  return new AirborneFcrDataPacket(new BlockPos(21,43,-65),true,false,true,true,false,0x123456789L,777,888,
   true,new Vec3(101.25,-42.5,73.75),ts,List.of(0x1122334455667788L,901L,902L,903L),
   pylons(),List.of(new AirborneFcrArmSnap(new BlockPos(8,16,32),(byte)47,123.75f,456.25f),
                  new AirborneFcrArmSnap(new BlockPos(-9,27,81),(byte)13,-43.5f,987.75f)),
   1,2345.5f,167.75f,-22.5f,38.25f,19.5f,true,"包尾对齐 FCR",ew());
 }
 private static void checkFcr(AirborneFcrDataPacket p,List<AirborneRadarTarget> input){
  FriendlyByteBuf out=new FriendlyByteBuf();AirborneFcrDataPacket.encode(p,out);
  FriendlyByteBuf in=new FriendlyByteBuf(out.bytes());AirborneFcrDataPacket q=AirborneFcrDataPacket.decode(in);
  check(in.readableBytes()==0,"FCR complete packet consumed");
  contacts(q.targets,input,48,"FCR");
  check(q.pos.equals(p.pos)&&q.powered&&!q.headTrackEnabled&&q.paired&&q.linkedEo&&!q.eoWso,"FCR flags");
  check(q.slaveLock==p.slaveLock&&q.wsoCue==777&&q.gpsShipId==888&&q.hasGps,"FCR long header");
  vec(q.gps,p.gps,"FCR GPS");
  check(q.cues.equals(p.cues.subList(0,3)),"FCR cues after new quality/state bytes");checkPylons(q.pylons);
  check(q.arms.size()==2&&q.arms.get(0).pos().equals(p.arms.get(0).pos())
    &&q.arms.get(0).kind()==47&&q.arms.get(1).kind()==13,"FCR arms after contact metadata");
  near(q.arms.get(1).bearing(),-43.5,"FCR arm bearing");near(q.arms.get(1).dist(),987.75,"FCR arm distance");
  check(q.selectedArm==1,"FCR selected arm");near(q.desiredAlt,2345.5,"FCR desired altitude");
  near(q.desiredHdg,167.75,"FCR desired heading");near(q.pitchLo,-22.5,"FCR low pitch");
  near(q.pitchHi,38.25,"FCR high pitch");near(q.tRel,19.5,"FCR release time");
  check(q.inBasket&&q.cueText.equals("包尾对齐 FCR"),"FCR final text/flag");checkEw(q.ew);
 }
 private static void checkInvalidReceivedProfile(int invalid){
  List<AirborneRadarTarget> ts=targets(3,true);
  AirborneRadarDataPacket p=radar(ts,4,true,false);
  FriendlyByteBuf out=new FriendlyByteBuf();AirborneRadarDataPacket.encode(p,out);
  byte[] bytes=out.bytes();
  int tail=bytes.length-53-expected(ts,96).size()*13;
  check((bytes[tail+37]&255)==4,"locate actual full-packet profile byte");
  bytes[tail+37]=(byte)invalid;
  FriendlyByteBuf in=new FriendlyByteBuf(bytes);AirborneRadarDataPacket q=AirborneRadarDataPacket.decode(in);
  check(in.readableBytes()==0&&q.scan.profileId==0,"full-packet invalid received profile stays unknown "+invalid);
  check(q.scan.rfReady&&!q.scan.interleaved,"invalid profile preserves ready/mixed flags "+invalid);
  near(q.scan.userAzWorld,252.5,"invalid profile preserves user center");
  contacts(q.targets,ts,96,"invalid profile "+invalid);checkEw(q.ew);
 }
 private static void checkInvalidObservationMetadata(){
  List<AirborneRadarTarget> ts=List.of(target(2));
  FriendlyByteBuf radarOut=new FriendlyByteBuf();AirborneRadarDataPacket.encode(radar(ts,2,true,true),radarOut);
  byte[] radarBytes=radarOut.bytes();int observation=radarBytes.length-13;
  check((radarBytes[observation+3]&255)==2,"locate actual cockpit capture byte");
  for(int field:new int[]{3,5,9}){
   byte[] bad=radarBytes.clone();
   if(field==3)bad[observation+field]=(byte)255;
   else java.nio.ByteBuffer.wrap(bad).putFloat(observation+field,Float.NaN);
   FriendlyByteBuf in=new FriendlyByteBuf(bad);AirborneRadarDataPacket decoded=AirborneRadarDataPacket.decode(in);
   AirborneRadarTarget t=decoded.targets.get(0);
   check(in.readableBytes()==0&&t.captureState()==4&&t.quality()==0&&t.trackState()==3&&t.captureProgress()==0,
       "cockpit bad capture/error cannot reach the cache as a stable solution "+field);
   checkEw(decoded.ew);near(decoded.scan.queryEnvelopeMeters,85000,"corrupt contact leaves scan header aligned");
  }
  for(int missing=1;missing<=13;missing++){
   FriendlyByteBuf in=new FriendlyByteBuf(Arrays.copyOf(radarBytes,radarBytes.length-missing));
   AirborneRadarDataPacket decoded=AirborneRadarDataPacket.decode(in);AirborneRadarTarget t=decoded.targets.get(0);
   check(t.captureState()==4&&t.quality()==0&&t.trackState()==3,
       "cockpit tolerant decode leaves a truncated metadata record untrusted "+missing);
  }
  FriendlyByteBuf fcrOut=new FriendlyByteBuf();AirborneFcrDataPacket.encode(fcr(ts),fcrOut);
  byte[] fcrBytes=fcrOut.bytes();
  int first=8+5+3*8+1+3*8+1; // Actual fixed header through target-count byte.
  int meta=first+8+7*8+2+2; // ID, position, velocity, distance, two flags.
  check(java.nio.ByteBuffer.wrap(fcrBytes).getLong(first)==1002&&(fcrBytes[meta+3]&255)==2,
      "locate actual FCR contact/capture bytes");
  for(int field:new int[]{3,5,9}){
   byte[] bad=fcrBytes.clone();
   if(field==3)bad[meta+field]=(byte)255;else java.nio.ByteBuffer.wrap(bad).putFloat(meta+field,Float.NEGATIVE_INFINITY);
   FriendlyByteBuf in=new FriendlyByteBuf(bad);AirborneFcrDataPacket decoded=AirborneFcrDataPacket.decode(in);
   AirborneRadarTarget t=decoded.targets.get(0);
   check(in.readableBytes()==0&&t.captureState()==4&&t.quality()==0&&t.trackState()==3&&t.captureProgress()==0,
       "FCR bad capture/error cannot reach the cache as a stable solution "+field);
   check(decoded.cues.equals(List.of(0x1122334455667788L,901L,902L))&&decoded.cueText.equals("包尾对齐 FCR"),
       "FCR invalid metadata leaves all following sections aligned "+field);
   checkEw(decoded.ew);
  }
 }
 private static SetHudCuesPacket cues(List<Long> ids){
  return new SetHudCuesPacket(new BlockPos(-91,127,64),ids,true,new BlockPos(82,-15,-73),
    Long.MIN_VALUE+17,Long.MAX_VALUE-19,123456,654321,201);
 }
 private static void cueTail(SetHudCuesPacket p,SetHudCuesPacket q){
  check(q.pos.equals(p.pos)&&q.rack.equals(p.rack),"C2S cue seat and rack survive the list");
  check(q.irObserve==p.irObserve&&q.request==p.request&&q.cue==p.cue,"C2S cue IR flag and VarLong suffix aligned");
  check(q.requestSeq==p.requestSeq&&q.sessionEpoch==p.sessionEpoch&&q.rail==p.rail,
    "C2S cue request sequence/session/unsigned rail suffix aligned");
 }
 private static void checkCues(List<Long> source,List<Long> expected){
  SetHudCuesPacket p=cues(source);FriendlyByteBuf out=new FriendlyByteBuf();
  SetHudCuesPacket.encode(p,out);
  check((out.bytes()[8]&255)==expected.size(),"production cue encoder declares the filtered count");
  out.writeInt(0x12345678);
  FriendlyByteBuf in=new FriendlyByteBuf(out.bytes());SetHudCuesPacket q=SetHudCuesPacket.decode(in);
  check(q.ids.equals(expected),"production C2S cue list preserves valid order up to twelve");
  cueTail(p,q);
  check(in.readableBytes()==4&&in.readInt()==0x12345678&&in.readableBytes()==0,
    "C2S cue roundtrip consumes exactly its own payload");
 }
 private static void checkCueCapacity(){
  for(int count:new int[]{0,10,12,32}){
   ArrayList<Long> source=new ArrayList<>();for(int i=0;i<count;i++)source.add(100L+i);
   checkCues(source,source.subList(0,Math.min(12,count)));
  }
  ArrayList<Long> gaps=new ArrayList<>();gaps.add(null);gaps.add(0L);gaps.add(101L);gaps.add(101L);
  for(long id=102;id<=130;id++){gaps.add(null);gaps.add(0L);gaps.add(id);gaps.add(id);}
  checkCues(gaps,List.of(101L,102L,103L,104L,105L,106L,107L,108L,109L,110L,111L,112L));
  checkCues(null,List.of());
  SetHudCuesPacket p=cues(List.of());FriendlyByteBuf declared=new FriendlyByteBuf();
  declared.writeBlockPos(p.pos).writeByte(255);
  for(int i=0;i<255;i++)declared.writeLong(i==0||i==3?0L:i==1||i==2?111L:1000L+i);
  declared.writeBoolean(p.irObserve).writeBlockPos(p.rack).writeVarLong(p.request).writeVarLong(p.cue)
    .writeVarInt(p.requestSeq).writeVarInt(p.sessionEpoch).writeByte(p.rail).writeInt(0x24681357);
  FriendlyByteBuf in=new FriendlyByteBuf(declared.bytes());SetHudCuesPacket q=SetHudCuesPacket.decode(in);
  check(q.ids.equals(List.of(111L,1004L,1005L,1006L,1007L,1008L,1009L,1010L,1011L,1012L,1013L,1014L)),
    "declared 255 cue decoder retains only the first twelve valid unique IDs");
  cueTail(p,q);
  check(in.readableBytes()==4&&in.readInt()==0x24681357&&in.readableBytes()==0,
    "decoder consumes all 255 declared IDs before reading the suffix");
  FriendlyByteBuf shortPacket=new FriendlyByteBuf();shortPacket.writeBlockPos(p.pos).writeByte(255).writeLong(1L);
  boolean rejected=false;
  try{SetHudCuesPacket.decode(new FriendlyByteBuf(shortPacket.bytes()));}catch(IndexOutOfBoundsException expected){rejected=true;}
  check(rejected,"declared cue list truncation cannot be mistaken for a valid suffix");
 }
 public static void main(String[] args){
  if(args.length>0&&(args[0].equals("cue-capacity")||args[0].equals("cue-legacy"))){
   ArrayList<Long> twelve=new ArrayList<>();for(long id=100;id<112;id++)twelve.add(id);
   boolean old=args[0].equals("cue-legacy");
   checkCues(twelve,old?twelve.subList(0,8):twelve);
   System.out.println("PASS real "+(old?"a26 legacy":"current")+" C2S codec: twelve valid candidates -> "+(old?8:12)
     +"; all existing fields and end sentinel aligned ("+checks+" assertions)");return;
  }
  if(args.length>0&&args[0].equals("null-only")){
   List<AirborneRadarTarget> bad=targets(3,true);checkFcr(fcr(bad),bad);
   System.out.println("PASS FCR null filtering");return;
  }
  for(int count:new int[]{0,3,120})for(boolean gaps:new boolean[]{false,true}){
   List<AirborneRadarTarget> ts=targets(count,gaps);
   for(int profile=0;profile<=AirborneRadarProfile.MAX_ID;profile++){
    boolean ready=profile!=0,mixed=AirborneRadarProfile.fromId(profile).interleavedTws;
    checkRadar(radar(ts,profile,ready,mixed),ts,profile,ready,mixed);
   }
   checkFcr(fcr(ts),ts);
  }
  // Do not let decode's production drain hide a missing scan-tail read.
  checkRadar(radar(targets(4,false),3,false,false),targets(4,false),3,false,false);
  for(int invalid:new int[]{9,255}){
   checkRadar(radar(targets(3,true),invalid,true,false),targets(3,true),0,true,false);
   checkInvalidReceivedProfile(invalid);
  }
  checkInvalidObservationMetadata();
  checkCueCapacity();
  System.out.println("PASS "+checks+" complete production cockpit/FCR/HUD-cues codec assertions: contacts, profiles 0-8, cue cap and tails");
 }
}
"""

PRODUCTION = [
 "network/AirborneRadarDataPacket.java", "network/AirborneFcrDataPacket.java",
 "network/AirborneScanWire.java", "network/SetHudCuesPacket.java", "radar/AirborneRadarProfile.java",
 "radar/AirborneCaptureState.java",
 "network/SensorFieldWire.java", "network/SensorFieldParsed.java",
 "network/AirborneFcrArmSnap.java", "block/entity/AirborneRadarTarget.java",
 "block/entity/AirborneMissileTrack.java", "ew/EwPodSnap.java", "ew/EwMode.java", "GuidanceMode.java",
 "sensor/RadarFrame.java", "sensor/RadarSpan.java", "sensor/ClutterSample.java", "sensor/SensorQuality.java",
 "sensor/IlluminatePulse.java", "sensor/IlluminateKind.java", "sensor/RadarJamVerdict.java", "sensor/SensorMath.java",
 "sensor/RadarQuery.java", "sensor/RadarDetectionTrace.java", "sensor/RadarQueryMode.java", "sensor/AirframeGraph.java",
 "sensor/SensorBody.java", "sensor/SensorFace.java", "sensor/SensorAabbFaces.java",
]


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=Path(__file__).resolve().parents[3])
    parser.add_argument("--expect-fcr-null-failure", action="store_true",
                        help="Record the real pre-fix FCR null dereference; fails if that codec no longer has it")
    parser.add_argument("--cue-baseline-ref", help="Compare only current 12-cue capacity with the real a26 class from git show REF:path; strict blob hash check")
    args = parser.parse_args()
    base = args.root.resolve() / "src/main/java/com/yourname/radaraddon"
    with tempfile.TemporaryDirectory(prefix="airborne-packet-probe-") as temp:
        work = Path(temp)
        sources = [base / name for name in PRODUCTION]
        for name, source in FIXTURES.items():
            path = work / (name.replace(".", "/") + ".java")
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(source, encoding="utf-8")
            sources.append(path)
        output = compile_probe(work / "current", sources.copy(), {"AirbornePacketProbe": HARNESS})
        command = ["java", "-cp", str(output), "AirbornePacketProbe"]
        if args.cue_baseline_ref:
            relative = "src/main/java/com/yourname/radaraddon/network/SetHudCuesPacket.java"
            original = subprocess.check_output(["git", "-C", str(args.root.resolve()), "show",
                                                args.cue_baseline_ref + ":" + relative])
            blob = hashlib.sha1(b"blob " + str(len(original)).encode("ascii") + b"\0" + original).hexdigest()
            assert blob == BASELINE_CUES_BLOB, f"Not the verified {BASELINE_CUES_REF} production cue class: {blob}"
            old_source = work / "legacy-source" / relative
            old_source.parent.mkdir(parents=True)
            old_source.write_bytes(original)
            legacy_sources = [old_source if path == base / "network/SetHudCuesPacket.java" else path for path in sources]
            legacy = compile_probe(work / "legacy", legacy_sources, {"AirbornePacketProbe": HARNESS})
            print(run(["java", "-cp", str(legacy), "AirbornePacketProbe", "cue-legacy"]).stdout.strip())
            print(run(command + ["cue-capacity"]).stdout.strip())
            print("PASS actual " + BASELINE_CUES_REF + " C2S source blob " + blob)
        elif args.expect_fcr_null_failure:
            result = run(command + ["null-only"], check=False)
            assert result.returncode != 0 and "NullPointerException" in result.stderr, (
                "expected real pre-fix null dereference was not reproduced\n" + result.stdout + result.stderr)
            print("PASS pre-fix negative control: real FCR encode throws NullPointerException on the first null contact")
        else:
            print(run(command).stdout.strip())
    print("BOUNDARIES MC/Netty/Forge, IR handler services and pylon payload are fixtures; full cockpit/FCR/cues + scan/sensor/EW codecs are production source")
    print("NOT_RUN real Forge networking, Netty ABI, weapon-pylon codec and live multiplayer")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
