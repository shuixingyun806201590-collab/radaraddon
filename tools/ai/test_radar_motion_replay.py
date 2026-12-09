#!/usr/bin/env python3
"""Production RF schedule -> PN -> aero replay with a fixed fresh world observation.

The schedule and motion blocks are copied verbatim from MGS. Production runtime,
PN, profiles, tuning, G limits, publisher, step guard, kernel, and cold-eject math
run unchanged. Minecraft position/arrow drag, RF observations and voxel contact
are boundaries: this proves a control defect, not a recorded-shot or Forge replay.
--baseline runs the same cases using a previous checkout's scheduling block.
--baseline-only applies the unchanged candidate hit requirement to that block and
must exit nonzero at the first geometric miss (a separate negative control).
"""
import argparse
from pathlib import Path
import sys
import test_ir_terminal_observation as terminal
import test_ir_flight_handoff as handoff
from test_ir_moving_scene import STUBS,stub,method,P,MC,SERVER
from test_ir_rack_probe import extend_stub
runner=terminal.base_runner
baseline=None
baseline_only=False

def schedule(source,name):
 start=source.index('            double distAim = missile.position().distanceTo(impactAim);')
 end=source.index('            // 面包 acos',start)
 block=source[start:end].replace('continue;','return false;')
 return '''public static boolean '''+name+'''(Entity missile, Vec3 impactAim, boolean measuredRf,int terminalBudget){
 ServerLevel level=(ServerLevel)missile.level();UUID uuid=missile.getUUID();
 MissileSeekerRuntime runtime=MissileSeekerRuntime.get(uuid);AamKind aamKind=AamKind.fromEntity(missile);
 '''+block+'return true;\n}'

def replay(root,main,extra):
 src=root/'src/main/java/com/yourname/radaraddon'
 real=['guidance/MissileSeekerRuntime.java','guidance/SeekerPhase.java','guidance/AamPass.java','guidance/AamPassSnap.java','guidance/AamPassGate.java','guidance/AamRecover.java','ColdEject.java']
 for p in real:STUBS.pop(P.replace('.','/')+p,None)
 extend_stub(MC+'nbt.CompoundTag','public short getShort(String k){return (short)getInt(k);}public void putShort(String k,short v){putInt(k,v);}')
 extend_stub(MC+'world.level.Level','public int getMinBuildHeight(){return -64;}')
 stub(P+'radar.RadarObservation','class $ {}')
 stub(P+'radar.AirborneTrackFile','class $ {}')
 stub(MC+'world.entity.EntityType','class $ {public String toShortString(){return "far-probe";}}')
 extend_stub(MC+'world.entity.Entity','public net.minecraft.world.entity.EntityType getType(){return new net.minecraft.world.entity.EntityType();}')
 stub(P+'bread.entity.FarmissileProbeEntity','class $ extends net.minecraft.world.entity.Entity {}')
 stub(P+'bread.entity.Missile2ProbeEntity','class $ extends net.minecraft.world.entity.Entity {}')
 stub(P+'guidance.SeekerBrain','class $ {public static boolean enabled(){return true;}public static void markG(Object e,boolean b){}}')
 stub(P+'guidance.SurfacePassGate','class $ {public static boolean suppress(Object e,Vec3 p,Vec3 v,boolean b,long t){return false;}}')
 stub(P+'guidance.AgmSeaSkim','class $ {public static boolean cruise(Object e,double h){return false;}public static Vec3 cruiseAim(Object l,Object e,Vec3 p,Vec3 c){return c;}public static Vec3 cruiseDir(Vec3 p,Vec3 v,Vec3 a){return a.subtract(p).normalize();}}')
 stub(P+'GuidanceMode','enum $ {PURSUIT,PROPORTIONAL,APN;public static GuidanceMode fromString(String s){return PROPORTIONAL;}public boolean usesProNav(){return true;}public String shortLabel(){return name();}}')
 stub(P+'fleet.FleetRadarGuidance','class $ {public static boolean acquiring(Object e){return false;}public static void continueCommand(Object e){}public static void steer(Object e,Vec3 p,Vec3 v){}}')
 stub(P+'fleet.FleetAimPoint','class $ {public static boolean plausible(double x,double y,double z,int m){return true;}}')
 stub(P+'client.AgentDebugLog','class $ {public static void emit(String a,String b,String c,String d,boolean e){}}')
 stub(P+'RadarAddonMod','class $ {public static Logger LOGGER = new Logger();public static class Logger {public void debug(String m,Object... args){}public void info(String m,Object... args){}}}')
 stub(P+'guidance.aam.AamSeekerOutcome','enum $ {OK,LOST,SEDUCED,AIRBURST;}')
 stub(P+'guidance.aam.AamSeekerResult','record $(AamSeekerOutcome outcome){}')
 stub(P+'guidance.aam.RadarFlightDiagnostics','class $ {public static void waiting(Object... args){}public static void sample(Object... args){}public static void controlExit(Object... args){}}')
 stub(P+'ActiveMissileIndex','class $ {public static void remove(Object... args){}}')
 stub(P+'guidance.AntiRadiationHelper','class $ {public static void applyLostBallistics(Object e){}}')
 extend_stub(P+'guidance.aam.AamSeekerLogic','public static boolean isStillIlluminated(ServerLevel l,long id,net.minecraft.world.entity.Entity e){return false;}')
 stub(P+'MissileTrackSnap','record $(Object dimension,long shipId,String className,int fadongji,int lostTicks){}')
 stub(P+'BombDropSafe','class $ {public static boolean suppressGuidance(net.minecraft.world.entity.Entity e){return e.getPersistentData().getBoolean("fixture_bomb_suppress");}}')
 drop=(src/'AamDropSafe.java').read_text()
 drop_methods='\n'.join(method(drop,s) for s in ['public static int freefallTicks(','public static boolean inFreefall(','public static boolean isDud('])
 stub(P+'AamDropSafe','''class $ {
 public static final String NBT_DUD="radaraddon_aam_dud",NBT_IGNITE_TICKS="radaraddon_aam_ignite";
 public static final int FREEFALL_TICKS=10;
 public static boolean isDropTagged(net.minecraft.world.entity.Entity e){return e.getPersistentData().getBoolean("fixture_cold_launch");}
 public static boolean clientLit(net.minecraft.world.entity.Entity e){return !inFreefall(e);}
 public static Vec3 getLaunchDir(net.minecraft.world.entity.Entity e){return new Vec3(e.getPersistentData().getDouble("fixture_bore_x"),e.getPersistentData().getDouble("fixture_bore_y"),e.getPersistentData().getDouble("fixture_bore_z"));}
 '''+drop_methods+'}')
 path=P.replace('.','/')+'AamDropSafe.java'
 STUBS[path]=STUBS[path].replace('public class AamDropSafe','import net.minecraft.world.entity.Entity;import net.minecraft.nbt.CompoundTag;public class AamDropSafe')
 burnout=(src/'munition/MissileBurnout.java').read_text()
 path=P.replace('.','/')+'munition/MissileBurnout.java'
 STUBS[path]=STUBS[path].replace(method(STUBS[path],'public static int engineTicks('),method(burnout,'public static int engineTicks('))
 extend_stub(P+'munition.MissileBurnout','public static final String NBT_ENG="radar_eng_on";')
 STUBS[path]=STUBS[path].replace('public class MissileBurnout','import net.minecraft.world.entity.Entity;public class MissileBurnout')
 path=P.replace('.','/')+'BreadMissileVsSafety.java'
 STUBS[path]=STUBS[path].replace('public static double launchSpeedStackBpt(Object e){return 0;}','public static double launchSpeedStackBpt(Object e){return ((net.minecraft.world.entity.Entity)e).getPersistentData().getDouble("fixture_speed_stack");}')
 path=P.replace('.','/')+'fleet/FleetRound.java'
 STUBS[path]=STUBS[path].replace('return null;', 'return entity instanceof net.minecraft.world.entity.Entity m&&m.getPersistentData().getBoolean("fixture_fleet")?new FleetRound():null;',1)
 # Replace only the mock MGS with its original motion-stage body and original helpers.
 mgs=(src/'MissileGuidanceSystem.java').read_text()
 start=mgs.index('        GuidanceMode mode = GuidanceMode.fromString',mgs.index('    private static String guideMissile('))
 end=mgs.index('\n    private static boolean isInvalidVec',start)
 motion=mgs[start:end]
 imports='import com.yourname.radaraddon.guidance.*;import com.yourname.radaraddon.guidance.aam.*;import net.minecraft.world.entity.Entity;'
 constants='private static final double TERMINAL_PURSUIT_RANGE=14,LEAD_MAX_SECONDS=8;private static final Map<UUID,Vec3> PREV_TARGET_VEL_MPS=new HashMap<>();'
 guards=mgs[mgs.index('        boolean aam = className',mgs.index('    private static String guideMissile(')):mgs.index('        boolean terminalPhase =',mgs.index('    private static String guideMissile('))]
 head='''class $ {
 public static Vec3 lastTarget;
 public static void queueLaunchInertia(Object e){}public static void register(net.minecraft.world.entity.Entity e,long t){com.yourname.radaraddon.guidance.ir.IrSeekerFlight.cue(e,t);}public static void releaseToBreadGps(Object e){}
 public static void explodeNow(net.minecraft.world.entity.Entity e,ServerLevel l){e.alive=false;}
 public static String motion(Entity missile,Vec3 impactAim,Vec3 targetVelMps){
 Vec3 pos=missile.position(),vel=missile.getDeltaMovement(),centerPos=impactAim;
 double speed=vel.length(),distAim=pos.distanceTo(impactAim),horiz=Math.hypot(pos.x-centerPos.x,pos.z-centerPos.z);
 MissileFlightProfile profile=MissileFlightProfiles.forEntity(missile);
 String className=missile.getClass().getName().toLowerCase(); int fadongji=missile.tickCount;boolean agm1=false;
 com.yourname.radaraddon.fleet.FleetRound namedRound=com.yourname.radaraddon.fleet.FleetRound.of(missile);
 '''
 after='boolean terminalPhase=MissileSeekerRuntime.get(missile.getUUID()).phase==SeekerPhase.TERMINAL;\n'
 methods='\n'.join(method(mgs,s) for s in ['public static Vec3 computeInterceptPoint(','private static void applyAngularSteer(','private static String fmt('])
 before=(baseline/'src/main/java/com/yourname/radaraddon/MissileGuidanceSystem.java').read_text() if baseline else mgs
 methods+=schedule(before if baseline_only else mgs,'schedule')
 methods+=schedule(before,'baselineSchedule')
 constants+='public static final boolean HAS_BASELINE='+str(baseline is not None and not baseline_only).lower()+';'
 constants+='public static final boolean BASELINE_ONLY='+str(baseline_only).lower()+';'
 constants+='private static final int ARM_LOST_KEEP_TICKS=200;private static final Map<UUID,MissileTrackSnap> TRACK_DATA=new HashMap<>();private static final Map<UUID,Vec3> SMOOTH_TARGET_VEL=new HashMap<>();'
 # Execute unchanged upstream early-return blocks before the new scheduling block.
 no_snap=method(mgs[mgs.index('            boolean measuredRf = RadarGuidanceLink.managed(missile);'):],'if (snap == null) {')
 lost=method(mgs,'if (aamRes.outcome() == AamSeekerOutcome.LOST) {')
 methods+='''public static boolean guardedTick(Entity missile,Vec3 impactAim,boolean haveSnap,AamSeekerOutcome outcome){
 ServerLevel level=(ServerLevel)missile.level();UUID uuid=missile.getUUID();
 MissileSeekerRuntime runtime=MissileSeekerRuntime.get(uuid);AamKind aamKind=AamKind.fromEntity(missile);
 int fadongji=missile.tickCount,lostTicks=0;long shipIdFinal=missile.getPersistentData().getLong("target_ship");
 boolean measuredRf=true,reacquiringRf=false;Object snap=haveSnap?new Object():null;
 double distNow=missile.position().distanceTo(impactAim);AamSeekerResult aamRes=new AamSeekerResult(outcome);
 MissileTrackSnap track=new MissileTrackSnap(null,shipIdFinal,"farmissile1tanshe",fadongji,0);
 Set<UUID> ids=new HashSet<>();ids.add(uuid);Iterator<UUID> it=ids.iterator();it.next();
 '''+(no_snap+'\n'+lost).replace('continue;','return false;')+'''
 if(!schedule(missile,impactAim,measuredRf,64))return false;
 motion(missile,impactAim,Vec3.ZERO);return true;
 }'''
 stub(P+'MissileGuidanceSystem',head+guards+after+motion+constants+methods+'\n}')
 path=P.replace('.','/')+'MissileGuidanceSystem.java';STUBS[path]=STUBS[path].replace('public class MissileGuidanceSystem',imports+'\npublic class MissileGuidanceSystem')
 return runner(root,'RadarMotionReplay',[*extra,*real])

if __name__=='__main__':
 parser=argparse.ArgumentParser(add_help=False)
 parser.add_argument('--baseline',type=Path)
 parser.add_argument('--baseline-only',action='store_true')
 args,remaining=parser.parse_known_args();baseline=args.baseline;baseline_only=args.baseline_only
 if baseline_only and baseline is None:parser.error('--baseline-only requires --baseline')
 sys.argv=[sys.argv[0],*remaining]
 terminal.base_runner=replay
 handoff.run_fixture=terminal.run_terminal
 raise SystemExit(handoff.main())
