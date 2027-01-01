"""Compile the actual damage, emergency, smoke and servo decisions against a headless seat."""
from pathlib import Path
import subprocess
import tempfile

CRAFT = Path(__file__).resolve().parents[2] / "src/main/java/com/yourname/radaraddon/testflight/craft"


def section(name, begin, end):
    text = (CRAFT / (name + ".java")).read_text(encoding="utf8")
    i = text.index(begin)
    return text[i:text.index(end, i)]


JAVA = """
package com.yourname.radaraddon.testflight.craft;
import java.util.*;
import static com.yourname.radaraddon.testflight.craft.FlightLaw.*;

class CraftLease {
    final long shipId=1;
    final Object ship=new Object();
    final UUID seat=UUID.randomUUID();
    final Level origin=new Level();
    final DistressWindow distress=new DistressWindow();
    final AirframeHealth health=AirframeHealth.board(shipId,1000);
    UUID damageOwner;
    long damageSource;
    final CraftRateServo pitchServo=new CraftRateServo(),rollServo=new CraftRateServo(),yawServo=new CraftRateServo();
    final PropellerEngine engine=new PropellerEngine();
    double yawKey; boolean manual;
    boolean flightSeat=true,airborne,controlsLost;
    long graceUntil,smokeAfter;
    ServerPlayer bus,plane=new ServerPlayer(this);
    Vec lastSeatPoint,lastSmoke;
    @trim@
}
class Level {
    long now;
    long getGameTime(){return now;}
    boolean hasChunkAt(Object pos){return true;}
    List<ServerPlayer> players(){return List.of();}
}
class ServerPlayer {
    CraftLease lease; boolean seated=true; int messages;
    ServerPlayer(CraftLease s){lease=s;}
    Level serverLevel(){return lease.origin;}
    boolean isAlive(){return true;}
    boolean isSpectator(){return false;}
    ServerPlayer getVehicle(){return seated?this:null;}
    UUID getUUID(){return lease.seat;}
    void stopRiding(){seated=false;}
    void displayClientMessage(String text,boolean bar){messages++;}
    boolean isRemoved(){return true;}
    Object getBlockPos(){return null;}
    void release(){}
}
class Component {static String literal(String text){return text;}}
class Vec {double y; double lengthSqr(){return 0;} double distanceToSqr(Vec v){return 0;}}
class Rate {double y; Rate(double value){y=value;}}
class VsPhysics {
    static double craftAeroResponse(long id,int axis){return 1;}
    static double craftAeroArm(long id,int axis){return 3;}
    static double mass=1000;
    static Object hull;
    static Object loadedShipById(Level l,long id){return hull;}
    static Object shipById(Level l,long id){return hull;}
    static Vec worldPos(Object s){return new Vec();}
    static Vec linearVelocity(Object s){return new Vec();}
    static double inertiaMassOrNaN(Object s){return mass;}
    static Object seatedShip(ServerPlayer p){return hull;}
    static long shipId(Object ship){return 1;}
}
class FlightEffect {
    @smokeID@
    static int segments,alerts,light;
    static void critical(ServerPlayer pilot){alerts++;}
    static void send(Level l,int kind,Vec from,Vec to){
        if(kind==LIGHT_SMOKE){light++;return;}
        if(kind!=5)throw new AssertionError("flame before loss");
        segments++;
    }
}
class HitMarkerServer {
    static int kills;
    static void vehicle(Level l,UUID owner,long source,long target,boolean kill){if(kill)kills++;}
}
class CrashFlight {
    static int records;
    static boolean record(ServerPlayer p,CraftLease s){
        if(!s.health.destroyed())throw new AssertionError("premature record");
        records++; return true;
    }
    static double surface(Level l,Vec p){return 0;}
}
class EjectionSystem {
    static int launches;
    static boolean launch(ServerPlayer p,CraftLease s,boolean auto){
        if(!auto || !p.seated)throw new AssertionError("transfer order");
        launches++;
        return CrashFlight.record(p,s);
    }
    static Vec seatPoint(CraftLease s){return new Vec();}
    static boolean valid(Level l,Vec p){return true;}
    @emergency@
}
class CraftSessions {
    static Map<Long,CraftLease> DEPARTING=new HashMap<>();
    static double gap=30;
    static double clearance(Level l,Object hull){return gap;}
    static void stop(ServerPlayer p){}
    static void park(CraftLease s){}
    static void sync(ServerPlayer p,CraftLease s){}
    static boolean repairReady(ServerPlayer p,CraftLease s){return p.seated && !s.controlsLost && parked(s);}
    static final List<Integer> cues=new ArrayList<>();
    static void repairSound(ServerPlayer p,CraftLease s,int cue){cues.add(cue);}
    @decisions@
    static int checks;
    static void check(boolean ok){if(!ok)throw new AssertionError("case "+checks);checks++;}
    static void eq(double a,double b){check(Math.abs(a-b)<1e-8);}
    static CraftLease fresh(){
        AirframeHealth.clear();
        var s=new CraftLease();
        VsPhysics.hull=s.ship;VsPhysics.mass=1000;
        s.distress.sample(0,1000);
        return s;
    }
    static void hit(CraftLease s,int n){
        s.health.damage(s.origin.now,false,n);
        s.distress.damage(s.origin.now,0);
    }
    public static void main(String[] args){
        var s=fresh();
        for(var axis:List.of(s.pitchServo,s.rollServo,s.yawServo)){
            axis.maneuver(.1,0,.22,1,.42,80,3,15);check(axis.trim()>0);
        }
        s.resetTrim();
        for(var axis:List.of(s.pitchServo,s.rollServo,s.yawServo))eq(axis.trim(),0);
        double last=0;
        for(int i=0;i<100;i++){
            double speed=80,authority=1,yaw=0,sideLimit=1;
            int k=0; var demand=new CraftAxes(0,0,0);
            var w=new Rate(i%2==0?5:-5);
            @yaw@
            @slew@
            if(i==0)eq(s.yawKey,.19);
            check(Math.abs(s.yawKey-last)<=.1900001 && Math.abs(s.yawKey)<=.5000001);
            eq(s.yawServo.trim(),0); last=s.yawKey;
        }
        var p=s.plane;
        s.damageSource=7;
        for(int i=1;i<=25;i++){
            s.origin.now=i;
            hit(s,1);
            VsPhysics.mass-=5;
            check(EjectionSystem.emergency(p,s)==(i==25));
            eq(s.health.hp(),1-.04*i);
            if(i<25)smoke(p,s);
            if(i<15){eq(s.health.thrustScale(),1);check(FlightEffect.segments==0);}
            else if(i<25)check(s.health.thrustScale()>=.55 && s.health.thrustScale()<=.75);
        }
        check(FlightEffect.light==2 && FlightEffect.segments==5 && p.messages==1);
        check(FlightEffect.alerts==1 && !s.health.alertDue(50) && s.health.alertDue(200));
        check(EjectionSystem.launches==1 && CrashFlight.records==1 && HitMarkerServer.kills==1);
        s=fresh();hit(s,10);s.health.damage(0,true,.18);
        s.health.sample(3,820,false);eq(s.health.hp(),.60);
        check(AirframeHealth.board(1,820)==s.health);eq(s.health.hp(),.60);
        s.health.sample(10,865,true);eq(s.health.hp(),.60);
        s.health.sample(11,900,false);eq(s.health.hp(),.60);
        s.health.sample(12,500,false);eq(s.health.hp(),.60);
        s.health.damage(20,true,.315);check(s.health.destroyed());
        AirframeHealth.forget(1);eq(AirframeHealth.board(1,500).hp(),1);
        s=fresh();hit(s,1);VsPhysics.mass=550;check(EjectionSystem.emergency(s.plane,s));
        check(EjectionSystem.launches==2);
        s=fresh();s.controlsLost=true;check(!EjectionSystem.emergency(s.plane,s));
        hit(s,1);check(EjectionSystem.emergency(s.plane,s));check(EjectionSystem.launches==3);
        s=fresh();s.bus=s.plane;hit(s,1);check(EjectionSystem.emergency(s.plane,s));
        check(EjectionSystem.launches==4);
        s=fresh();gap=0;s.damageSource=7;hit(s,25);check(!EjectionSystem.emergency(s.plane,s));
        check(HitMarkerServer.kills==1);
        check(s.plane.seated && s.health.disabled() && !s.health.crashed() && !s.engine.on());
        check(EjectionSystem.launches==4 && CrashFlight.records==4);
        for(int i=1;i<250;i++){
            s.origin.now=i;
            check(!EjectionSystem.emergency(s.plane,s));
            if(i<249)eq(s.health.thrustScale(),0);
        }
        eq(s.health.hp(),1);eq(s.health.thrustScale(),1);
        check(cues.size()==11 && cues.get(0)==AirframeHealth.START && cues.get(10)==AirframeHealth.END);
        check(EjectionSystem.launches==4 && CrashFlight.records==4);
        s=fresh();gap=30;check(fatal(s.plane,s,true));check(!s.plane.seated && EjectionSystem.launches==4);
        s=fresh();s.distress.damage(1,0);check(s.distress.sample(7,450));
        s=fresh();s.distress.damage(1,0);check(!s.distress.sample(9,450));
        System.out.println("PASS flight damage "+checks+" checks, heavy=15, smoke=5, fatal=25, releases=4 air/1 impact, parked=1 repaired");
    }
}
"""


def main():
    text = JAVA.replace("@trim@", section("CraftLease", "void resetTrim", "    CraftLease(ServerPlayer"))
    text = text.replace("@emergency@", section("EjectionSystem", "static boolean emergency", "    private static Vec3"))
    text = text.replace("@decisions@", section("CraftSessions", "static boolean airborne", "    private static void align"))
    text = text.replace("@smokeID@", section("FlightEffect", "public static final int LAUNCH", "    public static final double RANGE"))
    text = text.replace("@yaw@", section("FlightDrive", "yaw=-s.yawServo", "\n        }"))
    text = text.replace("@slew@", section("FlightDrive", "double yawStep", "        s.frame=new CraftFrame"))
    assert "s.resetTrim();" in section("CraftSessions", "if(altered){", "if(rig!=null){")
    classes = ("PropellerEngine", "AirframeHealth", "DistressWindow", "CraftRateServo", "CraftMix", "CraftFrame", "CraftAxes", "FlightLaw")
    with tempfile.TemporaryDirectory() as out:
        src = Path(out) / "CraftSessions.java"
        src.write_text(text, encoding="utf8")
        subprocess.run(["javac", "-J-Xmx128m", "-encoding", "UTF-8", "-proc:none", "-d", out, src,
                        *(CRAFT / (name + ".java") for name in classes)], check=True)
        subprocess.run(["java", "-Xmx96m", "-cp", out, "com.yourname.radaraddon.testflight.craft.CraftSessions"], check=True)


if __name__ == "__main__":
    main()
