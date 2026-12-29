#!/usr/bin/env python3
"""Replay real IR ticks and legacy flight integration with a fixed world observation.

Uses production PN, G limits, profiles, tuning, publisher, coordinate adapter and
the unchanged legacy methods from FlightKernelWork. Engine state, world/VS and
collision are fixtures; the sealed loader and unused rigid-body API are omitted.
"""
import re
import test_ir_flight_handoff as handoff
from test_ir_moving_scene import MC, P, SERVER, STUBS, method, stub
from test_ir_rack_handoff import extend_stub

base_runner = handoff.run_fixture


def run_terminal(root, main_class, extra_sources):
    src=root/"src/main/java/com/yourname/radaraddon"
    real=["guidance/ProportionalNav.java", "guidance/ProportionalNavCmd.java", "guidance/SeekerGLimit.java",
          "MissileDynamics.java", "MissileFlightProfile.java", "MissileFlightProfiles.java",
          "flight/FlightPublisher.java", "flight/MunitionKinematics.java", "flight/MissileTuning.java",
          "flight/MissileFlightScale.java", "flight/FlightSample.java", "flight/FlightWrite.java",
          "flight/FlightAeroCoeff.java", "flight/FlightCore.java", "flight/FlightStepGuard.java",
          "combat/CombatRangeConfig.java"]
    for path in real:
        STUBS.pop(P.replace(".","/")+path,None)
    extend_stub(MC+"world.phys.Vec3", "public Vec3 cross(Vec3 v){return new Vec3(y*v.z-z*v.y,z*v.x-x*v.z,x*v.y-y*v.x);}")
    extend_stub(MC+"world.level.Level", "public long getGameTime(){return 0;}")
    extend_stub(MC+"world.entity.Entity", """
        public boolean hasImpulse,noGravity;
        public double getX(){return pos.x;} public double getY(){return pos.y;} public double getZ(){return pos.z;}
        public int getId(){return (int)getUUID().getLeastSignificantBits();}
        public void setDeltaMovement(Vec3 v){velocity=v;}
        public void setDeltaMovement(double x,double y,double z){velocity=new Vec3(x,y,z);}
        public void setNoGravity(boolean value){noGravity=value;} public Vec3 getLookAngle(){return velocity.normalize();}
    """)
    extend_stub(MC+"util.Mth", "public static double clamp(double n,double lo,double hi){return Math.max(lo,Math.min(hi,n));}")
    extend_stub(SERVER+"ServerLevel", "public ServerLevel getServer(){return this;}public boolean isSameThread(){return true;}")
    extend_stub(P+"BreadMissileVsSafety", """
        public static double launchSpeedStackBpt(Object e){return 0;}
        public static void alignLookToDir(Object e,Vec3 d,boolean b){}
    """)
    extend_stub(P+"vs2.VS2ReflectionHelper", """
        public static boolean isOfficialShipyardChunk(Level l,int x,int z){return false;}
        public static Vec3 transformDirectionToWorld(Object ship,Vec3 v){return v;}
        public static Vec3 worldPosToShipyard(Object ship,double x,double y,double z){return new Vec3(x,y,z);}
    """)
    extend_stub(P+"fleet.FleetRound", "public com.yourname.radaraddon.MissileFlightProfile profile(){return null;}")
    stub(P+"fleet.FleetFlight", "class $ {public static Vec3 departureDirection(Object e,Vec3 dir){return dir;}}")
    stub(P+"deadlystrike.FoxGuideLog", "class $ {public static void emit(String a,String b,String c,String d){}}")
    stub(P+"debug.TickOccupancyProbe", "class $ {public static void noteFlight(long t,int n,String s){}}")
    stub(P+"guidance.GuidanceContract", "class $ {public static final String NBT_OWNS=\"test_guidance\",NBT_CONTRACT=\"test_contract\";}")
    stub(P+"guidance.AgmFamily", "class $ {public static boolean topAttack(String name){return false;}}")
    stub(P+"ordnance.OrdinanceBallisticFlight", "class $ {public static final double HIGH_MAX=18;}")
    stub(P+"ordnance.OrdinanceMissileEntity", "class $ extends net.minecraft.world.entity.Entity {}")
    stub(P+"bread.entity.PortableantimissilemissiletansheEntity", "class $ extends net.minecraft.world.entity.Entity {}")
    stub(P+"bread.entity.Closemissile2ProbeEntity", "class $ extends net.minecraft.world.entity.Entity {}")
    stub(P+"munition.MissileBurnout", """class $ {
        public static boolean applies(Object e){return true;} public static boolean inWetAscent(Object e){return false;}
        public static boolean engineOn(net.minecraft.world.entity.Entity e){return !e.getPersistentData().getBoolean("test_cut");}
        public static int engineTicks(net.minecraft.world.entity.Entity e){return e.tickCount;}
        public static double turnScale(Object e){return 1;}
        public static boolean wantsGravity(net.minecraft.world.entity.Entity e){return e.getPersistentData().getBoolean("test_cut");}
        public static double coastSpeedCap(net.minecraft.world.entity.Entity e){return e.getDeltaMovement().length();}
        public static void captureCoastSpeed(Object e){}
        public static void cutMotor(net.minecraft.world.entity.Entity e){e.getPersistentData().putBoolean("test_cut",true);}
    }""")
    stub(P+"flight.MissileTuningData", """class $ {
        public static MissileFlightScale value=MissileFlightScale.WORLD_DEFAULT;
        public static MissileTuningData get(ServerLevel l){return new MissileTuningData();}
        public MissileFlightScale scale(){return value;}
    }""")
    stub(P+"flight.FlightBank", """class $ {
        public int drain(){return 0;}public void offer(FlightSample sample){}
        public FlightWrite takeFresh(long a,long b,long tick){return null;}
    }""")
    # Exact legacy implementation from source, without loading the unrelated rigid assembly API.
    kernel=(src/"flight/FlightKernelWork.java").read_text()
    legacy=kernel[kernel.index("    public static FlightWrite integrate("):]
    STUBS[P.replace(".","/")+"flight/FlightKernelWork.java"]=(
        "package com.yourname.radaraddon.flight; public final class FlightKernelWork {"
        "private static final double TICK_SECONDS=0.05;\n"+legacy)
    stub(P+"flight.FlightKernel", "class $ {public static FlightWrite integrate(FlightSample s,int n){return FlightKernelWork.integrate(s,n);}}")
    # Record the exact point the real private steer() sends to the real interception calculation.
    mgs=(src/"MissileGuidanceSystem.java").read_text()
    intercept=method(mgs,"public static Vec3 computeInterceptPoint(")
    intercept=intercept.replace("{","{lastTarget=targetPos;",1)
    path=P.replace(".","/")+"MissileGuidanceSystem.java"
    old=method(STUBS[path],"public static Vec3 computeInterceptPoint(")
    STUBS[path]=STUBS[path].replace(old,intercept)
    lead=re.search(r"LEAD_MAX_SECONDS\s*=\s*([^;]+);",mgs).group(1)
    extend_stub(P+"MissileGuidanceSystem", "public static Vec3 lastTarget;public static final double LEAD_MAX_SECONDS="+lead+";")
    stub(P+"munition.runtime.MunitionRuntime", "class $ {public static boolean managed(net.minecraft.world.entity.Entity e){return e.getPersistentData().getBoolean(\"test_managed\");}}")
    stub(P+"munition.runtime.CloseMissileCommand", "class $ {public static Vec3 last;public static void offer(Object e,Vec3 d){last=d;}}")
    # The actual scene still ranks and follows flares; only its external collection is controllable.
    stub(P+"guidance.aam.DecoyCloudIndex", "class $ {public static List<DecoySim> flares=List.of();public static List<DecoySim> query(Level l,Vec3 p,double r,int t){return flares;}}")
    stub(P+"guidance.aam.DecoySim", """class $ {public int age=4;public long launchShip,id=91;
        public Vec3 point=Vec3.ZERO,velocity=Vec3.ZERO;
        public long id(){return id;}public Vec3 pos(){return point;}public Vec3 vel(){return velocity;}
    }""")
    return base_runner(root,"IrTerminalObservationChecks",[*extra_sources,*real])


if __name__ == "__main__":
    handoff.run_fixture=run_terminal
    raise SystemExit(handoff.main())
