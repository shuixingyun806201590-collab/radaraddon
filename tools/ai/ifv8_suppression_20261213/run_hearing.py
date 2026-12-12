#!/usr/bin/env python3
"""Execute actual hearing logic; world/player/event boundaries are stateful fakes, MC Vec3/AABB are genuine.

Separate compile_api.py checks the actual Forge event and Minecraft API signatures.
"""
import hashlib
import importlib.util
import json
import os
from pathlib import Path
import shutil
import subprocess

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[2]
BASE = ROOT / 'src/main/java/com/yourname/radaraddon/ai/ground/ifv'


def sha(path): return hashlib.sha256(path.read_bytes()).hexdigest()


def main():
    spec = importlib.util.spec_from_file_location('prior_policy', HERE.parent/'ifv8_targets/run.py')
    prior = importlib.util.module_from_spec(spec); spec.loader.exec_module(prior)
    stubs = dict(prior.STUBS)
    stubs['net.minecraft.server.level.ServerLevel'] = stubs['net.minecraft.server.level.ServerLevel'].replace(
        'public boolean loaded=true;', 'public long time; public long getGameTime(){return time;} public boolean loaded=true;')
    stubs['net.minecraft.server.level.ServerPlayer'] = stubs['net.minecraft.server.level.ServerPlayer'].replace(
        'public long shipId;', 'public long shipId; public boolean sprinting,crouching,grounded; public boolean isSprinting(){return sprinting;} public boolean isCrouching(){return crouching;} public boolean onGround(){return grounded;}')
    stubs['com.yourname.radaraddon.RadarAddonMod'] = stubs['com.yourname.radaraddon.RadarAddonMod'].replace(
        'public class RadarAddonMod {', 'public class RadarAddonMod { public static final String MOD_ID="radaraddon";')
    stubs['net.minecraftforge.event.PlayLevelSoundEvent'] = '''
public class PlayLevelSoundEvent {
    public static final class AtEntity {
        private final net.minecraft.world.entity.Entity source; private final float volume;
        public boolean cancel, silent;
        public AtEntity(net.minecraft.world.entity.Entity source,float volume){this.source=source;this.volume=volume;}
        public net.minecraft.world.entity.Entity getEntity(){return source;}
        public net.minecraft.world.level.Level getLevel(){return source.level();}
        public boolean isCanceled(){return cancel;}
        public Object getSound(){return silent?null:this;}
        public float getNewVolume(){return volume;}
    }
}'''
    cmd = json.loads((HERE.parent/'ifv8_combat_20261213/evidence/api-command.json').read_text())
    javac = Path(cmd[0]); java = javac.with_name('java'); cp = cmd[cmd.index('-cp')+1]
    if not javac.is_file() or not all(Path(p).is_file() for p in cp.split(os.pathsep)):
        raise SystemExit('Missing genuine Java/MC dependency')
    build = HERE/'build/hearing'
    if build.exists(): shutil.rmtree(build)
    (build/'boundaries').mkdir(parents=True); (build/'empty').mkdir(); (build/'classes').mkdir()
    inputs = []
    for name, body in stubs.items():
        p = build/'boundaries'/Path(name.replace('.', '/')+'.java'); p.parent.mkdir(parents=True,exist_ok=True)
        p.write_text('package '+name.rsplit('.',1)[0]+';\n'+body+'\n'); inputs.append(p)
    production = [BASE/(name+'.java') for name in ('GroundIfvTarget','GroundIfvContact','GroundIfvNoise','GroundIfvHearingWorld','GroundIfvHearing')]
    before = {str(p.relative_to(ROOT)):sha(p) for p in production}
    evidence = HERE/'evidence'; evidence.mkdir(exist_ok=True)
    command = [str(javac),'-proc:none','-implicit:none','--release','17','-encoding','UTF-8','-sourcepath',str(build/'empty'),
               '-cp',cp,'-d',str(build/'classes')]+[str(p) for p in production+inputs+[HERE/'HearingChecks.java']]
    result = subprocess.run(command,text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
    (evidence/'hearing-javac.log').write_text(result.stdout)
    record = {'scope':'Actual production hearing logic with stateful MC world/player and Forge sound-event boundaries; genuine MC Vec3/AABB; separate genuine API compilation',
              'productionSources':before,'boundarySources':{str(p.relative_to(build)):sha(p) for p in inputs},'compileExitCode':result.returncode,
              'testSha256':sha(HERE/'HearingChecks.java')}
    if result.returncode == 0:
        run = subprocess.run([str(java),'-ea','-Xverify:all','-cp',str(build/'classes')+os.pathsep+cp,
                              'com.yourname.radaraddon.ai.ground.ifv.HearingChecks'],text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,timeout=30)
        (evidence/'hearing-behavior.log').write_text(run.stdout); record['behaviorExitCode']=run.returncode; print(run.stdout)
    else: print(result.stdout[:8000])
    record['unchangedDuringVerification'] = all(sha(ROOT/p)==h for p,h in before.items())
    (evidence/'hearing-result.json').write_text(json.dumps(record,ensure_ascii=False,indent=2)+'\n')
    raise SystemExit(0 if result.returncode==0 and record.get('behaviorExitCode')==0 and record['unchangedDuringVerification'] else 1)


if __name__ == '__main__': main()
