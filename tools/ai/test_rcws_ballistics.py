"""R3: compile real RcwsBallistics / occupancy / packets. Item 2 includes a broken-lead demo."""
from pathlib import Path
import os
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
JAVA = ROOT / 'src/main/java'
P = 'com/yourname/radaraddon/'


def javac_bin():
    env = os.environ.get('RADAR_JAVAC')
    if env:
        return env
    found = shutil.which('javac')
    if found:
        return found
    return r'C:\Program Files\BellSoft\LibericaJDK-17\bin\javac.exe'


HARNESS = r'''
package com.yourname.radaraddon.rcws;
import com.yourname.radaraddon.network.RcwsImpactPacket;
import com.yourname.radaraddon.network.RcwsShotPacket;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
public class RcwsBallisticsChecks {
  static int n;
  static void check(boolean c, String m){ if(!c) throw new AssertionError(m); n++; }
  static double segDist(RcwsBallistics.Vec3d a,RcwsBallistics.Vec3d b,RcwsBallistics.Vec3d p){
    RcwsBallistics.Vec3d ab=b.subtract(a); double den=ab.lengthSqr();
    if(den<1e-12) return p.distanceTo(a);
    double u=Math.max(0,Math.min(1,p.subtract(a).dot(ab)/den));
    return a.add(ab.scale(u)).distanceTo(p);
  }
  static double segSeg(RcwsBallistics.Vec3d a0,RcwsBallistics.Vec3d a1,RcwsBallistics.Vec3d b0,RcwsBallistics.Vec3d b1){
    RcwsBallistics.Vec3d u=a1.subtract(a0); RcwsBallistics.Vec3d v=b1.subtract(b0); RcwsBallistics.Vec3d w=a0.subtract(b0);
    double uu=u.lengthSqr(), vv=v.lengthSqr(), uv=u.dot(v), uw=u.dot(w), vw=v.dot(w);
    double den=uu*vv-uv*uv;
    double s=0, t=0;
    if(den>1e-12){
      s=Math.max(0,Math.min(1,(uv*vw-vv*uw)/den));
    }
    if(vv>1e-12) t=(uv*s+vw)/vv;
    t=Math.max(0,Math.min(1,t));
    if(uu>1e-12) s=Math.max(0,Math.min(1,(uv*t-uw)/uu));
    return a0.add(u.scale(s)).distanceTo(b0.add(v.scale(t)));
  }
  public static void main(String[] a){
    item1();
    item2();
    item3();
    item4();
    item5();
    System.out.println("rcws ballistics: "+n+" checks passed");
  }
  static void item1(){
    RcwsBallistics.Vec3d target=new RcwsBallistics.Vec3d(150,40,0);
    RcwsBallistics.Vec3d tv=new RcwsBallistics.Vec3d(0,0,120);
    flyLead(target,tv,RcwsBallistics.CANNON);
    flyLead(target,tv,new RcwsBallistics.Spec(400.0,2.0,200.0));
  }
  static void flyLead(RcwsBallistics.Vec3d target,RcwsBallistics.Vec3d tv,RcwsBallistics.Spec spec){
    RcwsBallistics.Vec3d muzzle=new RcwsBallistics.Vec3d(0,0,0);
    RcwsBallistics.Intercept i=RcwsBallistics.lead(muzzle,target,tv,RcwsBallistics.Vec3d.ZERO,spec);
    check(i.hit(),"crossing target has a solution g="+spec.gravity());
    RcwsBallistics.Vec3d dir=i.aimPoint().subtract(muzzle).normalize();
    RcwsBallistics.Vec3d pos=muzzle;
    RcwsBallistics.Vec3d vel=dir.scale(spec.speedMps());
    RcwsBallistics.Vec3d tgt=target;
    double best=1e9;
    double traveled=0;
    for(int t=0;t<spec.lifeTicks();t++){
      RcwsBallistics.Step st=RcwsBallistics.advance(pos,vel,spec,traveled);
      RcwsBallistics.Vec3d tgtNext=tgt.add(tv.scale(1.0/20.0));
      best=Math.min(best,segSeg(pos,st.pos(),tgt,tgtNext));
      pos=st.pos();
      vel=st.vel();
      traveled=st.traveled();
      tgt=tgtNext;
      if(st.expired()) break;
    }
    check(best<0.5,"fire along lead stays within 0.5 of the target, best="+best+" g="+spec.gravity());
  }
  static void item2(){
    RcwsBallistics.Vec3d muzzle=new RcwsBallistics.Vec3d(0,0,0);
    RcwsBallistics.Vec3d target=new RcwsBallistics.Vec3d(50,0,0);
    RcwsBallistics.Vec3d tv=new RcwsBallistics.Vec3d(450,0,0);
    RcwsBallistics.Intercept fast=RcwsBallistics.lead(muzzle,target,tv,RcwsBallistics.Vec3d.ZERO,RcwsBallistics.CANNON);
    check(fast.reason()==RcwsBallistics.Reason.TOO_FAST && fast.aimPoint()==null,"450 m/s recede is TOO_FAST");
    RcwsBallistics.Vec3d far=new RcwsBallistics.Vec3d(250,0,0);
    RcwsBallistics.Intercept out=RcwsBallistics.lead(muzzle,far,RcwsBallistics.Vec3d.ZERO,RcwsBallistics.Vec3d.ZERO,RcwsBallistics.CANNON);
    check(out.reason()==RcwsBallistics.Reason.OUT_OF_RANGE,"250 m is OUT_OF_RANGE");
    RcwsBallistics.Vec3d pos=muzzle;
    RcwsBallistics.Vec3d vel=new RcwsBallistics.Vec3d(400,0,0);
    double traveled=0;
    RcwsBallistics.Step last=null;
    for(int t=0;t<RcwsBallistics.CANNON.lifeTicks()+4;t++){
      last=RcwsBallistics.advance(pos,vel,RcwsBallistics.CANNON,traveled);
      pos=last.pos(); vel=last.vel(); traveled=last.traveled();
      if(last.expired()) break;
    }
    check(last!=null && last.expired(),"full range EXPIRE");
    check(Math.abs(last.traveled()-200.0)<0.01,"expire path 200±0.01 got="+last.traveled());
    RcwsBallistics.Intercept broken=brokenLeadPaintsTarget(muzzle,target,tv);
    boolean item2WouldPass=broken.reason()==RcwsBallistics.Reason.TOO_FAST && broken.aimPoint()==null;
    check(!item2WouldPass,"demo: painting NONE on the target makes item 2 fail");
    System.out.println("demo: broken lead (NONE painted on target) fails item 2");
  }
  static RcwsBallistics.Intercept brokenLeadPaintsTarget(RcwsBallistics.Vec3d muzzle,RcwsBallistics.Vec3d target,RcwsBallistics.Vec3d tv){
    RcwsBallistics.Intercept i=RcwsBallistics.lead(muzzle,target,tv,RcwsBallistics.Vec3d.ZERO,RcwsBallistics.CANNON);
    if(i.hit()) return i;
    return new RcwsBallistics.Intercept(target,0,RcwsBallistics.Reason.HIT);
  }
  static void item3(){
    RcwsBallistics.Vec3d p0=new RcwsBallistics.Vec3d(0,0,0);
    RcwsBallistics.Vec3d p1=new RcwsBallistics.Vec3d(20,0,0);
    RcwsBallistics.Vec3d center=new RcwsBallistics.Vec3d(10,0,4);
    RcwsBallistics.Vec3d u=new RcwsBallistics.Vec3d(0,0,8);
    RcwsBallistics.Aabb box=new RcwsBallistics.Aabb(new RcwsBallistics.Vec3d(-1,-1,-1),new RcwsBallistics.Vec3d(1,1,1));
    RcwsBallistics.WorldToLocal toLocal=w->new RcwsBallistics.Vec3d(w.x()-center.x(),w.y()-center.y(),w.z()-center.z());
    double pose=RcwsBallistics.currentPoseHit(p0,p1,box,toLocal);
    double swept=RcwsBallistics.sweptHit(p0,p1,u,box,toLocal);
    check(pose<0,"current pose misses a ship crossing 8 m/tick");
    check(swept>=0,"swept hit catches the same crossing, t="+swept);
    RcwsBallistics.Aabb hull=new RcwsBallistics.Aabb(new RcwsBallistics.Vec3d(-0.2,2.5,-0.2),new RcwsBallistics.Vec3d(0.2,3.5,0.2));
    double hullT=RcwsBallistics.sweptHit(p0,p1,u,hull,toLocal);
    check(hullT<0,"AABB gate is not a hull hit, t="+hullT);
  }
    static void item4(){
    RcwsRoundBook.clearAll();
    for(int i=0;i<512;i++){
      check(RcwsRoundBook.occupy("a:dim", dummy("a:dim", i)),"slot "+i);
    }
    check(!RcwsRoundBook.occupy("a:dim", dummy("a:dim", 513)),"513th refused");
    check(RcwsRoundBook.count("a:dim")==512,"still 512 after refuse");
    check(RcwsRoundBook.occupy("b:dim", dummy("b:dim", 1)),"B dim still accepts");
    RcwsRoundBook.unload("a:dim");
    check(RcwsRoundBook.count("a:dim")==0,"A unloaded");
    check(RcwsRoundBook.count("b:dim")==1,"B untouched");
    RcwsRoundBook.clearAll();
    java.util.HashSet<Integer> seen=new java.util.HashSet<>();
    for(int i=0;i<400;i++){
      check(RcwsRoundBook.occupy("c:dim", dummy("c:dim", i)),"400 slot "+i);
    }
    java.util.List<RcwsRound> first=RcwsRoundBook.take("c:dim", RcwsRoundBook.TICK);
    check(first.size()==256,"tick 1 processes 256");
    check(RcwsRoundBook.count("c:dim")==400,"400 still in book");
    for(RcwsRound r:first) seen.add(r.id);
    java.util.List<RcwsRound> second=RcwsRoundBook.take("c:dim", RcwsRoundBook.TICK);
    check(second.size()==256,"tick 2 advances 256 without dropping");
    for(RcwsRound r:second) seen.add(r.id);
    check(seen.size()==400,"two ticks cover all 400");
    RcwsRoundBook.clearAll();
    java.util.List<RcwsRoundSim.Seg> segs=new java.util.ArrayList<>();
    for(int i=0;i<50;i++){
      RcwsRound r=dummy("d:dim", i, 7L);
      r.pos=new RcwsBallistics.Vec3d(i,64,0);
      r.velMps=new RcwsBallistics.Vec3d(400,0,0);
      RcwsBallistics.Step st=RcwsBallistics.advance(r.pos,r.velMps,r.spec(),0);
      segs.add(new RcwsRoundSim.Seg(r,r.pos,st.pos(),st));
    }
    int[] queries={0};
    int calls=RcwsRoundSim.queryStations(segs, box -> queries[0]++);
    check(calls==1 && queries[0]==1,"one living query per station, calls="+calls);
    int[] loads={0};
    RcwsRoundSim.Chunks probe=new RcwsRoundSim.Chunks(){
      public boolean loaded(int x,int z){ return x>=0 && x<16 && z>=0 && z<16; }
      public void requestLoad(int x,int z){ loads[0]++; }
    };
    RcwsBallistics.Vec3d p0=new RcwsBallistics.Vec3d(8,64,8);
    RcwsBallistics.Vec3d p1=new RcwsBallistics.Vec3d(40,64,8);
    check(!RcwsRoundSim.chunksReady(p0,p1,probe),"p1 unloaded expires");
    check(loads[0]==0,"unloaded path never requests a chunk load");
  }
  static RcwsRound dummy(String dim,int id){
    return dummy(dim,id,0L);
  }
  static RcwsRound dummy(String dim,int id,long station){
    return new RcwsRound(id,(byte)0,dim,RcwsBallistics.Vec3d.ZERO,RcwsBallistics.Vec3d.ZERO,false,0,null,station);
  }
  static void item5(){
    RcwsShotPacket shot=new RcwsShotPacket(9,(byte)0,new Vec3(1,2,3),0f,1f,0f,40L);
    FriendlyByteBuf buf=new FriendlyByteBuf();
    RcwsShotPacket.encode(shot,buf);
    buf.flip();
    RcwsShotPacket back=RcwsShotPacket.decode(buf);
    check(back.roundId==9 && back.weapon==0 && back.origin.x==1 && back.serverTick==40L,"shot roundtrip");
    RcwsImpactPacket hit=new RcwsImpactPacket(9,new Vec3(4,5,6),(byte)3);
    FriendlyByteBuf b2=new FriendlyByteBuf();
    RcwsImpactPacket.encode(hit,b2);
    b2.flip();
    RcwsImpactPacket h2=RcwsImpactPacket.decode(b2);
    check(h2.roundId==9 && h2.kind==3 && h2.at.y==5,"impact roundtrip");
  }
}
'''

STUBS = {
    'net/minecraft/world/phys/Vec3.java': '''package net.minecraft.world.phys;
public class Vec3 {
 public final double x,y,z; public static final Vec3 ZERO=new Vec3(0,0,0);
 public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
}
''',
    'net/minecraft/network/FriendlyByteBuf.java': '''package net.minecraft.network;
import java.nio.ByteBuffer;
public class FriendlyByteBuf {
 private final ByteBuffer b=ByteBuffer.allocate(512);
 public FriendlyByteBuf writeVarInt(int v){b.putInt(v);return this;}
 public FriendlyByteBuf writeByte(int v){b.put((byte)v);return this;}
 public FriendlyByteBuf writeDouble(double v){b.putDouble(v);return this;}
 public FriendlyByteBuf writeFloat(float v){b.putFloat(v);return this;}
 public FriendlyByteBuf writeLong(long v){b.putLong(v);return this;}
 public int readVarInt(){return b.getInt();}
 public byte readByte(){return b.get();}
 public double readDouble(){return b.getDouble();}
 public float readFloat(){return b.getFloat();}
 public long readLong(){return b.getLong();}
 public void flip(){b.flip();}
}
''',
    'net/minecraftforge/network/NetworkEvent.java': '''package net.minecraftforge.network;
public class NetworkEvent {
 public static class Context {
  public void enqueueWork(Runnable r){r.run();}
  public void setPacketHandled(boolean v){}
 }
}
''',
    'com/yourname/radaraddon/network/SafeClientDispatch.java': '''package com.yourname.radaraddon.network;
public final class SafeClientDispatch {
 public static void run(String c,String m,Class<?> t,Object a){}
}
''',
}


def main():
    javac = javac_bin()
    java = str(Path(javac).with_name('java.exe' if str(javac).endswith('.exe') else 'java'))
    with tempfile.TemporaryDirectory(prefix='rcws-ballistics-') as directory:
        out = Path(directory)
        for rel, text in STUBS.items():
            path = out / rel
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text, encoding='utf-8')
        harness = out / (P + 'rcws/RcwsBallisticsChecks.java')
        harness.parent.mkdir(parents=True, exist_ok=True)
        harness.write_text(HARNESS, encoding='utf-8')
        files = [
            JAVA / (P + 'rcws/RcwsBallistics.java'),
            JAVA / (P + 'rcws/RcwsRound.java'),
            JAVA / (P + 'rcws/RcwsRoundBook.java'),
            JAVA / (P + 'rcws/RcwsRoundSim.java'),
            JAVA / (P + 'network/RcwsShotPacket.java'),
            JAVA / (P + 'network/RcwsImpactPacket.java'),
        ]
        classes = out / 'classes'
        classes.mkdir()
        cmd = [javac, '-encoding', 'UTF-8', '-d', str(classes),
               *map(str, files), *map(str, out.rglob('*.java'))]
        subprocess.run(cmd, check=True)
        subprocess.run(
            [java, '-cp', str(classes), 'com.yourname.radaraddon.rcws.RcwsBallisticsChecks'],
            check=True,
        )
    src = (JAVA / (P + 'network/RcwsNetwork.java')).read_text(encoding='utf-8')
    # R3 raised the channel to "2" (Shot/Impact). R2 raised it to "3" (world aim ops on RcwsActionPacket);
    # item 5 still holds: at least R3's version, and R3's two packets stay registered.
    import re
    proto = re.search(r'PROTOCOL = "(\d+)"', src)
    assert proto and int(proto.group(1)) >= 2, 'RcwsNetwork protocol below R3'
    assert 'RcwsShotPacket.class' in src and 'RcwsImpactPacket.class' in src
    print('RcwsNetwork PROTOCOL is ' + proto.group(1) + ' (>= 2, R3 packets registered)')


if __name__ == '__main__':
    main()
