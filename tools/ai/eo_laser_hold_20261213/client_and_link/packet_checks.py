"""Exercise production EO packet codecs against Minecraft 1.20.1 FriendlyByteBuf.

Real MC, Netty, NBT and numerical classes are used. Forge dispatch and server/client
handlers are declaration fixtures: this is binary codec coverage, not a live channel.
"""
from pathlib import Path
import argparse
import hashlib
import json
import os
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[4]
JAVA = ROOT / 'src/main/java'
P = 'com/yourname/radaraddon/'
FIXTURES = {
    'net/minecraftforge/network/NetworkEvent.java': '''package net.minecraftforge.network;
public class NetworkEvent { public static class Context {
 public void enqueueWork(Runnable action) { action.run(); }
 public void setPacketHandled(boolean handled) {}
 public net.minecraft.server.level.ServerPlayer getSender() { return null; }
}}''',
    P+'eo/EoStations.java': '''package com.yourname.radaraddon.eo;
public class EoStations {public static void handle(net.minecraft.server.level.ServerPlayer player,
 com.yourname.radaraddon.eo.net.EoIntentPacket packet) {}}
''',
    P+'network/SafeClientDispatch.java': '''package com.yourname.radaraddon.network;
public class SafeClientDispatch {public static void run(String owner,String method,Class<?> type,Object packet) {}}
''',
    P+'eo/OpticalTargetKind.java': '''package com.yourname.radaraddon.eo;
public enum OpticalTargetKind {WORLD_POINT,SHIP,ENTITY,MUNITION}
''',
    P+'eo/OpticalTargetCodec.java': '''package com.yourname.radaraddon.eo;
public class OpticalTargetCodec {
 public static net.minecraft.nbt.CompoundTag write(OpticalTargetRef ref) {return ref==null?null:ref.save();}
 public static OpticalTargetRef read(net.minecraft.nbt.CompoundTag tag) {return OpticalTargetRef.load(tag);}
}
''',
}

CHECKS = r'''import java.util.*;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import com.yourname.radaraddon.eo.*;
import com.yourname.radaraddon.eo.net.*;
public class PacketChecks {
 static int checks,failures;
 static final UUID NONCE=UUID.fromString("de70b6a0-978d-4fe4-a0a8-a230a217a441");
 static final UUID SOURCE=UUID.fromString("dd13854a-7410-402d-90c5-7621eec81b6b");
 static final BlockPos POS=new BlockPos(-224,62,442);
 static final Vec3 AIM=new Vec3(-1234.125,140.5,3289.0625), HOLD=new Vec3(-777.03125,21.75,543.125), GPS=new Vec3(183.125,-40.75,-22.5);
 static void ok(boolean yes,String description) {checks++;if(!yes){failures++;System.out.println("FAIL "+description);}}
 static FriendlyByteBuf buffer(){return new FriendlyByteBuf(Unpooled.buffer());}
 static EoStatePacket state(boolean armed,boolean held,boolean live,OpticalTargetRef target,List<UUID> sources){
  EoStatePacket p=new EoStatePacket(POS,NONCE,56,4000,"MEMORY",live,"TRACKING","occluded",AIM,target,4,2,1688,7,SOURCE,sources,GPS);
  p.fireReady=true;p.laserEnabled=armed;p.laserHold=held?HOLD:null;return p;
 }
 static void stateRoundtrip(boolean armed,boolean held,boolean live,OpticalTargetRef target)throws Exception{
  EoStatePacket p=state(armed,held,live,target,List.of(SOURCE,NONCE));FriendlyByteBuf b=buffer();
  try{
   EoStatePacket.encode(p,b);EoStatePacket q=EoStatePacket.decode(b);
   ok(!b.isReadable(),"state decoder consumes exactly the encoded binary packet");
   ok(q.pos.equals(POS)&&q.session.equals(NONCE)&&q.ackSeq==56&&q.tick==4000,"rack identity, nonce and acknowledgement survive state encoding");
   ok(q.laser==live&&q.laserEnabled==armed&&Objects.equals(q.laserHold,held?HOLD:null),"live return, requested laser and optional fixed coordinate remain distinct");
   ok(q.aim.equals(AIM)&&Objects.equals(q.target,target)&&q.gps.equals(GPS),"ordinary aim, target identity and GPS survive new packet fields");
   ok(q.channel==4&&q.seekerMode==2&&q.laserCode==1688&&q.group==7&&q.fireReady,"weapon/source settings and server release verdict survive encoding");
   ok(q.sources.equals(List.of(SOURCE,NONCE))&&q.selectedSource.equals(SOURCE),"exact physical source UUID survives encoding");
   ok(q.trackState.equals("MEMORY")&&q.weaponState.equals("TRACKING")&&q.reason.equals("occluded"),"existing state labels survive encoding");
  }finally{b.release();}
 }
 static void invalidCoordinate()throws Exception{
  for(double invalid:new double[]{Double.NaN,Double.POSITIVE_INFINITY,Double.NEGATIVE_INFINITY}){
   FriendlyByteBuf b=buffer();boolean refused=false;
   try{
    EoStatePacket.encode(state(true,true,true,null,List.of()),b);
    b.setDouble(b.writerIndex()-24,invalid);
    try{EoStatePacket.decode(b);}catch(IllegalArgumentException expected){refused=true;}
    ok(refused,"nonfinite held coordinate is rejected at the client packet boundary");
   }finally{b.release();}
  }
 }
 static void optionalAndBounded()throws Exception{
  ArrayList<UUID> sources=new ArrayList<>();for(int i=0;i<50;i++)sources.add(new UUID(0,i));
  EoStatePacket p=new EoStatePacket(POS,NONCE,0,1,"IDLE",false,"IDLE","",AIM,null,0,0,1688,0,null,sources,null);
  FriendlyByteBuf b=buffer();
  try{
   EoStatePacket.encode(p,b);EoStatePacket q=EoStatePacket.decode(b);
   ok(q.sources.size()==32&&q.sources.get(31).equals(new UUID(0,31)),"source list remains bounded to 32 across the protocol extension");
   ok(q.selectedSource==null&&q.target==null&&q.gps==null&&q.laserHold==null&&!q.laserEnabled&&!q.fireReady,"nullable old and new fields remain representable without a physical source");
   ok(!b.isReadable(),"nullable state consumes all bytes");
  }finally{b.release();}
 }
 static void intents()throws Exception{
  for(int mode:new int[]{0,EoIntentPacket.BEGIN_SUBVIEW,EoIntentPacket.BEGIN_FLIGHT_SUBVIEW}){
   FriendlyByteBuf b=buffer();
   try{
    EoIntentPacket p=new EoIntentPacket(POS,NONCE,18,EoAction.BEGIN,1.5f,-2.25f,.125f,mode,1688,7,null);
    EoIntentPacket.encode(p,b);EoIntentPacket q=EoIntentPacket.decode(b);
    ok(q.equals(p)&&!b.isReadable(),"BEGIN full/ordinary/flight authority mode roundtrips exactly: "+mode);
   }finally{b.release();}
  }
  for(EoAction action:new EoAction[]{EoAction.LASER,EoAction.TRACK,EoAction.UNTRACK,EoAction.AIM_WORLD}){
   FriendlyByteBuf b=buffer();
   try{
    EoIntentPacket p=new EoIntentPacket(POS,NONCE,33,action,0,0,.125f,EoIntentPacket.AIM_SLEWING,1688,7,SOURCE,AIM);
    EoIntentPacket.encode(p,b);EoIntentPacket q=EoIntentPacket.decode(b);
    ok(q.equals(p)&&!b.isReadable(),"existing "+action+" sequence and direction hint retain their binary contract");
   }finally{b.release();}
  }
 }
 public static void main(String[] args)throws Exception{
  ResourceLocation dimension=new ResourceLocation("minecraft","overworld");
  stateRoundtrip(false,false,false,null);
  stateRoundtrip(true,false,false,null);
  stateRoundtrip(true,true,false,OpticalTargetRef.world(dimension,HOLD));
  stateRoundtrip(true,true,true,OpticalTargetRef.ship(dimension,82,new Vec3(8,80,8)));
  stateRoundtrip(true,true,true,OpticalTargetRef.entity(dimension,SOURCE,new Vec3(1,0,0)));
  stateRoundtrip(true,true,true,OpticalTargetRef.munition(dimension,SOURCE,new Vec3(0,1,0)));
  invalidCoordinate();optionalAndBounded();intents();
  System.out.println("Real Minecraft/Netty packet codecs: "+checks+" checks, "+failures+" failed");
  if(failures>0)System.exit(1);
 }
}'''


def main():
    parser=argparse.ArgumentParser()
    parser.add_argument('--runtime',type=Path,default=Path('/workspace/scratch/6437c2debb1a/weather-vis3-runtime'))
    parser.add_argument('--keep',type=Path)
    args=parser.parse_args()
    javac=os.environ.get('RADAR_JAVAC') or shutil.which('javac')
    if not javac:raise SystemExit('Set RADAR_JAVAC to a Java 17 compiler')
    java=str(Path(javac).with_name('java'))
    jars=[args.runtime/'client-mojmap-1.20.1.jar',*sorted((args.runtime/'libraries').rglob('*.jar'))]
    if not jars[0].is_file():raise SystemExit('Real Minecraft 1.20.1 Mojmap jar is required')
    classpath=os.pathsep.join(map(str,jars))
    paths=[P+'eo/net/'+n+'.java' for n in ('EoStatePacket','EoIntentPacket','EoAction')]+[P+'eo/OpticalTargetRef.java']
    for name in ('OpticalTargetCodec','OpticalTargetKind'):
        path=P+'eo/'+name+'.java'
        if (JAVA/path).is_file():paths.append(path)
    fixtures={path:source for path,source in FIXTURES.items() if path not in paths}
    hashes,logs={},[]
    with tempfile.TemporaryDirectory(prefix='eo-laser-packets-') as temp:
        work=Path(temp);files=[]
        for path,source in fixtures.items():
            dest=work/'fixture'/path;dest.parent.mkdir(parents=True,exist_ok=True);dest.write_text(source);files.append(str(dest))
        for path in paths:
            source=(JAVA/path).read_text();dest=work/'production'/path;dest.parent.mkdir(parents=True,exist_ok=True);dest.write_text(source);files.append(str(dest))
            hashes['src/main/java/'+path]=hashlib.sha256(source.encode()).hexdigest()
        dest=work/'PacketChecks.java';dest.write_text(CHECKS);files.append(str(dest))
        result=subprocess.run([javac,'--release','17','-encoding','UTF-8','-cp',classpath,'-d',str(work/'out'),*files],capture_output=True,text=True)
        logs.append(result.stdout+result.stderr)
        if result.returncode:
            print(logs[-1]);raise SystemExit(result.returncode)
        logs.append(f'Compiled {len(paths)} complete production classes; real Minecraft 1.20.1 FriendlyByteBuf, NBT and Netty.')
        logs.append('External declaration fixtures: '+', '.join(fixtures))
        result=subprocess.run([java,'-cp',os.pathsep.join([str(work/'out'),classpath]),'PacketChecks'],capture_output=True,text=True,timeout=30)
        logs.append(result.stdout+result.stderr);print('\n'.join(logs))
        if args.keep:
            args.keep.mkdir(parents=True,exist_ok=True)
            (args.keep/'output.log').write_text('\n'.join(logs))
            (args.keep/'source-sha256.json').write_text(json.dumps(hashes,indent=2)+'\n')
        raise SystemExit(result.returncode)


if __name__=='__main__':main()
