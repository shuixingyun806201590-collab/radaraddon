#!/usr/bin/env python3
"""Execute production VS test-flight physics and CC modifier callbacks against explicit API fixtures.

This is a Java 17-targeted, partial source compilation, NOT a Forge/VS runtime or mixin-weaving test.
The actual Inducer/Target/Inertia/Math/ReflectCache/Mixin files are compiled unchanged. Only the
named VsPhysics facade methods are extracted verbatim into a small fixture facade. Third-party
types and unrelated EW services are minimal fixtures; their shape is listed in the JSON report.
Two semantic mutants must fail: removing CC's active gate and ignoring heartbeat expiry.
"""
from __future__ import annotations

import argparse
import hashlib
import json
from pathlib import Path
import shutil
import subprocess
import tempfile


PREFIX = "src/main/java/com/yourname/radaraddon/"
PRODUCTION = [
    PREFIX + "vs2/VsTestFlightInducer.java",
    PREFIX + "vs2/VsTestFlightTarget.java",
    PREFIX + "vs2/VsTestFlightInertia.java",
    PREFIX + "vs2/ReflectCache.java",
    PREFIX + "vs2/VsMountedShip.java",
    PREFIX + "testflight/TestFlightMath.java",
    PREFIX + "mixin/controlcraft/MixinPhysShipWrapperForceScale.java",
]
FACADE_METHODS = ["cruise", "cruiseStepsPerSecond", "cruiseStop", "testFlight", "testFlightStop",
                  "testFlightActive", "testFlightError", "clearTestFlights", "testFlightRotation", "seatedShip"]


def extract_method(source: str, name: str) -> str:
    """Use balanced braces from an exact public-static declaration; retain its entire original text."""
    import re
    match = re.search(r"(?m)^\s*public static [^\n{;]*\b" + re.escape(name) + r"\s*\(", source)
    if match is None:
        raise AssertionError(f"Production facade method missing: {name}")
    start = source.index("public static", match.start())
    brace = source.index("{", match.end())
    depth = 1
    end = brace + 1
    # The extracted facade methods contain no brace characters in strings/comments.
    while depth and end < len(source):
        depth += (source[end] == "{") - (source[end] == "}")
        end += 1
    if depth:
        raise AssertionError(f"Unbalanced facade method: {name}")
    return source[start:end]


FIXTURES = {
    "javax/annotation/Nullable.java": """package javax.annotation;
        public @interface Nullable {}""",
    "org/joml/Vector3dc.java": """package org.joml;
        public interface Vector3dc {
          double x(); double y(); double z();
          default double lengthSquared(){return x()*x()+y()*y()+z()*z();}
          default double length(){return Math.hypot(Math.hypot(x(), y()), z());}
        }""",
    "org/joml/Vector3d.java": """package org.joml;
        public class Vector3d implements Vector3dc {
          public double x,y,z;
          public Vector3d(){this(0,0,0);} public Vector3d(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
          public double x(){return x;} public double y(){return y;} public double z(){return z;}
        }""",
    "org/joml/Quaterniondc.java": """package org.joml;
        public interface Quaterniondc {double x(); double y(); double z(); double w();}""",
    "org/joml/Quaterniond.java": """package org.joml;
        public class Quaterniond implements Quaterniondc {
          public double x,y,z,w;
          public Quaterniond(double x,double y,double z,double w){this.x=x;this.y=y;this.z=z;this.w=w;}
          public double x(){return x;} public double y(){return y;} public double z(){return z;} public double w(){return w;}
        }""",
    "org/joml/Matrix3dc.java": """package org.joml;
        public interface Matrix3dc {
          double m00(); double m01(); double m02(); double m10(); double m11(); double m12();
          double m20(); double m21(); double m22();
        }""",
    "net/minecraft/world/phys/Vec3.java": """package net.minecraft.world.phys;
        public class Vec3 {
          public static final Vec3 ZERO=new Vec3(0,0,0); public final double x,y,z;
          public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
        }""",
    "net/minecraft/core/BlockPos.java": """package net.minecraft.core;
        public record BlockPos(int x,int y,int z,boolean shipyard) {}""",
    "net/minecraft/world/level/Level.java": """package net.minecraft.world.level;
        public class Level {
          public final String dimension; public boolean live=true;
          public final java.util.Map<net.minecraft.core.BlockPos,Object> yard=new java.util.HashMap<>();
          public final java.util.Map<Long,Object> loaded=new java.util.HashMap<>();
          public Level(String dimension){this.dimension=dimension;}
        }""",
    "net/minecraft/world/entity/Entity.java": """package net.minecraft.world.entity;
        public class Entity {
          public net.minecraft.world.level.Level world; public Entity vehicle; public boolean removed;
          public net.minecraft.core.BlockPos pos=new net.minecraft.core.BlockPos(1,2,3,false);
          public org.valkyrienskies.core.api.ships.LoadedShip providedShip;
          public Entity(net.minecraft.world.level.Level level){world=level;}
          public net.minecraft.world.level.Level level(){return world;} public Entity getVehicle(){return vehicle;}
          public boolean isRemoved(){return removed;} public net.minecraft.core.BlockPos blockPosition(){return pos;}
        }""",
    "org/slf4j/Logger.java": """package org.slf4j;
        public class Logger { public void warn(String text,Object... args){} }""",
    "org/slf4j/LoggerFactory.java": """package org.slf4j;
        public final class LoggerFactory { public static Logger getLogger(String name){return new Logger();} }""",
    "com/yourname/radaraddon/RadarAddonMod.java": """package com.yourname.radaraddon;
        public final class RadarAddonMod {public static final org.slf4j.Logger LOGGER=new org.slf4j.Logger();}""",
    "org/valkyrienskies/core/api/ships/properties/ShipTransform.java": """package org.valkyrienskies.core.api.ships.properties;
        public interface ShipTransform {
          org.joml.Quaterniondc getShipToWorldRotation(); org.joml.Vector3dc getPositionInWorld();
        }""",
    "org/valkyrienskies/core/api/ships/PhysShip.java": """package org.valkyrienskies.core.api.ships;
        public interface PhysShip {
          boolean isStatic(); org.valkyrienskies.core.api.ships.properties.ShipTransform getTransform();
          void applyInvariantForce(org.joml.Vector3dc force); void applyInvariantTorque(org.joml.Vector3dc torque);
        }""",
    "org/valkyrienskies/core/api/ships/ShipForcesInducer.java": """package org.valkyrienskies.core.api.ships;
        public interface ShipForcesInducer {void applyForces(PhysShip ship);}""",
    "org/valkyrienskies/core/api/ships/LoadedServerShip.java": """package org.valkyrienskies.core.api.ships;
        public interface LoadedServerShip extends LoadedShip {
          long getId(); <T> T getAttachment(Class<T> type); <T> void setAttachment(Class<T> type,T value);
        }""",
    "org/valkyrienskies/core/api/ships/Ship.java": """package org.valkyrienskies.core.api.ships;
        public interface Ship {long getId();}""",
    "org/valkyrienskies/core/api/ships/LoadedShip.java": """package org.valkyrienskies.core.api.ships;
        public interface LoadedShip extends Ship {}""",
    "org/valkyrienskies/mod/common/VSGameUtilsKt.java": """package org.valkyrienskies.mod.common;
        // Fixture for VS's exact loaded return type. Only provider success is emulated here so the
        // actual seatedShip fallback must handle a shipyard seat when this method returns null.
        public final class VSGameUtilsKt {
          public static int queries;
          public static org.valkyrienskies.core.api.ships.LoadedShip getShipMountedTo(net.minecraft.world.entity.Entity rider){
            queries++;
            var seat=rider.getVehicle();return seat==null?null:seat.providedShip;
          }
        }""",
    "com/yourname/radaraddon/vs2/VS2ShipOps.java": """package com.yourname.radaraddon.vs2;
        public final class VS2ShipOps {
          public static Object currentRotation(Object ship){return ship instanceof PhysicsBackendProbe.Body b?b.q:null;}
        }""",
    "com/yourname/radaraddon/vs2/VS2ReflectionHelper.java": """package com.yourname.radaraddon.vs2;
        public final class VS2ReflectionHelper {
          public static Object asLoadedServerShip(Object ship){return ship instanceof org.valkyrienskies.core.api.ships.LoadedServerShip?ship:null;}
        }""",
    "com/yourname/radaraddon/vs2/VsWheelInducer.java": """package com.yourname.radaraddon.vs2;
        public final class VsWheelInducer {
          static org.joml.Vector3dc[] kinematics(org.valkyrienskies.core.api.ships.PhysShip ship){
            return ((PhysicsBackendProbe.Body)ship).motion();
          }
        }""",
    "com/yourname/radaraddon/vs2/VsCruiseInducer.java": """package com.yourname.radaraddon.vs2;
        public final class VsCruiseInducer {
          private boolean on; static final java.util.Map<Object,VsCruiseInducer> ALL=new java.util.IdentityHashMap<>();
          static VsCruiseInducer getOrCreate(Object s){return s==null?null:ALL.computeIfAbsent(s,k->new VsCruiseInducer());}
          static VsCruiseInducer peek(Object s){return ALL.get(s);}
          void set(double x,double z){on=true;} void stop(){on=false;} boolean active(){return on;}
          int stepsLastSecond(){return 60;}
        }""",
    "com/yourname/radaraddon/vs2/ShipQosManager.java": """package com.yourname.radaraddon.vs2;
        public final class ShipQosManager {
          public static final double RUNAWAY_FORCE_MAG=1e30;
          public static final java.util.Set<Long> BLOCKED=java.util.concurrent.ConcurrentHashMap.newKeySet();
          public static boolean shouldBlockForces(long id){return BLOCKED.contains(id);}
          public static boolean isRunawayForce(double f,double m){return false;}
          public static boolean isForceMagnitudeInvalid(double f){return !Double.isFinite(f);}
          public static void ensureAwakeForControl(long id){}
        }""",
    "com/yourname/radaraddon/vs2/FarCoordEntityGuard.java": """package com.yourname.radaraddon.vs2;
        public final class FarCoordEntityGuard {public static boolean isLethalWorldPos(double x,double y,double z){return false;}}""",
    "com/yourname/radaraddon/vs2/PhysicsLoad.java": """package com.yourname.radaraddon.vs2; public enum PhysicsLoad {OK}""",
    "com/yourname/radaraddon/vs2/PhysicsLoadGovernor.java": """package com.yourname.radaraddon.vs2;
        public final class PhysicsLoadGovernor {
          public static boolean isExtremeMode(){return false;} public static PhysicsLoad load(){return PhysicsLoad.OK;}
          public static boolean allowForceThisTick(Object o,long id){return true;} public static double inducerScale(long id){return 1;}
        }""",
    "com/yourname/radaraddon/vs2/ShipForceLedger.java": """package com.yourname.radaraddon.vs2;
        public final class ShipForceLedger {
          public static void beginJavaSample(){} public static void endJavaSampleForce(long i,double m){}
          public static void endJavaSampleTorque(long i,double m){}
        }""",
    "com/yourname/radaraddon/debug/SessionCrashProbe.java": """package com.yourname.radaraddon.debug;
        public final class SessionCrashProbe {
          public static final boolean ON=false;
          public static void emitThrottled(String a,int b,int c,String d,String e,String f,String g){}
        }""",
    "org/spongepowered/asm/mixin/Mixin.java": """package org.spongepowered.asm.mixin;
        public @interface Mixin {Class<?>[] value(); boolean remap() default true;}""",
    "org/spongepowered/asm/mixin/Unique.java": """package org.spongepowered.asm.mixin; public @interface Unique {}""",
    "org/spongepowered/asm/mixin/injection/At.java": """package org.spongepowered.asm.mixin.injection;
        public @interface At {String value();}""",
    "org/spongepowered/asm/mixin/injection/Inject.java": """package org.spongepowered.asm.mixin.injection;
        public @interface Inject {String method(); At at(); boolean remap() default true;}""",
    "org/spongepowered/asm/mixin/injection/ModifyVariable.java": """package org.spongepowered.asm.mixin.injection;
        @java.lang.annotation.Retention(java.lang.annotation.RetentionPolicy.RUNTIME)
        public @interface ModifyVariable {
          String method(); At at(); boolean argsOnly() default false; boolean remap() default true; int ordinal() default -1;
        }""",
    "org/spongepowered/asm/mixin/injection/callback/CallbackInfo.java": """package org.spongepowered.asm.mixin.injection.callback;
        public class CallbackInfo {}""",
    "com/verr1/controlcraft/foundation/vsapi/PhysShipWrapper.java": """package com.verr1.controlcraft.foundation.vsapi;
        // Test-only inheritance lets the ACTUAL production mixin callback run on a wrapper instance.
        // This deliberately does not claim to weave a real third-party record class.
        public class PhysShipWrapper extends com.yourname.radaraddon.mixin.controlcraft.MixinPhysShipWrapperForceScale {
          private final com.yourname.radaraddon.vs2.PhysicsBackendProbe.Body body;
          public PhysShipWrapper(com.yourname.radaraddon.vs2.PhysicsBackendProbe.Body body){this.body=body;}
          public long getId(){return body.getId();} public double getMass(){return body.inertia.mass;}
          public org.valkyrienskies.core.api.ships.properties.ShipTransform getTransform(){return body.getTransform();}
        }""",
}

FACADE_HEAD = r"""package com.yourname.radaraddon.vs2;
import javax.annotation.Nullable;
import net.minecraft.world.phys.Vec3;
public final class VsPhysics {
  // Fixtures for unrelated facade services; the selected methods below are original source text.
  public static final java.util.Set<Long> HOLDS=java.util.concurrent.ConcurrentHashMap.newKeySet();
  public static final java.util.List<java.util.function.Consumer<Object>> DELETE=new java.util.ArrayList<>();
  public static final java.util.List<java.util.function.LongConsumer> POOL=new java.util.ArrayList<>();
  public static long shipId(Object s){return s instanceof org.valkyrienskies.core.api.ships.LoadedServerShip l?l.getId():0;}
  public static boolean isStaticHeld(long id){return HOLDS.contains(id);}
  public static boolean isStaticNow(Object s){return s instanceof org.valkyrienskies.core.api.ships.PhysShip p&&p.isStatic();}
  public static boolean wake(Object s){return s!=null;}
  public static void onShipDeleting(java.util.function.Consumer<Object> c){DELETE.add(c);}
  public static void onShipPooled(java.util.function.LongConsumer c){POOL.add(c);}
  public static boolean isLiveLevel(net.minecraft.world.level.Level level){return level!=null&&level.live;}
  public static boolean isShipyardBlock(net.minecraft.world.level.Level level,net.minecraft.core.BlockPos pos){return pos!=null&&pos.shipyard();}
  public static Object shipAt(net.minecraft.world.level.Level level,net.minecraft.core.BlockPos pos){return level.yard.get(pos);}
  public static Object loadedShipById(net.minecraft.world.level.Level level,long id){return level.loaded.get(id);}
  public static boolean isShipInDimension(net.minecraft.world.level.Level level,Object ship){
    return ship instanceof PhysicsBackendProbe.Body b&&b.dimension.equals(level.dimension);
  }
"""

LAUNCHER = r"""import java.net.*;
import java.nio.file.*;
public final class PhysicsProbeLauncher {
  public static final class NoClientLoader extends URLClassLoader {
    public int forbiddenLookups;
    final boolean seatProbe;
    public NoClientLoader(URL location,boolean seatProbe){super(new URL[]{location},ClassLoader.getPlatformClassLoader());this.seatProbe=seatProbe;}
    @Override protected Class<?> loadClass(String name,boolean resolve) throws ClassNotFoundException {
      if(name.startsWith("net.minecraft.client.")||(!seatProbe&&name.equals("org.valkyrienskies.mod.common.VSGameUtilsKt"))){
        forbiddenLookups++; throw new AssertionError("forbidden client/shared-Kt lookup: "+name);
      }
      return super.loadClass(name,resolve);
    }
  }
  public static void main(String[] args) throws Throwable {
    boolean seated=args.length>1&&args[1].equals("seated");
    try(NoClientLoader loader=new NoClientLoader(Path.of(args[0]).toUri().toURL(),seated)){
      Thread.currentThread().setContextClassLoader(loader);
      try {
        Class.forName("com.yourname.radaraddon.vs2."+(seated?"SeatedResolverProbe":"PhysicsBackendProbe"),true,loader)
          .getMethod("main",String[].class).invoke(null,(Object)new String[0]);
      } catch(java.lang.reflect.InvocationTargetException e){throw e.getCause();}
      if(loader.forbiddenLookups!=0)throw new AssertionError("client lookups attempted: "+loader.forbiddenLookups);
      System.out.println("CHECK\t"+(seated?"seated_no_client_lookup":"physics_no_client_or_shared_kt_lookup"));
    }
  }
}
"""

HARNESS = r"""package com.yourname.radaraddon.vs2;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.world.phys.Vec3;
import org.joml.*;
import org.valkyrienskies.core.api.ships.*;
import org.valkyrienskies.core.api.ships.properties.ShipTransform;
import com.verr1.controlcraft.foundation.vsapi.PhysShipWrapper;
import com.yourname.radaraddon.mixin.controlcraft.MixinPhysShipWrapperForceScale;

public final class PhysicsBackendProbe {
  static long nextId=10,nextToken=100;
  static final String[] HANDLERS={"radar$scaleForce","radar$scaleTorque","radar$scaleRotDepForce",
      "radar$scaleForceToPos","radar$scaleRotDepForceToPos"};
  static final String[] TARGETS={"applyInvariantForce","applyInvariantTorque","applyRotDependentInvariantForce",
      "applyInvariantForceToPos","applyRotDependentForceToPos"};
  static final Q IDENTITY=new Q(0,0,0,1);

  public static final class Q implements Quaterniondc {
    double a,b,c,d; Q(double x,double y,double z,double w){a=x;b=y;c=z;d=w;}
    public double x(){return a;} public double y(){return b;} public double z(){return c;} public double w(){return d;}
  }
  public static final class Tensor implements Matrix3dc {
    final double[] a; Tensor(double... values){a=values.clone();}
    public double m00(){return a[0];} public double m10(){return a[1];} public double m20(){return a[2];}
    public double m01(){return a[3];} public double m11(){return a[4];} public double m21(){return a[5];}
    public double m02(){return a[6];} public double m12(){return a[7];} public double m22(){return a[8];}
  }
  public static final class Inertia {
    public double mass=1200;
    public Tensor tensor=new Tensor(2,.4,.1,.4,5,.2,.1,.2,9);
    public double getShipMass(){return mass;}
    public Matrix3dc getMomentOfInertiaTensor(){return tensor;}
  }
  public static class Body implements LoadedServerShip,PhysShip {
    final long id=nextId++;
    public String dimension="overworld";
    final Map<Class<?>,Object> attachments=new HashMap<>();
    public final Inertia inertia=new Inertia();
    public boolean fixed,badMotion,nullTransform;
    public Quaterniondc q=IDENTITY;
    public Vector3d position=new Vector3d(100,200,300),velocity=new Vector3d(),omega=new Vector3d();
    public Vector3d force,torque;
    public int forceCalls,torqueCalls;
    public CountDownLatch entered,proceed;
    public long getId(){return id;}
    public <T>T getAttachment(Class<T> t){return t.cast(attachments.get(t));}
    public <T>void setAttachment(Class<T> t,T v){attachments.put(t,v);}
    public boolean isStatic(){return fixed;}
    public ShipTransform getTransform(){return nullTransform?null:new ShipTransform(){
      public Quaterniondc getShipToWorldRotation(){return q;}
      public Vector3dc getPositionInWorld(){return position;}
    };}
    public Vector3dc[] motion(){
      if(entered!=null){entered.countDown();try{if(!proceed.await(3,TimeUnit.SECONDS))throw new AssertionError("probe barrier timeout");}
        catch(InterruptedException e){Thread.currentThread().interrupt();throw new AssertionError(e);}}
      return badMotion?null:new Vector3dc[]{velocity,omega};
    }
    public void applyInvariantForce(Vector3dc v){forceCalls++;force=new Vector3d(v.x(),v.y(),v.z());}
    public void applyInvariantTorque(Vector3dc v){torqueCalls++;torque=new Vector3d(v.x(),v.y(),v.z());}
  }
  public static final class UnderscoreBody extends Body {public Inertia get_inertia(){return inertia;}}
  public static final class CamelBody extends Body {public Inertia getInertia(){return inertia;}}

  static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);System.out.println("CHECK\t"+label);}
  static void near(double actual,double expected,String label){check(Double.isFinite(actual)&&Math.abs(actual-expected)<=1e-8*Math.max(1,Math.abs(expected)),label+" actual="+actual+" expected="+expected);}
  static VsTestFlightInducer controller(Body b){return b.getAttachment(VsTestFlightInducer.class);}
  static long start(Body b,Vec3 velocity,Quaterniondc attitude,Vec3 hold){
    long token=++nextToken;
    check(VsPhysics.testFlight(b,token,velocity,attitude,hold),"start_"+b.id);
    return token;
  }
  static VsTestFlightTarget target(Body b) throws Exception {
    Field f=VsTestFlightInducer.class.getDeclaredField("target");f.setAccessible(true);
    return (VsTestFlightTarget)f.get(controller(b));
  }
  static void expire(Body b) throws Exception {
    Field f=VsTestFlightInducer.class.getDeclaredField("target");f.setAccessible(true);
    VsTestFlightTarget t=(VsTestFlightTarget)f.get(controller(b));
    // Records are immutable: substitute an equivalent expired snapshot, never mutate a final record field.
    f.set(controller(b),new VsTestFlightTarget(t.token(),System.nanoTime()-1,t.vx(),t.vy(),t.vz(),
      t.qx(),t.qy(),t.qz(),t.qw(),t.holding(),t.hx(),t.hy(),t.hz()));
  }
  static Vector3dc cc(Body b,int index,Vector3dc input) throws Exception {
    Method m=MixinPhysShipWrapperForceScale.class.getDeclaredMethod(HANDLERS[index],Vector3dc.class);
    m.setAccessible(true);
    return (Vector3dc)m.invoke(new PhysShipWrapper(b),input);
  }
  static void ccState(Body b,boolean muted,String label) throws Exception {
    Vector3d input=new Vector3d(100,200,-300);
    for(int i=0;i<HANDLERS.length;i++){
      Vector3dc out=cc(b,i,input);
      check(muted?out.lengthSquared()==0:out==input,label+"_"+TARGETS[i]);
    }
    check(input.x()==100&&input.y()==200&&input.z()==-300,label+"_input_unchanged");
  }
  static void badState(String label,java.util.function.Consumer<UnderscoreBody> corrupt) throws Exception {
    UnderscoreBody b=new UnderscoreBody();long token=start(b,new Vec3(4,0,0),IDENTITY,null);
    corrupt.accept(b);controller(b).applyForces(b);
    check(!VsPhysics.testFlightActive(b.id),label+"_lease_revoked");
    check(b.forceCalls==0&&b.torqueCalls==0,label+"_no_partial_submission");
    check(!VsPhysics.testFlightError(b,token).isBlank(),label+"_diagnostic");
    ccState(b,false,label+"_cc_restored");
  }

  static void callbackAndInertia() throws Exception {
    for(Body b:new Body[]{new UnderscoreBody(),new CamelBody()}){
      String alias=b instanceof UnderscoreBody?"get_inertia":"getInertia";
      b.velocity=new Vector3d(2,0,0);b.omega=new Vector3d(.1,.2,-.05);
      Q commandQ=new Q(0,0,0,2);Vec3 commandV=new Vec3(4,0,0);
      long token=start(b,commandV,commandQ,null);VsTestFlightTarget before=target(b);
      commandQ.b=1;commandQ.d=0; // Caller mutation must not change the immutable published target.
      double[] returned=before.attitude();returned[3]=0;
      controller(b).applyForces(b);
      check(b.forceCalls==1&&b.torqueCalls==1,alias+"_physical_callback");
      near(b.force.x(),12000,alias+"_mass_scaled_force_x");near(b.force.y(),12000,alias+"_gravity_compensation");
      near(b.torque.x(),-1.375,alias+"_full_inertia_torque_x");
      near(b.torque.y(),-5.15,alias+"_full_inertia_torque_y");near(b.torque.z(),2,alias+"_full_inertia_torque_z");
      check(target(b)==before&&before.qw()==1&&before.attitude()[3]==1,alias+"_target_snapshot_not_mutated");
      check(commandV.x==4&&b.velocity.x()==2&&b.omega.x()==.1,alias+"_inputs_not_mutated");
      check(VsPhysics.testFlightStop(b,token),alias+"_stop");
      controller(b).applyForces(b);check(b.forceCalls==1,alias+"_no_forces_after_stop");
    }
    UnderscoreBody rotated=new UnderscoreBody();
    rotated.inertia.tensor=new Tensor(2,0,0,0,5,0,0,0,9);
    rotated.q=new Q(0,0,Math.sqrt(.5),Math.sqrt(.5));rotated.omega=new Vector3d(.1,0,0);
    long token=start(rotated,Vec3.ZERO,rotated.q,null);controller(rotated).applyForces(rotated);
    near(rotated.torque.x(),-2.5,"world_body_tensor_rotation");near(rotated.torque.y(),0,"world_body_tensor_rotation_cross_axis");
    VsPhysics.testFlightStop(rotated,token);
    UnderscoreBody hover=new UnderscoreBody();token=start(hover,Vec3.ZERO,IDENTITY,new Vec3(102,200,300));
    controller(hover).applyForces(hover);near(hover.force.x(),18000,"hover_position_correction");
    VsPhysics.testFlightStop(hover,token);
  }

  static void ccAndExpiry() throws Exception {
    for(int i=0;i<HANDLERS.length;i++){
      Method m=MixinPhysShipWrapperForceScale.class.getDeclaredMethod(HANDLERS[i],Vector3dc.class);
      var annotation=m.getAnnotation(org.spongepowered.asm.mixin.injection.ModifyVariable.class);
      check(annotation!=null&&annotation.method().equals(TARGETS[i])&&annotation.argsOnly()&&!annotation.remap(),"modifier_target_"+TARGETS[i]);
      if(i>=3)check(annotation.ordinal()==0,"force_position_ordinal_"+TARGETS[i]);
    }
    UnderscoreBody b=new UnderscoreBody(),other=new UnderscoreBody();
    ccState(b,false,"cc_default");long token=start(b,new Vec3(4,0,0),IDENTITY,null);
    ccState(b,true,"cc_active");ccState(other,false,"cc_other_ship");
    check(!VsPhysics.testFlightActive(0)&&!VsPhysics.testFlightActive(-1),"unknown_ship_not_active");
    check(VsPhysics.testFlightStop(b,token),"cc_off_success");ccState(b,false,"cc_off");
    token=start(b,new Vec3(4,0,0),IDENTITY,null);expire(b);
    check(!VsPhysics.testFlightActive(b.id),"expired_gate_off_without_physics_tick");ccState(b,false,"cc_expired");
    controller(b).applyForces(b);check(b.forceCalls==0&&target(b)==null,"expired_callback_revokes_without_force");
    check(!VsPhysics.testFlight(b,token,new Vec3(4,0,0),IDENTITY,null),"expired_token_cannot_restart");
    long newer=start(b,new Vec3(5,0,0),IDENTITY,null);check(VsPhysics.testFlightStop(b,newer),"new_token_after_expiry_works");
  }

  static void failureAndStatic() throws Exception {
    badState("nan_velocity",b->b.velocity.x=Double.NaN);
    badState("invalid_mass",b->b.inertia.mass=Double.NaN);
    badState("invalid_tensor",b->b.inertia.tensor=new Tensor(2,0,0,0,-5,0,0,0,9));
    badState("missing_motion",b->b.badMotion=true);
    badState("invalid_attitude",b->b.q=new Q(0,0,0,0));
    badState("static_during_flight",b->b.fixed=true);
    UnderscoreBody fixed=new UnderscoreBody();fixed.fixed=true;
    check(!VsPhysics.testFlight(fixed,++nextToken,new Vec3(4,0,0),IDENTITY,null),"static_start_refused");
    check(controller(fixed)==null&&!VsPhysics.testFlightActive(fixed.id),"static_refusal_no_controller_or_gate");
    UnderscoreBody held=new UnderscoreBody();VsPhysics.HOLDS.add(held.id);
    check(!VsPhysics.testFlight(held,++nextToken,new Vec3(4,0,0),IDENTITY,null),"explicit_hold_start_refused");
    VsPhysics.HOLDS.clear();
    UnderscoreBody malformed=new UnderscoreBody();
    check(!VsPhysics.testFlight(malformed,++nextToken,new Vec3(Double.NaN,0,0),IDENTITY,null),"invalid_command_velocity_refused");
    check(!VsPhysics.testFlight(malformed,++nextToken,new Vec3(1001,0,0),IDENTITY,null),"overspeed_command_refused");
    check(!VsPhysics.testFlight(malformed,++nextToken,Vec3.ZERO,new Q(0,0,0,0),null),"zero_quaternion_command_refused");
    check(!VsPhysics.testFlightActive(malformed.id),"invalid_commands_never_mute_cc");
  }

  static void ownershipAndCruise() throws Exception {
    UnderscoreBody b=new UnderscoreBody();long a=start(b,new Vec3(4,0,0),IDENTITY,null),other=++nextToken;
    check(!VsPhysics.testFlight(b,other,new Vec3(5,0,0),IDENTITY,null),"fresh_other_token_refused");
    check(!VsPhysics.testFlightStop(b,other)&&VsPhysics.testFlightActive(b.id),"wrong_token_cannot_stop");
    check(!VsPhysics.cruise(b,100,0),"cruise_cannot_override_test_flight");
    check(VsPhysics.testFlightStop(b,a),"owner_a_stop");
    long next=start(b,new Vec3(6,0,0),IDENTITY,null);
    check(!VsPhysics.testFlight(b,a,new Vec3(4,0,0),IDENTITY,null),"stale_a_cannot_override_b");
    check(!VsPhysics.testFlightStop(b,a)&&VsPhysics.testFlightActive(b.id),"stale_a_cannot_stop_b");
    check(VsPhysics.testFlightStop(b,next),"owner_b_stop");
    check(!VsPhysics.testFlight(b,a,new Vec3(4,0,0),IDENTITY,null),"a_b_stop_a_stays_retired");
    check(!VsPhysics.testFlight(b,next,new Vec3(6,0,0),IDENTITY,null),"stopped_b_cannot_restart");
    check(VsPhysics.cruise(b,100,0),"cruise_works_after_release");
    check(!VsPhysics.testFlight(b,++nextToken,new Vec3(4,0,0),IDENTITY,null),"test_flight_cannot_override_cruise");
    check(VsPhysics.cruiseStop(b),"cruise_stop");
    start(b,new Vec3(4,0,0),IDENTITY,null);
    for(var delete:VsPhysics.DELETE)delete.accept(b);
    check(!VsPhysics.testFlightActive(b.id),"ship_delete_releases_gate");
    start(b,new Vec3(4,0,0),IDENTITY,null);
    for(var pool:VsPhysics.POOL)pool.accept(b.id);
    check(!VsPhysics.testFlightActive(b.id),"ship_pool_releases_gate");
    start(b,new Vec3(4,0,0),IDENTITY,null);UnderscoreBody second=new UnderscoreBody();
    start(second,new Vec3(4,0,0),IDENTITY,null);VsPhysics.clearTestFlights();
    check(!VsPhysics.testFlightActive(b.id)&&!VsPhysics.testFlightActive(second.id),"server_stop_clears_all_gates");
    controller(b).applyForces(b);controller(second).applyForces(second);
    check(b.forceCalls==0&&second.forceCalls==0,"server_stop_no_old_forces");
  }

  static void concurrentStopAndPublish() throws Exception {
    for(boolean replacement:new boolean[]{false,true}){
      UnderscoreBody b=new UnderscoreBody();long token=start(b,new Vec3(4,0,0),IDENTITY,null);
      b.entered=new CountDownLatch(1);b.proceed=new CountDownLatch(1);
      AtomicReference<Throwable> failure=new AtomicReference<>();
      Thread physics=new Thread(()->{try{controller(b).applyForces(b);}catch(Throwable t){failure.set(t);}},"test-physics");
      physics.start();check(b.entered.await(3,TimeUnit.SECONDS),"old_snapshot_reached_barrier_"+replacement);
      try {
        if(replacement)check(VsPhysics.testFlight(b,token,new Vec3(1,0,0),IDENTITY,null),"publish_new_snapshot");
        else check(VsPhysics.testFlightStop(b,token),"stop_with_callback_in_progress");
      } finally {b.proceed.countDown();}
      physics.join(3000);
      check(!physics.isAlive()&&failure.get()==null,"concurrent_callback_completed_"+replacement);
      check(b.forceCalls==0&&b.torqueCalls==0,"old_snapshot_never_submitted_"+replacement);
      if(replacement){b.entered=null;b.proceed=null;controller(b).applyForces(b);
        near(b.force.x(),6000,"new_snapshot_applied_on_next_step");VsPhysics.testFlightStop(b,token);}
    }
  }

  static void bridgeFailureOpen() throws Exception {
    UnderscoreBody b=new UnderscoreBody();long token=start(b,new Vec3(4,0,0),IDENTITY,null);
    Field handle=MixinPhysShipWrapperForceScale.class.getDeclaredField("radar$testFlightLease");handle.setAccessible(true);
    Object original=handle.get(null);
    Method throwing=PhysicsBackendProbe.class.getMethod("brokenLease",long.class);
    handle.set(null,java.lang.invoke.MethodHandles.publicLookup().unreflect(throwing));
    ccState(b,false,"bridge_exception_fail_open");
    check(handle.get(null)==null,"bridge_exception_disables_repeated_throwing");
    handle.set(null,original);VsPhysics.testFlightStop(b,token);
  }
  public static boolean brokenLease(long id){throw new IllegalStateException("deliberate fixture failure");}

  public static void main(String[] args) throws Exception {
    callbackAndInertia();ccAndExpiry();failureAndStatic();ownershipAndCruise();concurrentStopAndPublish();bridgeFailureOpen();
    VsPhysics.clearTestFlights();
    System.out.println("RESULT\tPASS");
  }
}
"""

SEATED_HARNESS = r"""package com.yourname.radaraddon.vs2;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.valkyrienskies.mod.common.VSGameUtilsKt;
public final class SeatedResolverProbe {
  static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);System.out.println("CHECK\t"+label);}
  public static void main(String[] args){
    Level world=new Level("overworld"),foreign=new Level("nether");
    PhysicsBackendProbe.UnderscoreBody ship=new PhysicsBackendProbe.UnderscoreBody();
    world.loaded.put(ship.id,ship);
    Entity rider=new Entity(world),seat=new Entity(world);rider.vehicle=seat;
    seat.providedShip=ship;
    check(VsPhysics.seatedShip(rider)==ship,"provider_mounted_ship_resolved_via_real_methodhandle");
    check(VsPhysics.seatedShip(null)==null,"null_rider_refused");
    seat.removed=true;check(VsPhysics.seatedShip(rider)==null,"removed_seat_refused");seat.removed=false;
    seat.world=foreign;check(VsPhysics.seatedShip(rider)==null,"cross_dimension_vehicle_refused");seat.world=world;
    ship.dimension="nether";check(VsPhysics.seatedShip(rider)==null,"cross_dimension_ship_refused");ship.dimension="overworld";
    world.loaded.remove(ship.id);check(VsPhysics.seatedShip(rider)==null,"unloaded_provider_ship_refused");world.loaded.put(ship.id,ship);
    world.live=false;check(VsPhysics.seatedShip(rider)==null,"fake_level_refused");world.live=true;

    Entity inner=new Entity(world),outer=new Entity(world);rider.vehicle=inner;inner.vehicle=outer;outer.providedShip=ship;
    check(VsPhysics.seatedShip(rider)==ship,"nested_mount_chain_resolves_outer_provider");
    rider.vehicle=seat;seat.providedShip=null;seat.pos=new BlockPos(30000000,100,30000000,true);world.yard.put(seat.pos,ship);
    check(VsPhysics.seatedShip(rider)==ship,"shipyard_cushion_fallback_with_real_mounted_helper_null");
    rider.vehicle=null;check(VsPhysics.seatedShip(rider)==null,"deck_contact_without_vehicle_refused");
    rider.vehicle=seat;seat.pos=new BlockPos(1,2,3,false);world.yard.put(seat.pos,ship);
    check(VsPhysics.seatedShip(rider)==null,"nearby_world_position_cannot_claim_ship");

    Entity a=new Entity(world),b=new Entity(world);rider.vehicle=a;a.vehicle=b;b.vehicle=a;
    int before=VSGameUtilsKt.queries;
    check(VsPhysics.seatedShip(rider)==null,"malformed_mount_cycle_refused");
    check(VSGameUtilsKt.queries-before<=32,"mount_cycle_query_bound");

    check(VsPhysics.testFlightRotation(null)==null,"strict_rotation_missing_ship_no_identity_fallback");
    ship.q=null;check(VsPhysics.testFlightRotation(ship)==null,"strict_rotation_missing_pose_no_identity_fallback");
    ship.q=new PhysicsBackendProbe.Q(0,0,0,0);check(VsPhysics.testFlightRotation(ship)==null,"strict_rotation_zero_quaternion_refused");
    ship.q=new PhysicsBackendProbe.Q(Double.NaN,0,0,1);check(VsPhysics.testFlightRotation(ship)==null,"strict_rotation_nan_refused");
    PhysicsBackendProbe.Q input=new PhysicsBackendProbe.Q(0,0,0,4);ship.q=input;
    var copied=VsPhysics.testFlightRotation(ship);
    check(copied!=null&&copied.w()==1&&input.w()==4,"strict_rotation_normalizes_copy");
    input.d=0;check(copied.w()==1,"strict_rotation_copy_owns_values");
    System.out.println("RESULT\tPASS");
  }
}
"""


def run_case(root: Path, source_text: dict[str, str], methods: dict[str, str], mutation: str | None) -> dict:
    with tempfile.TemporaryDirectory(prefix="ew-testflight-physics-") as temp:
        temp_path = Path(temp)
        src = temp_path / "src"
        classes = temp_path / "classes"
        classes.mkdir()
        sources = {path.removeprefix("src/main/java/"): text for path, text in source_text.items()}
        if mutation == "remove_cc_gate":
            path = "com/yourname/radaraddon/mixin/controlcraft/MixinPhysShipWrapperForceScale.java"
            needle = "if (radar$hasTestFlightLease(id)) return new Vector3d();"
            if sources[path].count(needle) != 1:
                raise AssertionError("CC mutation location changed; inspect production gate before updating probe")
            sources[path] = sources[path].replace(needle, "/* deliberate mutant: removed active CC gate */")
        elif mutation == "ignore_heartbeat":
            path = "com/yourname/radaraddon/vs2/VsTestFlightTarget.java"
            needle = "return expiresAt - now > 0;"
            if sources[path].count(needle) != 1:
                raise AssertionError("Heartbeat mutation location changed; inspect lease before updating probe")
            sources[path] = sources[path].replace(needle, "return true; /* deliberate mutant */")
        sources.update(FIXTURES)
        sources["com/yourname/radaraddon/vs2/VsPhysics.java"] = FACADE_HEAD + "\n\n".join(methods.values()) + "\n}\n"
        sources["com/yourname/radaraddon/vs2/PhysicsBackendProbe.java"] = HARNESS
        sources["com/yourname/radaraddon/vs2/SeatedResolverProbe.java"] = SEATED_HARNESS
        sources["PhysicsProbeLauncher.java"] = LAUNCHER
        java_files = []
        for relative, text in sources.items():
            path = src / relative
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text, encoding="utf-8")
            java_files.append(path)
        argfile = temp_path / "sources.txt"
        argfile.write_text("\n".join(str(path) for path in java_files), encoding="utf-8")
        java = shutil.which("java")
        if java is None:
            raise RuntimeError("java with jdk.compiler module is required")
        compile_result = subprocess.run(
            [java, "-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "17", "-target", "17",
             "-encoding", "UTF-8", "-d", str(classes), "@" + str(argfile)],
            text=True, capture_output=True, timeout=60, cwd=root,
        )
        if compile_result.returncode:
            raise AssertionError("Partial production compile failed:\n" + compile_result.stdout + compile_result.stderr)
        result = subprocess.run(
            [java, "-cp", str(classes), "PhysicsProbeLauncher", str(classes)],
            text=True, capture_output=True, timeout=30, cwd=root,
        )
        checks = [line.split("\t", 1)[1] for line in result.stdout.splitlines() if line.startswith("CHECK\t")]
        passed = result.returncode == 0 and "RESULT\tPASS" in result.stdout
        stderr = result.stderr
        returncode = result.returncode
        if passed:
            seat_result = subprocess.run(
                [java, "-cp", str(classes), "PhysicsProbeLauncher", str(classes), "seated"],
                text=True, capture_output=True, timeout=30, cwd=root,
            )
            checks.extend(line.split("\t", 1)[1] for line in seat_result.stdout.splitlines() if line.startswith("CHECK\t"))
            passed = seat_result.returncode == 0 and "RESULT\tPASS" in seat_result.stdout
            stderr += seat_result.stderr
            returncode = seat_result.returncode
        return {"returncode": returncode, "checks": checks, "stderr": stderr,
                "passed": passed,
                "compiler_warnings": compile_result.stderr.strip()}


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--repo", type=Path, default=Path(__file__).resolve().parents[3])
    parser.add_argument("--output", type=Path)
    args = parser.parse_args()
    root = args.repo.resolve()
    production = {path: (root / path).read_text(encoding="utf-8") for path in PRODUCTION}
    facade_path = PREFIX + "vs2/VsPhysics.java"
    facade = (root / facade_path).read_text(encoding="utf-8")
    methods = {name: extract_method(facade, name) for name in FACADE_METHODS}
    baseline = run_case(root, production, methods, None)
    if not baseline["passed"]:
        raise AssertionError("Backend/callback regression failed:\n" + baseline["stderr"])
    mutations = {}
    for mutation, expected in [("remove_cc_gate", "cc_active_applyInvariantForce"),
                               ("ignore_heartbeat", "expired_gate_off_without_physics_tick")]:
        result = run_case(root, production, methods, mutation)
        killed = result["returncode"] != 0 and expected in result["stderr"]
        if not killed:
            raise AssertionError(f"Mutant {mutation} survived or failed unexpectedly:\n" + result["stderr"])
        mutations[mutation] = {"killed": True, "failure_assertion": expected}
    report = {
        "status": "PASS", "scope": "production Java callback/facade/modifier probe with explicit API fixtures",
        "full_forge_build": "NOT_RUN", "real_vs_physics_runtime": "NOT_RUN", "mixin_weaving": "NOT_RUN",
        "java_target": 17, "compiler": "java -m jdk.compiler/com.sun.tools.javac.Main -source 17 -target 17",
        "checks_passed": len(baseline["checks"]), "checks": baseline["checks"], "mutations": mutations,
        "production_sha256": {path: hashlib.sha256(text.encode()).hexdigest() for path, text in production.items()},
        "facade_source_sha256": hashlib.sha256(facade.encode()).hexdigest(),
        "verbatim_facade_methods": {name: hashlib.sha256(text.encode()).hexdigest() for name, text in methods.items()},
        "fixture_types": sorted(FIXTURES),
        "limitations": ["Fixture ABI is not an actual dependency-jar compile.",
                        "The real private Mixin callbacks run by reflection; no Mixin transformer is loaded.",
                        "VsPhysics unrelated helpers and legacy cruise implementation are fixtures.",
                        "No client classes exist; both isolated classloaders reject and count client lookup attempts.",
                        "Physics callbacks also reject shared-Kt lookup; the separate seat probe allows the real VsMountedShip MethodHandle to resolve a provider-only Kt fixture."],
    }
    encoded = json.dumps(report, ensure_ascii=False, indent=2) + "\n"
    if args.output:
        args.output.parent.mkdir(parents=True, exist_ok=True)
        args.output.write_text(encoded, encoding="utf-8")
    print(json.dumps({"status": report["status"], "checks_passed": report["checks_passed"],
                      "mutations": mutations, "output": str(args.output) if args.output else None}, ensure_ascii=False))


if __name__ == "__main__":
    main()
