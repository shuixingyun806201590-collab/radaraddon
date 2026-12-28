"""OBS-03 M0/M2: WeaponChaseRig equivalence and replay munition follow.

1. (WCAM-3: the bit-equivalence below was retired when the follow feel was changed on purpose; the same scripted session
   now runs the current controller code with property checks - finite, moving, terrain clip exercised, no unscripted jumps.)
   Equivalence: the weapon camera's per-frame follow code is extracted from the pre-refactor controller (git OLD_COMMIT)
   and from the current controller, both compiled against the same Minecraft doubles (Vec3/Mth with vanilla's sine
   table), the current one calling the production WeaponChaseRig. Identical scripted inputs (client entity, server poses
   with dead-reckoning, drifted client copy, stale source, terrain clip, mouse look, scroll, linger) must give
   bit-identical camera position/yaw/pitch every frame.
2. Replay follow: production ReplayMunitionTrack (Hermite/Catmull-Rom, gaps, end point) and ReplayChase (linger 2 s,
   return to the launching vehicle, hold when unknown, newest/next selection).
"""
from pathlib import Path
import re
import subprocess
import tempfile
from test_munition_terrain import java_tools

ROOT = Path(__file__).resolve().parents[2]
JAVA = ROOT / "src/main/java/com/yourname/radaraddon"
CONTROLLER = "src/main/java/com/yourname/radaraddon/client/MissileChaseCamController.java"
OLD_COMMIT = "979b2070"

STUBS = {
"net/minecraft/util/Mth.java": r'''package net.minecraft.util;
public class Mth { public static final float RAD_TO_DEG=57.295776F;
 private static final float[] SIN=new float[65536]; static{for(int i=0;i<65536;i++)SIN[i]=(float)Math.sin((double)i*Math.PI*2.0D/65536.0D);}
 public static float sin(float f){return SIN[(int)(f*10430.378F)&65535];} public static float cos(float f){return SIN[(int)(f*10430.378F+16384.0F)&65535];}
 public static float clamp(float v,float lo,float hi){return v<lo?lo:Math.min(v,hi);} public static double clamp(double v,double lo,double hi){return v<lo?lo:Math.min(v,hi);}
 public static double atan2(double y,double x){return Math.atan2(y,x);} }''',
"net/minecraft/world/phys/Vec3.java": r'''package net.minecraft.world.phys; import net.minecraft.util.Mth;
public class Vec3 { public static final Vec3 ZERO=new Vec3(0,0,0); public final double x,y,z; public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
 public Vec3 add(Vec3 o){return new Vec3(x+o.x,y+o.y,z+o.z);} public Vec3 add(double a,double b,double c){return new Vec3(x+a,y+b,z+c);}
 public Vec3 subtract(Vec3 o){return new Vec3(x-o.x,y-o.y,z-o.z);} public Vec3 subtract(double a,double b,double c){return new Vec3(x-a,y-b,z-c);}
 public Vec3 scale(double k){return new Vec3(x*k,y*k,z*k);} public double lengthSqr(){return x*x+y*y+z*z;} public double length(){return Math.sqrt(lengthSqr());}
 public Vec3 normalize(){double d=Math.sqrt(x*x+y*y+z*z);return d<1.0E-4D?ZERO:new Vec3(x/d,y/d,z/d);}
 public double distanceToSqr(Vec3 o){double a=o.x-x,b=o.y-y,c=o.z-z;return a*a+b*b+c*c;} public double distanceTo(Vec3 o){return Math.sqrt(distanceToSqr(o));}
 public static Vec3 directionFromRotation(float pitch,float yaw){float f=Mth.cos(-yaw*((float)Math.PI/180F)-(float)Math.PI);float f1=Mth.sin(-yaw*((float)Math.PI/180F)-(float)Math.PI);
  float f2=-Mth.cos(-pitch*((float)Math.PI/180F));float f3=Mth.sin(-pitch*((float)Math.PI/180F));return new Vec3((double)(f1*f2),(double)f3,(double)(f*f2));} }''',
"net/minecraft/world/phys/HitResult.java": "package net.minecraft.world.phys; public class HitResult { public enum Type{MISS,BLOCK} final Vec3 at; final Type type; public HitResult(Vec3 at,Type t){this.at=at;type=t;} public Type getType(){return type;} public Vec3 getLocation(){return at;} }",
"net/minecraft/world/level/ClipContext.java": "package net.minecraft.world.level; import net.minecraft.world.phys.Vec3; public class ClipContext { public enum Block{VISUAL} public enum Fluid{NONE} public final Vec3 from,to; public ClipContext(Vec3 f,Vec3 t,Block b,Fluid fl,Object e){from=f;to=t;} }",
"net/minecraft/world/entity/Entity.java": r'''package net.minecraft.world.entity; import net.minecraft.world.phys.Vec3; import java.util.UUID;
public class Entity { public double xo,yo,zo; public Vec3 pos=Vec3.ZERO, delta=Vec3.ZERO, look=new Vec3(0,0,1); public float w=.5f,h=.5f; public boolean alive=true,removed; public final UUID uuid=new UUID(7,7); public int id=42;
 public Vec3 getPosition(float pt){return new Vec3(xo+(pos.x-xo)*pt,yo+(pos.y-yo)*pt,zo+(pos.z-zo)*pt);} public Vec3 position(){return pos;} public Vec3 getDeltaMovement(){return delta;} public Vec3 getLookAngle(){return look;}
 public float getBbHeight(){return h;} public float getBbWidth(){return w;} public boolean isAlive(){return alive;} public boolean isRemoved(){return removed;} public UUID getUUID(){return uuid;} public int getId(){return id;}
 public void step(Vec3 next){xo=pos.x;yo=pos.y;zo=pos.z;pos=next;} }''',
"net/minecraft/client/multiplayer/ClientLevel.java": r'''package net.minecraft.client.multiplayer; import net.minecraft.world.entity.Entity; import net.minecraft.world.level.ClipContext; import net.minecraft.world.phys.*;
public class ClientLevel { public Entity entity; public double ground=Double.NEGATIVE_INFINITY; public int clips;
 public Entity getEntity(int id){return entity!=null&&entity.getId()==id?entity:null;}
 public int hits; public HitResult clip(ClipContext c){clips++;if((c.from.y-ground)*(c.to.y-ground)>=0)return new HitResult(c.to,HitResult.Type.MISS);double t=(c.from.y-ground)/(c.from.y-c.to.y);hits++;
  return new HitResult(new Vec3(c.from.x+(c.to.x-c.from.x)*t,ground,c.from.z+(c.to.z-c.from.z)*t),HitResult.Type.BLOCK);} }''',
"net/minecraft/client/Minecraft.java": "package net.minecraft.client; public class Minecraft { private static final Minecraft I=new Minecraft(); public net.minecraft.client.multiplayer.ClientLevel level; public Object player; public static Minecraft getInstance(){return I;} }",
"com/yourname/radaraddon/RadarAddonMod.java": "package com.yourname.radaraddon; public class RadarAddonMod { public static final Log LOGGER=new Log(); public static class Log { public void info(String s,Object... a){} } }",
"javax/annotation/Nullable.java": "package javax.annotation; public @interface Nullable {}",
# WCAM-2: the source choice moved to WeaponChaseSource (hysteresis). For the refactor-equivalence run the new controller gets
# this double with the pre-WCAM-2 per-frame rule and no source switch; production WeaponChaseSource is checked in
# test_weapon_cam_jitter.py.
"com/yourname/radaraddon/client/WeaponChaseSource.java": r'''package com.yourname.radaraddon.client;
public final class WeaponChaseSource { public static final int NONE=0,CLIENT=1,SERVER=2;
 public int select(long now,boolean client,boolean fresh,boolean has,double d2){return client&&!(fresh&&d2>64.0)?CLIENT:has?SERVER:NONE;}
 public boolean switched(){return false;} public void reset(){} }''',
"com/yourname/radaraddon/client/MunitionSmoothing.java": r"""package com.yourname.radaraddon.client;
import net.minecraft.world.phys.Vec3; import net.minecraft.world.entity.Entity;
public class MunitionSmoothing { public static Vec3 modelPosition(Entity m,float pt){return m.getPosition(pt);}
 public static Vec3 travelPerTick(Entity m){return m.getDeltaMovement();} }""",
"com/yourname/radaraddon/client/Clock.java": "package com.yourname.radaraddon.client; public class Clock { public static long t=1_000_000_000L; public static long now(){return t;} }",
}

FIELDS_OLD = r'''
    static final Minecraft mc=Minecraft.getInstance();
    static boolean active=true;static boolean isFollowView(){return true;}
    static long followNs;static int lingerTicks;static Vec3 lingerPos,followCam,followTarget,followPt;
    static double camX,camY,camZ;static float camYaw,camPitch;
    static boolean hasServerPose,hasPrevServer;static double serverX,serverY,serverZ,serverPX,serverPY,serverPZ;static float serverYaw,serverPitch;
    static long poseGapNs=100_000_000L,hdgPoseNs;static int targetEntityId=-1;static UUID targetId;
    static Vec3 followVel=Vec3.ZERO;static long followLogNs;static int followLogs;
    static Vec3 chaseDir=new Vec3(0,0,1);static long orbitInputNs;static float orbitYaw,orbitPitch,followDist=1f;
    static final double FOLLOW_BACK=11.0;
    static void zoom(double d){followDist=Mth.clamp((float)(followDist*Math.exp(-d*0.15)),0.5f,3f);}
    static void startLinger(){lingerTicks=30;lingerPos=followTarget!=null?followTarget:new Vec3(camX,camY,camZ);}
    static void reset(){orbitYaw=orbitPitch=0f;followDist=1f;followCam=followTarget=lingerPos=followPt=null;followNs=0;lingerTicks=0;}
    static Vec3 target(){return followTarget;}
'''
FIELDS_NEW = r'''
    static final Minecraft mc=Minecraft.getInstance();
    static boolean active=true;static boolean isFollowView(){return true;}
    static final WeaponChaseRig RIG=new WeaponChaseRig();static final WeaponChaseSource SOURCE=new WeaponChaseSource();
    static long followNs;static int lingerTicks;static Vec3 lingerPos;
    static double camX,camY,camZ;static float camYaw,camPitch;
    static boolean hasServerPose,hasPrevServer;static double serverX,serverY,serverZ,serverPX,serverPY,serverPZ;static float serverYaw,serverPitch;
    static long poseGapNs=100_000_000L,hdgPoseNs;static int targetEntityId=-1;static UUID targetId;
    static Vec3 followVel=Vec3.ZERO;static long followLogNs;static int followLogs;
    static void zoom(double d){RIG.zoom(d);}
    static void startLinger(){lingerTicks=30;lingerPos=RIG.target()!=null?RIG.target():new Vec3(camX,camY,camZ);}
    static void reset(){RIG.resetView();RIG.clearTrack();lingerPos=null;followNs=0;lingerTicks=0;}
    static Vec3 target(){return RIG.target();}
'''

DRIVER = r'''
    /** Scripted session; returns one row per frame. */
    static List<double[]> drive() {
        List<double[]> rows=new ArrayList<>();
        ClientLevel level=new ClientLevel();mc.level=level;mc.player=new Object();Clock.t=1_000_000_000L;
        Entity m=new Entity();m.pos=new Vec3(0,120,0);m.xo=0;m.yo=120;m.zo=0;level.entity=m;targetEntityId=m.getId();targetId=m.getUUID();
        reset();hasServerPose=false;hasPrevServer=false;hdgPoseNs=0;poseGapNs=100_000_000L;
        long tick=Clock.t;Random r=new Random(5);
        for(int f=0;f<520;f++){
            long dtNs=f%97==50?160_000_000L:(3_000_000L+r.nextInt(37_000_000));Clock.t+=dtNs;
            double sec=(Clock.t-1_000_000_000L)/1e9;
            while(Clock.t-tick>=50_000_000L){tick+=50_000_000L;double s=(tick-1_000_000_000L)/1e9;
                m.step(new Vec3(Math.sin(s*.7)*300,120+20*Math.sin(s*1.3)-s*4,s*180));m.delta=m.pos.subtract(m.xo,m.yo,m.zo);}
            if(f==40)orbitMouse(35,-12);if(f==41)orbitMouse(-10,90);if(f==90)zoom(2);if(f==95)zoom(-5);if(f==130)orbitMouse(0,0);
            level.ground=f>=100&&f<130?m.pos.y+1.2:f>=130&&f<160?m.pos.y-0.5:Double.NEGATIVE_INFINITY;   // a ceiling above the round, then terrain just below
            if(f==200){level.entity=null;}
            if(f>=200&&f<400&&f%6==0){   // server poses every ~2 ticks, same bookkeeping as onServerState
                if(hasServerPose){serverPX=serverX;serverPY=serverY;serverPZ=serverZ;hasPrevServer=true;}
                hasServerPose=true;double jump=f>=246&&f<264?30:0;serverX=m.pos.x+2+jump;serverY=m.pos.y-1;serverZ=m.pos.z+1;serverYaw=(float)(sec*20);serverPitch=-10;
                if(hasPrevServer&&hdgPoseNs>0L)poseGapNs=Math.max(40_000_000L,Math.min(500_000_000L,(long)(poseGapNs*.7+(Clock.t-hdgPoseNs)*.3)));hdgPoseNs=Clock.t;}
            if(f==300){level.entity=m;}                       // client copy back, close to the server pose
            if(f>=330&&f<360){m.pos=m.pos.add(0,40,0);}         // drifted client copy: fresh server pose wins
            if(f==360){level.entity=null;hasServerPose=false;hasPrevServer=false;}   // no source: hold
            if(f==430)startLinger();
            computeFollowCamera((float)((Clock.t-tick)/50_000_000.0));
            Vec3 t=target();rows.add(new double[]{camX,camY,camZ,camYaw,camPitch,t==null?Double.NaN:t.x,t==null?Double.NaN:t.y,t==null?Double.NaN:t.z,lingerTicks});
            if(f>=430&&lingerTicks>0&&f%3==0)lingerTicks--;
        }
        rows.add(new double[]{level.clips,level.hits});
        return rows;
    }
'''

EQUIV_MAIN = r'''
package com.yourname.radaraddon.client;
import java.util.*;
/** WCAM-3 replaced the OBS-03 bit-equivalence (the follow feel was changed on purpose): same scripted session, property checks. */
public class EquivalenceCheck {
    static void checkTerrain() {
        var point = new net.minecraft.world.phys.Vec3(8,15,30);
        int n = 0;
        for(float pitch : new float[]{-79f,-48f,0f,48f,79f}) for(float yaw : new float[]{0f,55f,180f,-80f}) {
            WeaponChaseRig rig = new WeaponChaseRig();
            var view = net.minecraft.world.phys.Vec3.directionFromRotation(pitch,yaw);
            rig.follow(1L,.016,point,view,view.scale(100),1,null);
            var lifted = rig.camera().subtract(point).add(view.scale(WeaponChaseRig.FOLLOW_BACK));
            var up = net.minecraft.world.phys.Vec3.directionFromRotation(pitch-90,yaw);
            if (lifted.distanceTo(up.scale(WeaponChaseRig.LIFT*WeaponChaseRig.FOLLOW_BACK))>.005)
                throw new AssertionError("local lift "+pitch+"/"+yaw);
            rig.follow(2L,.016,point,view,view.scale(100),1,(a,b)->a.add(b.subtract(a).normalize().scale(3.2)));
            if (Math.abs(rig.camera().distanceTo(point)-2.8)>1e-6) throw new AssertionError("clearance "+pitch+"/"+yaw);
            for(int i=0;i<30;i++) {
                rig.linger(.05,point,point,(a,b)->a.add(b.subtract(a).normalize().scale(1.5)));
                if (rig.camera().distanceTo(point)>1.10001) throw new AssertionError("linger clip");
            }
            rig.follow(3L,.016,point,view,view.scale(100),1,(a,b)->a.add(b.subtract(a).normalize().scale(.1)));
            if (rig.camera().distanceTo(point)>.1) throw new AssertionError("near wall penetration");
            n++;
        }
        System.out.println("PASS: local lift, ray clearance, close wall and 30-frame blast hold over "+n+" pitch/yaw combinations");
    }
    public static void main(String[] a){
        checkTerrain();
        List<double[]> now=NewCam.drive();
        int checks=0;double moved=0,worstStep=0;
        for(int i=0;i<now.size()-1;i++){double[] y=now.get(i);
            for(double v:y){if(Double.isNaN(v)&&i<5)continue;if(Double.isInfinite(v))throw new AssertionError("frame "+i+" infinite");checks++;}
            if(i>0){double[] q=now.get(i-1);moved+=Math.abs(y[0]-q[0])+Math.abs(y[1]-q[1])+Math.abs(y[2]-q[2]);
                // camera relative to the chased point: rigid chase, so only heading / orbit / zoom / clip move it
                double st=Double.isNaN(y[5])||Double.isNaN(q[5])?0:Math.abs((y[0]-y[5])-(q[0]-q[5]))+Math.abs((y[1]-y[6])-(q[1]-q[6]))+Math.abs((y[2]-y[7])-(q[2]-q[7]));
                if(System.getenv("WDEBUG")!=null&&st>3)System.out.println("rel step f="+i+" "+st);
                boolean scripted=i==40||i==41||i==100||i==101;   // scripted mouse flicks (1:1 by design) and a ceiling appearing over the round (clip pulls in at once)
                if(!scripted&&y[8]==0)worstStep=Math.max(worstStep,st);}}
        if(moved<1000)throw new AssertionError("scenario must move the camera: "+moved);
        double[] last=now.get(now.size()-1);
        if(last[0]<50||last[1]<20)throw new AssertionError("terrain clip hits must be exercised: "+Arrays.toString(last));
        if(worstStep>3)throw new AssertionError("camera moved "+worstStep+" blocks relative to the round in one frame outside scripted input");
        System.out.println("PASS: "+checks+" finite camera values over "+(now.size()-1)+" frames, terrain clip exercised, largest camera-vs-round step "+String.format(java.util.Locale.ROOT,"%.1f",worstStep)+" blocks (WCAM-3 rig; old-controller equivalence retired)");
    }
}
'''

REPLAY_PROBE = r'''
package com.yourname.radaraddon.client.observer;
import com.yourname.radaraddon.client.observer.replay.*;import net.minecraft.world.phys.Vec3;import java.util.*;
public class ReplayChaseCheck {
    static int checks;static void ok(boolean b,String w){checks++;if(!b)throw new AssertionError(w);}
    static ReplayVec3 v(double x,double y,double z){return new ReplayVec3(x,y,z);}
    static double d(ReplayVec3 a,ReplayVec3 b){return ReplayTrailWindow.distance(a,b);}
    static ReplayBody body(long id){return new ReplayBody(id,"船"+id,10,4,20,2,v(-5,-2,-10),List.of(),true,"");}
    static ReplayPose pose(long id,double x,double y,double z){return new ReplayPose(id,v(x,y,z),v(1,0,0),v(0,1,0),v(0,0,1));}
    static UUID M=new UUID(1,1),N=new UUID(2,2),FAR=new UUID(3,3);
    public static void main(String[] a){
        // straight flight, 100 blocks/s, sampled every 100 ms with stored velocity; vanishes at 1100 ms
        List<ReplayFrame> frames=new ArrayList<>();
        for(int i=0;i<=12;i++){List<ReplayProjectile> shots=new ArrayList<>();List<ReplayVanish> gone=new ArrayList<>();
            if(i<=10)shots.add(new ReplayProjectile(M,"test:missile",v(i*10,80,0),v(100,0,0)));
            if(i==11)gone.add(new ReplayVanish(M,"test:missile",v(100,80,0)));
            double ang=i*.25;if(i>=2&&i<=8)shots.add(new ReplayProjectile(N,"test:missile",v(200*Math.cos(ang),80,200*Math.sin(ang)),v(-200*2.5*Math.sin(ang),0,200*2.5*Math.cos(ang))));
            if(i>=4&&i<=6)shots.add(new ReplayProjectile(FAR,"test:shell",v(5000,80,5000),v(0,0,0)));
            frames.add(new ReplayFrame(i*100L,List.of(pose(7,0,80,0),pose(9,600,80,0)),shots,gone));}
        ReplayClip clip=new ReplayClip(3,"minecraft:overworld",1,"stop",List.of(body(7),body(9)),frames,"");
        ReplayMunitionTrack t=ReplayMunitionTrack.of(clip,M);
        ok(t.startTime()==0&&t.endTime()==1100&&t.end().equals(v(100,80,0)),"track spans to the vanish event at its last seen point");
        for(int ms=0;ms<1000;ms+=7)ok(d(t.position(ms),v(ms/10.0,80,0))<1e-9,"constant velocity Hermite is exact at "+ms);
        for(int i=0;i<=10;i++)ok(t.position(i*100).equals(v(i*10,80,0)),"passes through every sample");
        ok(t.position(1050).equals(v(100,80,0))&&t.position(5000).equals(v(100,80,0)),"after the last sample it holds the end, no extrapolation");
        ok(t.position(-50).equals(v(0,80,0)),"before launch clamps to the first sample");
        ReplayMunitionTrack curve=ReplayMunitionTrack.of(clip,N);double hermite=0,linear=0;
        for(int ms=205;ms<800;ms+=10){double ang=ms/100.0*.25;ReplayVec3 truth=v(200*Math.cos(ang),80,200*Math.sin(ang));hermite=Math.max(hermite,d(curve.position(ms),truth));
            int i=ms/100;double s=(ms-i*100)/100.0;ReplayVec3 p0=v(200*Math.cos(i*.25),80,200*Math.sin(i*.25)),p1=v(200*Math.cos((i+1)*.25),80,200*Math.sin((i+1)*.25));
            linear=Math.max(linear,d(v(p0.x()+(p1.x()-p0.x())*s,80,p0.z()+(p1.z()-p0.z())*s),truth));}
        ok(hermite<linear/20&&hermite<0.05,"Hermite with stored velocity follows a turn far closer than straight segments: "+hermite+" vs "+linear);
        // gaps are held, not invented
        List<ReplayFrame> gap=List.of(new ReplayFrame(0,List.of(),List.of(new ReplayProjectile(M,"k",v(0,0,0)))),new ReplayFrame(100,List.of(),List.of(new ReplayProjectile(M,"k",v(10,0,0)))),
                new ReplayFrame(600,List.of(),List.of(new ReplayProjectile(M,"k",v(60,0,0)))),new ReplayFrame(700,List.of(),List.of(new ReplayProjectile(M,"k",v(70,0,0)))));
        ReplayMunitionTrack g=ReplayMunitionTrack.of(new ReplayClip(2,"minecraft:overworld",1,"",List.of(),gap,""),M);
        ok(g.position(300).equals(v(10,0,0))&&g.velocity(300).equals(v(0,0,0)),"across a >250 ms gap the last sample is held");
        ok(Math.abs(g.velocity(50).x()-100)<1e-9&&Math.abs(g.position(50).x()-5)<1e-9,"v2 track: Catmull-Rom/one-sided tangents give 100 blocks/s");
        ok(g.endTime()==700,"v2 track ends at its last sample");
        ok(ReplayMunitionTrack.of(clip,new UUID(9,9))==null,"unknown id has no track");
        // replay chase: follow, 2 s linger, return to the launching vehicle
        ReplayChase chase=new ReplayChase();ok(chase.follow(clip,M)&&chase.launcher()==7,"launcher = vehicle whose box (+8) holds the first sample");
        long now=1_000_000_000L;int state=0;
        for(double ms=0;ms<1100;ms+=16){now+=16_000_000L;state=chase.update(ms,1,.016,now);ok(state==ReplayChase.FOLLOWING,"following before the end");
            Vec3 cam=chase.camera(),look=chase.lookAt();ok(cam!=null&&look!=null,"pose every frame");
            if(ms>600){ReplayVec3 p=t.position(ms);ok(cam.x<p.x()-5&&Math.abs(cam.z-p.z())<(ms>900?0.2:1.5),"camera stays astern of the round: "+ms+" "+cam.x+","+cam.z);ok(look.x>p.x(),"looks ahead along the flight");}}
        Vec3 heldLook=null;
        for(double ms=1100;ms<3100;ms+=16){now+=16_000_000L;state=chase.update(ms,1,.016,now);ok(state==ReplayChase.LINGER,"lingers 2 s of replay time at "+ms);
            ok(chase.lookAt().x==100&&chase.lookAt().y==80,"linger keeps the end point centred");}
        state=chase.update(3100,1,.016,now+16_000_000L);ok(state==ReplayChase.RETURN&&chase.launcher()==7,"after 2 s: back to the launching vehicle");
        ok(chase.update(1100,0,.016,now)==ReplayChase.LINGER,"paused at the end keeps lingering (replay time, not wall time)");
        ok(chase.update(-1,1,.016,now)==ReplayChase.BEFORE,"seeking before launch ends the follow");
        ReplayChase far=new ReplayChase();ok(far.follow(clip,FAR)&&far.launcher()==0,"no vehicle near the first sample: launcher unknown");
        ok(far.update(600+2000,1,.016,now)==ReplayChase.HOLD,"unknown launcher: stays on the end point");
        ok(ReplayChase.newest(clip,5).equals(FAR),"V picks the latest first sighting in flight");
        ok(ReplayChase.newest(clip,1).equals(M),"only one in flight");ok(ReplayChase.newest(clip,12)==null,"nothing in flight");
        UUID first=ReplayChase.next(clip,5,null),second=ReplayChase.next(clip,5,first),third=ReplayChase.next(clip,5,second);
        ok(!first.equals(second)&&!second.equals(third)&&ReplayChase.next(clip,5,third).equals(first),"Tab cycles all three in flight and wraps");
        System.out.println("PASS: "+checks+" replay munition track/follow checks (production Java; GL drawing NOT_RUN)");
    }
}
'''


def method_block(text, signature):
    start = text.index(signature)
    depth, i = 0, text.index("{", start)
    while True:
        c = text[i]
        if c == "{":
            depth += 1
        elif c == "}":
            depth -= 1
            if depth == 0:
                return text[start:i + 1]
        i += 1


def follow_code(text):
    parts = [method_block(text, "    public static void orbitMouse(double dYaw, double dPitch) {"),
             method_block(text, "    private static void computeFollowCamera(float pt) {"),
             method_block(text, "    private static void setFollowPose(Vec3 cam, Vec3 look) {")]
    return "\n".join(parts).replace("System.nanoTime()", "Clock.now()")


def harness(name, fields, code):
    return ("package com.yourname.radaraddon.client;\nimport net.minecraft.client.Minecraft;import net.minecraft.client.multiplayer.ClientLevel;"
            "import net.minecraft.util.Mth;import net.minecraft.world.entity.Entity;import net.minecraft.world.phys.Vec3;import java.util.*;\n"
            f"public class {name} {{\n{fields}\n{code}\n{DRIVER}\n}}\n")


def main():
    javac, java = java_tools()
    new = (ROOT / CONTROLLER).read_text(encoding="utf-8")
    assert "RIG.follow(" in new, "controller uses the shared rig"
    with tempfile.TemporaryDirectory(prefix="weapon-chase-") as temp:
        work = Path(temp)
        files = []
        for name, body in STUBS.items():
            path = work / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(body, encoding="utf-8")
            files.append(path)
        for name, fields, text in (("NewCam", FIELDS_NEW, new),):
            path = work / f"com/yourname/radaraddon/client/{name}.java"
            path.write_text(harness(name, fields, follow_code(text)), encoding="utf-8")
            files.append(path)
        (work / "EquivalenceCheck.java").write_text(EQUIV_MAIN, encoding="utf-8")
        (work / "ReplayChaseCheck.java").write_text(REPLAY_PROBE, encoding="utf-8")
        replay = JAVA / "client/observer/replay"
        production = [JAVA / "client/WeaponChaseRig.java", JAVA / "client/observer/ReplayChase.java"]
        production += [p for p in replay.glob("*.java") if p.name not in {"ReplayRecorder.java", "ReplayBodyCapture.java", "ReplayAppearanceCapture.java", "ReplayFeed.java"}]
        production += [JAVA / 'observer/ReplayCombatEvent.java', JAVA / "gps/GpsTileCodec.java", JAVA / "gps/GpsTileData.java", JAVA / "gps/GpsWorldProfile.java"]
        classes = work / "classes"
        classes.mkdir()
        subprocess.run([javac, "-encoding", "UTF-8", "-d", str(classes), *map(str, files + production),
                        str(work / "EquivalenceCheck.java"), str(work / "ReplayChaseCheck.java")], check=True)
        subprocess.run([java, "-cp", str(classes), "com.yourname.radaraddon.client.EquivalenceCheck"], check=True)
        subprocess.run([java, "-cp", str(classes), "com.yourname.radaraddon.client.observer.ReplayChaseCheck"], check=True)


if __name__ == "__main__":
    main()
