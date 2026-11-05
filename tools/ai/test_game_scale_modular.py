#!/usr/bin/env python3
"""Game-scale modular envelopes. Compile production steer/burnFuel method bodies, not copies.
Forge/world/render/terrain boundaries are stubs. Also compile the real assembly map and
rigid kernel to preserve fuel/no-motor/unsupported-layout behavior. This is not an MC test.
"""
from pathlib import Path
import os,re,shutil,subprocess,tempfile
ROOT=Path(os.environ.get('GAME_SCALE_ROOT',Path(__file__).resolve().parents[2])); SRC=ROOT/'src/main/java/com/yourname/radaraddon'
source=(SRC/'ordnance/OrdinanceBallisticFlight.java').read_text()
def method(signature):
 start=source.index(signature); first=source.index('{',start); depth=1;end=first+1
 while depth:
  depth+=(source[end]=='{')-(source[end]=='}');end+=1
 return source[start:end]
constants=[]
for n in ['LOW_SPEED','AUTO_SPEED','SAM_SPEED','HIGH_CRUISE','HIGH_DASH','HIGH_MAX','BOOST_ACCEL','HIGH_THRUST','GRAVITY','LIFE_TICKS','HIGH_LOFT_TICKS','HIGH_APO','BOOST_TICKS','LOFT_TICKS','LOW_CLIMB_RATE','LOW_DIVE_RATE','LOW_TERMINAL','NBT_GY','NBT_FUEL_Q','NBT_FUEL_LEFT','NBT_MID','NBT_TERM','NBT_OX','NBT_OZ']:
 constants.append(re.search(r'public static final (?:double|int|String) '+n+r' = [^;]+;',source)[0])
methods=[method('private static void steer(Entity e, Vec3 want, double turn, double speedTarget, double accel)'),method('private static void burnFuel('),method('private static void flyHigh('),method('private static void steerAuto('),method('private static void steerLow('),method('private static void steer(Entity e, Vec3 want, double turn, double speedTarget)'),method('private static void ballistic('),method('private static double loftAlt('),method('private static Vec3 loftPoint(')]
# Production method bodies above remain byte-for-byte intact; wrappers only expose them to the harness.
STUBS={
'net/minecraft/world/phys/Vec3.java':'''package net.minecraft.world.phys;public class Vec3{public final double x,y,z;public Vec3(double a,double b,double c){x=a;y=b;z=c;}public double lengthSqr(){return x*x+y*y+z*z;}public double length(){return Math.sqrt(lengthSqr());}public Vec3 normalize(){return length()>0?scale(1/length()):this;}public Vec3 scale(double n){return new Vec3(x*n,y*n,z*n);}public double dot(Vec3 b){return x*b.x+y*b.y+z*b.z;}public Vec3 subtract(Vec3 v){return new Vec3(x-v.x,y-v.y,z-v.z);}public Vec3 add(Vec3 v){return add(v.x,v.y,v.z);}public Vec3 add(double a,double b,double c){return new Vec3(x+a,y+b,z+c);}public Vec3 lerp(Vec3 b,double t){return new Vec3(x+(b.x-x)*t,y+(b.y-y)*t,z+(b.z-z)*t);}}''',
'net/minecraft/world/entity/Entity.java':'''package net.minecraft.world.entity;import net.minecraft.world.phys.Vec3;public class Entity{public Vec3 v=new Vec3(.55,0,0);public Vec3 getDeltaMovement(){return v;}public void setDeltaMovement(Vec3 n){v=n;}public double getX(){return 0;}public double getY(){return 0;}public Object level(){return null;}public Vec3 position(){return new Vec3(0,0,0);}public double getZ(){return 0;}public void setNoGravity(boolean b){}}''',
'net/minecraft/nbt/CompoundTag.java':'''package net.minecraft.nbt;public class CompoundTag{java.util.Map<String,Number> v=new java.util.HashMap<>();public boolean contains(String k){return v.containsKey(k);}public float getFloat(String k){return v.getOrDefault(k,0).floatValue();}public int getInt(String k){return v.getOrDefault(k,0).intValue();}public double getDouble(String k){return v.getOrDefault(k,0).doubleValue();}public void putDouble(String k,double n){v.put(k,n);}public void putInt(String k,int n){v.put(k,n);}}''',
'net/minecraft/util/Mth.java':'''package net.minecraft.util;public class Mth{public static double clamp(double v,double a,double b){return Math.max(a,Math.min(b,v));}public static float clamp(float v,float a,float b){return Math.max(a,Math.min(b,v));}public static double lerp(double t,double a,double b){return a+(b-a)*t;}}''',
'com/yourname/radaraddon/MissileDynamics.java':'''package com.yourname.radaraddon;public class MissileDynamics{public static double effectiveDrag(net.minecraft.world.entity.Entity e,double drag){return drag;}}''',
'com/yourname/radaraddon/flight/MissileTuning.java':'''package com.yourname.radaraddon.flight;public class MissileTuning{public static MissileFlightScale get(net.minecraft.world.entity.Entity e){return MissileFlightScale.WORLD_DEFAULT;}}''',
'com/yourname/radaraddon/ordnance/OrdinanceMissileEntity.java':'''package com.yourname.radaraddon.ordnance;public class OrdinanceMissileEntity extends net.minecraft.world.entity.Entity{}''',
'com/yourname/radaraddon/ordnance/OrdinanceFirePlan.java':'''package com.yourname.radaraddon.ordnance;public class OrdinanceFirePlan{public static boolean highLoft(byte p){return p==2;}}''',
'com/yourname/radaraddon/ordnance/OrdinanceBuild.java':'''package com.yourname.radaraddon.ordnance;public class OrdinanceBuild{public static final double RANGE_PER_FUEL=1.2;}''',
'com/yourname/radaraddon/flight/FlightKernel.java':'''package com.yourname.radaraddon.flight;public class FlightKernel{public static MunitionProfile assemble(MunitionProfile p,FlightAssemblyInput i){return FlightKernelWork.assemble(p,i);}}''',
'com/yourname/radaraddon/deadlystrike/FoxGuideLog.java':'''package com.yourname.radaraddon.deadlystrike;public class FoxGuideLog{public static void emit(String a,String b,String c,String d){}}''',
'com/yourname/radaraddon/guidance/SeekerGLimit.java':'''package com.yourname.radaraddon.guidance;public class SeekerGLimit{public static final double AI_G_MUL=.92;public static double gMaxOrdinanceHigh(net.minecraft.world.entity.Entity e,double s){return 200;}public static double lerpToTurnDeg(double a){return a*20;}public static double fromTurn(double s,double d){return 1;}}''',
}
STUBS['org/jetbrains/annotations/Nullable.java']='package org.jetbrains.annotations;public @interface Nullable{}'
STUBS['com/yourname/radaraddon/guidance/SeekerBrain.java']='package com.yourname.radaraddon.guidance;public class SeekerBrain{public static boolean enabled(){return false;}public static void markG(net.minecraft.world.entity.Entity e,boolean b){}}'
# Use the actual authored high profile method too, rather than copying drag/turn-loss numbers.
legacy_source=source
source=(SRC/'MissileFlightProfiles.java').read_text()
profile_methods=method('public static MissileFlightProfile ordinanceHigh()')+'\n'+method('private static MissileFlightProfile p(')
STUBS['com/yourname/radaraddon/MissileFlightProfiles.java']='package com.yourname.radaraddon;import com.yourname.radaraddon.flight.FlightAeroCoeff;public class MissileFlightProfiles{'+profile_methods+'}'
source=legacy_source
WRAPPER='''package com.yourname.radaraddon.ordnance;
import net.minecraft.world.entity.Entity;import net.minecraft.world.phys.Vec3;import net.minecraft.nbt.CompoundTag;import net.minecraft.util.Mth;import org.jetbrains.annotations.Nullable;
import com.yourname.radaraddon.MissileDynamics;import com.yourname.radaraddon.MissileFlightProfile;import com.yourname.radaraddon.MissileFlightProfiles;import com.yourname.radaraddon.flight.MissileTuning;
public class LegacyMethods {
'''+ '\n'.join(constants+methods)+'''
static double lookAheadY(Object level,double x,double z,double dx,double dz,double y){return y;}static Vec3 targetOf(CompoundTag n){return null;}static double highApo(double n){return 6000;}static double highDiveRemain(double a,double b){return 800;}
static void boost(OrdinanceMissileEntity e,boolean auto,int age){if(auto)steerAuto(e,null,new Vec3(1,0,0),age);else steerLow(e,new CompoundTag(),null,new Vec3(1,0,0),age);}static void high(OrdinanceMissileEntity e,boolean dive){flyHigh(e,new CompoundTag(),new Vec3(1,0,0),.08,dive,true);}static void cruise(Entity e,double v){steer(e,new Vec3(1,0,0),.14,v,.18);}static void burn(OrdinanceMissileEntity e,CompoundTag n,byte p,int age){burnFuel(e,n,p,age);}
}
'''
HARNESS='''package com.yourname.radaraddon.ordnance;
import com.yourname.radaraddon.flight.*;import net.minecraft.nbt.CompoundTag;
public class ModularProbe {
static int count;static void check(boolean b,String n){count++;if(!b)throw new AssertionError(n);}static void near(double a,double b,double eps,String n){check(Math.abs(a-b)<=eps,n+" actual="+a);}
static void highCurves(boolean verify){for(boolean dive:new boolean[]{false,true}){var e=new OrdinanceMissileEntity();for(int t=0;t<500;t++){e.v=e.v.scale(.99);LegacyMethods.high(e,dive);}double speed=e.v.length()*20;System.out.printf("high dive %s steady speed %.2f m/s%n",dive,speed);if(verify){check(Double.isFinite(speed)&&speed>(dive?850:590),"high stage reaches game envelope against drag");check(speed<=(dive?900:600)+1e-7,"high cap respected");}}}
static void momentum(){
 for(boolean auto:new boolean[]{false,true})for(double input:new double[]{40,105,500})for(int age:new int[]{1,18}){
  var e=new OrdinanceMissileEntity();double cap=(auto?LegacyMethods.AUTO_SPEED:LegacyMethods.LOW_SPEED)*MissileFlightScale.WORLD_DEFAULT.speed();double acceleration=LegacyMethods.BOOST_ACCEL*(auto?1:.85)*MissileFlightScale.WORLD_DEFAULT.acceleration();e.v=new net.minecraft.world.phys.Vec3(input/20,0,0);LegacyMethods.boost(e,auto,age);double want=input/20+Math.min(acceleration,Math.max(0,cap-input/20));near(e.v.length(),want,1e-10,"boost preserves overspeed and caps only added thrust");
 }
 for(double target:new double[]{LegacyMethods.LOW_SPEED,LegacyMethods.AUTO_SPEED*.92})for(double input:new double[]{105,500}){var e=new OrdinanceMissileEntity();double cap=target*MissileFlightScale.WORLD_DEFAULT.speed();if(input/20<=cap)continue;e.v=new net.minecraft.world.phys.Vec3(input/20,0,0);LegacyMethods.cruise(e,target);near(e.v.length(),input/20*MissileFlightScale.WORLD_DEFAULT.linearDrag(.9994),1e-10,"overspeed cruise loses only passive drag");}
 // The original Arrow drag boundary still dissipates retained momentum over repeated boost ticks.
 var e=new OrdinanceMissileEntity();e.v=new net.minecraft.world.phys.Vec3(25,0,0);for(int t=1;t<=18;t++){e.v=e.v.scale(.99);LegacyMethods.boost(e,false,t);}near(e.v.length(),25*Math.pow(.99,18),1e-9,"retained momentum decays through existing drag");
 System.out.println("PASS boost/cruise momentum at 105 and 500 m/s plus below-cap acceleration");
}
public static void main(String[]args){if(args.length>0&&args[0].equals("curve")){highCurves(false);return;}if(args.length>0&&args[0].equals("momentum")){momentum();return;}momentum();
 double scale=MissileFlightScale.WORLD_DEFAULT.speed()*20;
 near(LegacyMethods.LOW_SPEED*scale,90,1e-9,"low cap");near(LegacyMethods.AUTO_SPEED*scale,80,1e-9,"auto cap");near(LegacyMethods.SAM_SPEED*scale,350,1e-9,"SAM cap");near(LegacyMethods.HIGH_CRUISE*scale,600,1e-9,"high cruise");near(LegacyMethods.HIGH_DASH*scale,750,1e-9,"compat dash");near(LegacyMethods.HIGH_MAX*scale,900,1e-9,"high max");
 for(double target:new double[]{LegacyMethods.LOW_SPEED,LegacyMethods.AUTO_SPEED*.92}){
 var e=new OrdinanceMissileEntity();var fuel=new CompoundTag();fuel.putInt(LegacyMethods.NBT_FUEL_Q,20000);fuel.putInt(LegacyMethods.NBT_FUEL_LEFT,20000);double distance=0;int ticks=0;
 while(distance<20000&&ticks<LegacyMethods.LIFE_TICKS&&fuel.getInt(LegacyMethods.NBT_FUEL_LEFT)>0){LegacyMethods.cruise(e,target);LegacyMethods.burn(e,fuel,(byte)0,ticks);distance+=e.v.length();ticks++;check(Double.isFinite(distance),"finite low/auto");}
 check(distance>=20000,"full load reaches 20k kinematic envelope");check(ticks<LegacyMethods.LIFE_TICKS,"within lifetime");near(e.v.length()*20,target*scale,.4,"cruise equilibrium");System.out.printf("legacy cruise %.2f m/s distance %.1f ticks %d fuel %d%n",e.v.length()*20,distance,ticks,fuel.getInt(LegacyMethods.NBT_FUEL_LEFT));
 // A 105 m/s release settles over time, not a one-step snap to the cruise limit in steer().
 e.v=new net.minecraft.world.phys.Vec3(105./20,0,0);LegacyMethods.cruise(e,target);check(e.v.length()*20>target*scale,"release inertia gradual in cruise steering");
 }
 highCurves(true);
 // Ordinary HE/AP bodies are independent, variable-mass two-stage rockets, never LOW/SAM profiles.
 for(int[] codes:new int[][]{{0,1,3},{0,1,1,4},{0,1,13,3}}){
 var p=OrdinanceModuleMap.profile(codes,10000,1,1);check(p.stageCount()==2,"powered assembly stages");near(p.initialFuelMassKg,10,1e-9,"actual fuel preserved");
 double fuel=0;for(int i=0;i<p.stageCount();i++)fuel+=p.stageDurationSeconds(i)*p.stageMassFlowKgPerSecond(i);near(fuel,10,1e-9,"mass flow consumes actual fuel");
 var state=p.initialState();var env=new EnvironmentSnapshot();env.gravityY=0;var r=new FlightStepResult();var scratch=new FlightScratch();var cmd=new FlightCommand();var tuned=p.withFlightScale(2.5,2);
 for(int t=0;t<220;t++){FlightKernelWork.step(tuned,state,cmd,env,r,scratch);check(r.valid,"assembly finite");state.copyFrom(r.nextState);}check(state.fuelMassKg<1e-6,"assembly burns out without fuel refill");
 System.out.printf("HE/AP segments %d burnout speed %.2f m/s%n",codes.length,Math.sqrt(state.velocityX*state.velocityX+state.velocityY*state.velocityY+state.velocityZ*state.velocityZ));
 }
 check(OrdinanceModuleMap.profile(new int[]{1,3},10000,1,1).stageCount()==0,"no motor remains unpowered");check(OrdinanceModuleMap.profile(new int[]{0,1,3},0,1,1).stageCount()==0,"empty fuel remains unpowered");
 for(int unsupported:new int[]{OrdinanceModuleMap.CORE,OrdinanceModuleMap.GUIDE_SARH,OrdinanceModuleMap.GUIDE_ARH,OrdinanceModuleMap.NOSE_NUKE}){try{OrdinanceModuleMap.profile(new int[]{0,1,3,unsupported},10000,1,1);throw new AssertionError("unsupported layout accepted");}catch(IllegalArgumentException ok){count++;}}
 System.out.println("PASS "+count+" numerical checks; compiled production steer/fuel method bodies and real assembly kernel; Minecraft NOT_RUN");
}}
'''
# Complete pure numeric kernel dependencies, matching the existing production-kernel probe.
import ast
ast_tree=ast.parse((ROOT/'tools/ai/probe_flight_kernel.py').read_text())
names=next(ast.literal_eval(n.value) for n in ast.walk(ast_tree) if isinstance(n,ast.Assign) and any(isinstance(t,ast.Name) and t.id=='names' for t in n.targets))
names+=['MissileFlightProfile.java','flight/MissileFlightScale.java','ordnance/OrdinanceModuleMap.java']
with tempfile.TemporaryDirectory(prefix='game-scale-modular-') as td:
 tmp=Path(td);files=[SRC/n for n in names]
 for name,body in STUBS.items():
  f=tmp/name;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(body);files.append(f)
 for name,body in [('LegacyMethods.java',WRAPPER),('ModularProbe.java',HARNESS)]:
  f=tmp/name;f.write_text(body);files.append(f)
 javac=shutil.which('javac');assert javac,'JDK required'
 subprocess.run([javac,'-encoding','UTF-8','-d',td,*map(str,files)],check=True)
 subprocess.run([str(Path(javac).with_name('java')),'-cp',td,'com.yourname.radaraddon.ordnance.ModularProbe',*(['curve'] if os.environ.get('CURVE_ONLY') else ['momentum'] if os.environ.get('MOMENTUM_ONLY') else [])],check=True)
