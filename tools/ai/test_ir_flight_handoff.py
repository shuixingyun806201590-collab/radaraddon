#!/usr/bin/env python3
"""Replay the actual rack capture -> PendingPgBind -> IrSeekerFlight.tick -> NBT path.

Minecraft/VS storage, flight motion and contact are boundary fixtures. The full
production flight class, scan, lock logic, specification and state store compile
and execute; this is a state/observation regression, not a live hit test.
"""
import argparse
from pathlib import Path
from test_ir_moving_scene import LOCAL, MC, P, SERVER, STUBS, run_fixture, stub
from test_ir_rack_probe import extend_stub, use_air_classifier


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source-root", type=Path, default=LOCAL.parents[1])
    root = parser.parse_args().source_root
    classifier = use_air_classifier()
    STUBS.pop(P.replace(".", "/") + "guidance/aam/AamKind.java")
    extend_stub(MC+"world.level.Level", "public boolean isClientSide; public boolean isClientSide(){return isClientSide;}")
    extend_stub(MC+"core.BlockPos", "public static final BlockPos ZERO=new BlockPos();")
    # Replace the common tag fixture so the real cue and flight store persist state across ticks.
    stub(MC+"nbt.CompoundTag", """class $ {
        private final Map<String,Object> values=new HashMap<>();
        public void putInt(String k,int v){values.put(k,v);} public void putLong(String k,long v){values.put(k,v);}
        public void putDouble(String k,double v){values.put(k,v);} public void putUUID(String k,UUID v){values.put(k,v);}
        public void putBoolean(String k,boolean v){values.put(k,v);} public void putString(String k,String v){values.put(k,v);}
        public boolean contains(String k){return values.containsKey(k);} public void remove(String k){values.remove(k);}
        public boolean hasUUID(String k){return values.get(k) instanceof UUID;} public UUID getUUID(String k){return (UUID)values.get(k);}
        public int getInt(String k){return values.get(k) instanceof Number n?n.intValue():0;}
        public long getLong(String k){return values.get(k) instanceof Number n?n.longValue():0;}
        public double getDouble(String k){return values.get(k) instanceof Number n?n.doubleValue():0;}
        public boolean getBoolean(String k){return Boolean.TRUE.equals(values.get(k));}
        public String getString(String k){return values.get(k) instanceof String s?s:"";}
    }""")
    stub(MC+"world.entity.Entity", """class $ {
        private static long ids; public int tickCount=3; public ServerLevel world;
        public Vec3 pos=Vec3.ZERO,velocity=new Vec3(0,0,1); public boolean alive=true;
        private final UUID id=new UUID(0,++ids); private final net.minecraft.nbt.CompoundTag tag=new net.minecraft.nbt.CompoundTag();
        public Level level(){return world;} public UUID getUUID(){return id;}
        public net.minecraft.nbt.CompoundTag getPersistentData(){return tag;}
        public Vec3 position(){return pos;} public Vec3 getDeltaMovement(){return velocity;}
        public void setPos(double x,double y,double z){pos=new Vec3(x,y,z);}
        public boolean isAlive(){return alive;} public boolean isRemoved(){return !alive;}
        public float getBbHeight(){return 1;} public AABB getBoundingBox(){return new AABB(pos,pos);}
    }""")
    extend_stub(SERVER+"ServerLevel", "public net.minecraft.world.entity.Entity getEntity(UUID id){return null;}")
    extend_stub(MC+"world.phys.AABB", "public static AABB ofSize(Vec3 p,double x,double y,double z){return new AABB(p.add(-x/2,-y/2,-z/2),p.add(x/2,y/2,z/2));}")
    extend_stub(P+"vs2.VsPhysics", "public static Object shipById(Level l,long id){return loadedShipById(l,id);}")
    extend_stub(P+"fleet.FleetRound", "public boolean sam(){return false;}")
    stub(P+"fleet.FleetCruisemissileEntity", "class $ extends net.minecraft.world.entity.Entity {public FleetRound round(){return new FleetRound();}}")
    stub(P+"BreadMissileVsSafety", """class $ {
        public static long launchShipId(net.minecraft.world.entity.Entity e){return e.getPersistentData().getLong("test_launch_ship");}
        public static void rememberLaunchContext(net.minecraft.world.entity.Entity e){}
        public static boolean fuzeTargetOk(net.minecraft.world.entity.Entity e,long ship){return ship!=launchShipId(e);}
    }""")
    stub(P+"AamDropSafe", """class $ {
        public static boolean inFreefall(net.minecraft.world.entity.Entity e){return false;}
        public static boolean isDud(net.minecraft.world.entity.Entity e){return false;}
        public static Vec3 getLaunchDir(net.minecraft.world.entity.Entity e){return e.getDeltaMovement().normalize();}
    }""")
    stub(P+"eo.OpticalWeaponService", "class $ {public static boolean owns(Object e){return false;}}")
    stub(P+"crew.CrewIrService", "class $ {public static boolean acceptsBind(Object e){return true;}}")
    stub(P+"airborne.AirbornePgBoard", "class $ {public static void applyGps(Object e,Vec3 p){}}")
    stub(P+"MissileGuidanceSystem", """class $ {
        public static void queueLaunchInertia(Object e){}
        public static void register(net.minecraft.world.entity.Entity e,long ship){com.yourname.radaraddon.guidance.ir.IrSeekerFlight.cue(e,ship);}
        public static void releaseToBreadGps(Object e){}
        public static Vec3 computeInterceptPoint(Vec3 p,double speed,Vec3 target,Vec3 v){return target;}
        public static void explodeNow(net.minecraft.world.entity.Entity e,ServerLevel l){e.alive=false;}
    }""")
    stub(P+"MissileFlightProfile", "class $ {}")
    stub(P+"MissileFlightProfiles", "class $ {public static MissileFlightProfile forEntity(Object e){return new MissileFlightProfile();}}")
    stub(P+"MissileDynamics", "class $ {public static double availableG(Object e,MissileFlightProfile f,double s,boolean terminal,boolean ai){return 1;}}")
    stub(P+"flight.MissileTuning", "class $ {public static double scale=2.5;public static MissileTuning get(Object e){return new MissileTuning();}public double speed(){return scale;}}")
    stub(P+"flight.MunitionKinematics", """class $ {
        public static Vec3 worldPos(net.minecraft.world.entity.Entity e){return e.position();}
        public static Vec3 worldDelta(net.minecraft.world.entity.Entity e){return e.getDeltaMovement();}
    }""")
    stub(P+"flight.FlightPublisher", """class $ {
        public static int steerCalls,holdCalls;
        public static void applyPending(Object e){} public static void hold(Object e){holdCalls++;}
        public static boolean steer(Object e,Vec3 d,com.yourname.radaraddon.MissileFlightProfile f,boolean terminal,double dist){steerCalls++;return true;}
    }""")
    stub(P+"guidance.MissileSeekerRuntime", "class $ {public static final double TERMINAL_RANGE=300;}")
    stub(P+"guidance.LaserSpotGuidance", "class $ {public static final String NBT_FROM_POD=\"test_pod\";}")
    stub(P+"guidance.ProportionalNavCmd", "record $(Vec3 desiredDir) {}")
    stub(P+"guidance.ProportionalNav", "class $ {public static ProportionalNavCmd compute(Vec3 p,Vec3 v,Vec3 target,Vec3 tv,Vec3 old,boolean b,Vec3 intercept){return new ProportionalNavCmd(target.subtract(p).normalize());}}")
    stub(P+"guidance.SeekerGLimit", """class $ {
        public static boolean isAi(Object e){return false;} public static boolean saturated(ProportionalNavCmd c,double g){return false;}
        public static ProportionalNavCmd clamp(ProportionalNavCmd c,double s,double g){return c;}
    }""")
    stub(P+"guidance.SeekerBrain", "class $ {public static void markG(Object e,boolean b){}}")
    stub(P+"guidance.ir.AiIrGuidance", """class $ {
        public static boolean owns(Object e){return false;}
        public static IrSeekerStep sample(ServerLevel l,Object e,Vec3 p,IrSeekerState s,IrSeekerSpec spec){throw new AssertionError("player path required");}
    }""")
    stub(P+"guidance.ir.IrFlightDiagnostics", """class $ {
        public static void sample(Object e,IrSeekerState s,Vec3 v){}
        public static void waiting(net.minecraft.world.entity.Entity e,String reason){}
        public static void result(net.minecraft.world.entity.Entity e,String reason,IrSeekerState s,long ship,double distance){}
    }""")
    extend_stub(P+"guidance.aam.AamSeekerLogic", "public static boolean isStillIlluminated(ServerLevel l,long ship){return false;}")
    stub(P+"campaign.PlayerAirFuze", "class $ {public static void discountFlares(ServerLevel l,Object e,List<com.yourname.radaraddon.guidance.ir.IrHeatSource> h){}}")
    stub(P+"campaign.CampaignCollision", """class $ {
        public record Hit(CampaignUnit unit){} public static Hit trace(ServerLevel l,Vec3 p,Vec3 q){return null;}
        public static void commit(ServerLevel l,UUID id,CampaignUnit u,double damage,UUID owner){}
    }""")
    stub(P+"munition.runtime.MunitionRuntime", "class $ {public static boolean managed(Object e){return false;}}")
    stub(P+"heliircm.HeliIrcmService", "class $ {public static Vec3 offsetAim(ServerLevel l,long ship,UUID id,Vec3 p,Vec3 target){return target;}}")
    stub(P+"vs2.ShipAimContact", "class $ {public static boolean placeAtDirectContact(ServerLevel l,Object e,long ship){return false;}}")
    stub(P+"vs2.ShipHullRange", "class $ {public static double toHull(ServerLevel l,long ship,Vec3 p,double r){return Double.MAX_VALUE;}}")
    return run_fixture(root, "IrFlightHandoffChecks", [
        "guidance/ir/IrSeekerFlight.java", "guidance/ir/IrSeekerStore.java",
        "airborne/PendingPgBind.java", "guidance/aam/IrLaunchReceipt.java",
        "guidance/aam/AamKind.java", *classifier])


if __name__ == "__main__":
    raise SystemExit(main())
