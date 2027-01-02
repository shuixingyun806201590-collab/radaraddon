"""Execute the real runtime scheduler/consumer on a detached logical IR round.

The seeker and device eligibility are controllable boundaries. Separate effect
fixtures execute their real implementations; here observer cadence, command
expiry and one physics advance are verified through MunitionRuntime.tick().
"""
from pathlib import Path
import subprocess
import tempfile

import test_munition_farflight_runtime as base
from munition_registry_test_support import NAMES


P = 'com/yourname/radaraddon/'
PREFIX = 'src/main/java/' + P

HARNESS = r'''
import com.yourname.radaraddon.munition.runtime.*;
import com.yourname.radaraddon.munition.terrain.*;
import com.yourname.radaraddon.heliircm.HeliIrcmService;
import com.yourname.radaraddon.MissileGuidanceSystem;
import net.minecraft.server.level.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import java.util.UUID;
public class IrcmRuntimeHarness {
 static int checks;
 static void check(boolean value,String text){if(!value)throw new AssertionError(text);checks++;}
 static void near(double value,double expected,String text){check(Math.abs(value-expected)<1e-10,text+" actual="+value+" expected="+expected);}
 static void tick(ServerLevel level){level.time++;MunitionRuntime.get(level).tick();AmmoChunkLeases.tick(level);}
 static void load(ServerLevel level,int x,int z){LevelChunk c=new LevelChunk();c.pos=new ChunkPos(x,z);level.source.chunks.put(c.pos.toLong(),c);}
 static void direction(MunitionRecord r,boolean shifted,String label){
  check(r.command.guidance.active,label+" has active command");
  near(r.command.guidance.x,shifted?1:0,label+" x");
  near(r.command.guidance.z,shifted?0:1,label+" z");
  near(r.seekerObservation.x,0,label+" raw observation x");
  near(r.seekerObservation.z,1,label+" raw observation z");
 }
 public static void main(String[] args){
  ServerLevel level=new ServerLevel();level.time=-1;
  for(int x=-4;x<=4;x++)for(int z=-4;z<=4;z++)load(level,x,z);
  MunitionRuntime runtime=MunitionRuntime.get(level);
  MunitionRecord r=new MunitionRecord(new UUID(0,0),3);
  r.state.elapsedSeconds=1;r.state.positionY=160;r.state.velocityZ=40;r.virtual=true;
  r.representation=RepresentationAdapter.prepare(level,r);
  r.representation.getPersistentData().putLong("test_ir_ship",7);
  MunitionSavedData.get(level).records.put(r.id,r);
  tick(level); // phase zero: observe once, then consume, then advance.
  direction(r,true,"first tick effect");
  check(r.virtual&&level.getEntity(r.id)==null,"detached representation receives effect without world entity scan");
  check(MissileGuidanceSystem.observes==1,"first tick observes once");
  check(HeliIrcmService.calls==1,"first tick queries coverage once");
  check(runtime.metrics.steps==1,"first tick advances physics once");near(r.state.elapsedSeconds,1.05,"first tick elapsed");
  near(r.command.guidance.expiresAtSeconds,1.25,"initial observation expiry");
  check(r.seekerTick==0,"original observation time stored");

  HeliIrcmService.enabled=false;
  tick(level); // no observation is due: removal must still revoke the previous effect.
  direction(r,false,"removed device on intervening tick");
  check(MissileGuidanceSystem.observes==1,"removal does not run seeker or fuze again");
  check(HeliIrcmService.calls==2,"intervening physics tick rechecks coverage");
  check(runtime.metrics.steps==2,"intervening tick advances once");near(r.state.elapsedSeconds,1.10,"removal elapsed");
  near(r.command.guidance.expiresAtSeconds,1.25,"removal does not extend expiry");
  check(r.seekerTick==0,"consumer does not refresh observation tick");

  HeliIrcmService.enabled=true;tick(level);
  direction(r,true,"reentry before next observation");
  check(MissileGuidanceSystem.observes==1,"reentry does not resample");
  near(r.command.guidance.expiresAtSeconds,1.25,"reentry keeps original expiry");
  double elapsed=r.state.elapsedSeconds;long steps=runtime.metrics.steps;int calls=HeliIrcmService.calls;
  runtime.tick();
  near(r.state.elapsedSeconds,elapsed,"duplicate world callback does not advance");
  check(runtime.metrics.steps==steps&&HeliIrcmService.calls==calls&&MissileGuidanceSystem.observes==1,
      "duplicate callback does not consume or observe twice");

  HeliIrcmService.enabled=false;tick(level);direction(r,false,"second exit before observation");
  check(MissileGuidanceSystem.observes==1,"three intervening ticks retain one observation");
  near(r.command.guidance.expiresAtSeconds,1.25,"last intervening tick preserves expiry");
  HeliIrcmService.enabled=true;tick(level);direction(r,true,"next scheduled observation");
  check(MissileGuidanceSystem.observes==2&&r.seekerTick==4,"next observation follows original four tick phase");
  check(runtime.metrics.steps==5,"five world ticks equal five physics steps");near(r.state.elapsedSeconds,1.25,"five tick elapsed");
  near(r.command.guidance.expiresAtSeconds,1.45,"only real observation advances expiry");

  // The consumer must use the current representation's track, not an earlier cached target.
  calls=HeliIrcmService.calls;r.representation.getPersistentData().putLong("test_ir_ship",0);tick(level);
  direction(r,false,"current representation no longer has a ship track");
  check(HeliIrcmService.calls==calls&&MissileGuidanceSystem.observes==2,"lost identity does not query device or resample");
  near(r.command.guidance.expiresAtSeconds,1.45,"identity loss retains raw expiry");
  runtime.campaignIntercept(r.id);
  check(r.id.equals(com.yourname.radaraddon.heliircm.HeliIrcmAutoDispense.released),"virtual termination releases logical missile");
  MunitionRuntime.clearAll();AmmoChunkLeases.clearAll();AmmoBaseHeightService.setEnabled(false);
  System.out.println("PASS runtime checks="+checks);
 }
}'''


def _stubs():
    stubs = base.runtime_stubs()
    stubs.pop('FarRuntimeHarness.java', None)
    stubs[P + 'flight/MissileTuning.java'] = '''package com.yourname.radaraddon.flight;
public final class MissileTuning {public static MissileFlightScale get(net.minecraft.server.level.ServerLevel l){return MissileFlightScale.DEFAULT;}}'''
    stubs[P + 'MissileGuidanceSystem.java'] = '''package com.yourname.radaraddon;
public final class MissileGuidanceSystem {public static int observes;
public static void refreshLogicalSeeker(net.minecraft.server.level.ServerLevel l,net.minecraft.world.entity.Entity e){
 observes++;e.getPersistentData().putLong("test_ir_at",l.getGameTime());
 com.yourname.radaraddon.munition.runtime.CloseMissileCommand.offer(e,new net.minecraft.world.phys.Vec3(0,0,1));}}'''
    stubs[P + 'guidance/ir/IrSeekerState.java'] = '''package com.yourname.radaraddon.guidance.ir;
public class IrSeekerState {public long lastStep,ship;public double aimRange=100;
public net.minecraft.world.phys.Vec3 aimDir=new net.minecraft.world.phys.Vec3(0,0,1),aimVel=net.minecraft.world.phys.Vec3.ZERO;}'''
    stubs[P + 'guidance/ir/IrSeekerStore.java'] = '''package com.yourname.radaraddon.guidance.ir;
public class IrSeekerStore {public static IrSeekerState load(net.minecraft.nbt.CompoundTag tag){
IrSeekerState s=new IrSeekerState();s.ship=tag.getLong("test_ir_ship");s.lastStep=tag.getLong("test_ir_at");return s;}}'''
    stubs[P + 'guidance/ir/IrSeekerFlight.java'] = '''package com.yourname.radaraddon.guidance.ir;
public class IrSeekerFlight {
public static boolean owns(net.minecraft.world.entity.Entity e){return true;}
public static long ircmTargetShip(IrSeekerState s){return s.ship;}
public static net.minecraft.world.phys.Vec3 ircmDirection(net.minecraft.world.entity.Entity e,net.minecraft.world.phys.Vec3 p,net.minecraft.world.phys.Vec3 v,net.minecraft.world.phys.Vec3 a,net.minecraft.world.phys.Vec3 av){return new net.minecraft.world.phys.Vec3(1,0,0);}}'''
    stubs[P + 'heliircm/HeliIrcmService.java'] = '''package com.yourname.radaraddon.heliircm;
public class HeliIrcmService {public static boolean enabled=true;public static int calls;
public static net.minecraft.world.phys.Vec3 offsetAim(net.minecraft.server.level.ServerLevel l,long ship,java.util.UUID id,net.minecraft.world.phys.Vec3 p,net.minecraft.world.phys.Vec3 a,net.minecraft.world.phys.Vec3 v){calls++;return enabled&&ship==7?a.add(48,0,0):a;}}'''
    return stubs


def run(root, java, javac, source_overrides=None):
    root = Path(root)
    source = root / PREFIX
    overrides = source_overrides or {}
    stubs = _stubs()
    names = ['flight/' + name + '.java' for name in (
        'MunitionProfile', 'MunitionState', 'FlightCommand', 'FlightGuidance', 'ControlSurfaceProfile',
        'FlightMassCenters', 'FlightAssemblyInput', 'FlightAssemblyModule', 'FlightAssemblyEngine',
        'EnvironmentSnapshot', 'FlightStepResult', 'FlightScratch', 'FlightKernelWork', 'FlightSample',
        'FlightWrite', 'MissileFlightScale')]
    names += ['munition/runtime/MunitionPresentationPolicy.java', 'vs2/WorldShipRayKind.java']
    names += [p.relative_to(source).as_posix() for p in (source / 'munition/terrain').glob('*.java')]
    names += ['munition/runtime/' + name + '.java' for name in (
        'MunitionRecord', 'MunitionHandle', 'MunitionCodec', 'MunitionSavedData', 'RepresentationAdapter',
        'MunitionRuntime', 'MunitionMetrics', 'MunitionTiming', 'MunitionInteractionFrame',
        'CloseMissileCommand', 'GlideBombGuidance', *NAMES)]
    names = list(dict.fromkeys(name for name in names if P + name not in stubs))
    with tempfile.TemporaryDirectory(prefix='heli-ircm-runtime-') as folder:
        work = Path(folder)
        for name, body in stubs.items():
            path = work / 'src' / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(body, encoding='utf-8')
        for name in names:
            relative = PREFIX + name
            body = overrides.get(relative, overrides.get(name))
            if body is None:
                body = (source / name).read_text(encoding='utf-8')
            if isinstance(body, bytes):
                body = body.decode('utf-8')
            path = work / 'src' / P / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(body, encoding='utf-8')
        (work / 'src/IrcmRuntimeHarness.java').write_text(HARNESS, encoding='utf-8')
        output = work / 'out'
        output.mkdir()
        compile_result = subprocess.run([str(javac), '-encoding', 'UTF-8', '-d', str(output),
                                         *map(str, sorted((work / 'src').rglob('*.java')))],
                                        cwd=root, capture_output=True, text=True)
        if compile_result.returncode:
            raise RuntimeError('runtime fixture compilation failed:\n' + compile_result.stdout + compile_result.stderr)
        result = subprocess.run([str(java), '-cp', str(output), 'IrcmRuntimeHarness'],
                                cwd=root, capture_output=True, text=True)
        if result.returncode:
            raise AssertionError('runtime fixture behavior failed:\n' + result.stdout + result.stderr)
        return {'output': result.stdout.strip(), 'production_classes': names}
