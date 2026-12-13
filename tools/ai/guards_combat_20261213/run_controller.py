#!/usr/bin/env python3
"""Complete production core callbacks and guard control flow with explicit external boundaries."""
import importlib.util,json,hashlib,shutil,subprocess
from pathlib import Path
HERE=Path(__file__).resolve().parent;ROOT=HERE.parents[2];BUILD=HERE/'build/controller';SRC=BUILD/'src';OUT=HERE/'evidence';JDK=Path('/workspace/scratch/6437c2debb1a/weather-vis3-runtime/jdk/jdk-17.0.21.1+2/bin')
if BUILD.exists():shutil.rmtree(BUILD)
SRC.mkdir(parents=True);OUT.mkdir(exist_ok=True)
def module(path,name):
 s=importlib.util.spec_from_file_location(name,path);m=importlib.util.module_from_spec(s);s.loader.exec_module(m);return m
m=module(HERE/'controller_facades.py','cf');boundary=dict(m.FACADES)
base=module(ROOT/'tools/ai/turret_weapons_20261213/secondary/behavior_facades.py','bf')
for key in ['net/minecraft/world/phys/Vec3.java','net/minecraft/world/phys/AABB.java']:boundary[key]=base.FACADES[key]
for p,s in boundary.items():
 d=SRC/p;d.parent.mkdir(parents=True,exist_ok=True);d.write_text(s)
prefix='com/yourname/radaraddon/ai/ground/'
files=['guards/GroundGuardCombat','guards/GroundGuardState','guards/GroundGuardRules','guards/GroundGuardGun','core/GroundCoreBlockEntity','ifv/GroundIfvTarget','ifv/GroundIfvFireGate']
hashes={}
for f in files:
 rel=prefix+f+'.java';s=ROOT/'src/main/java'/rel;d=SRC/rel;d.parent.mkdir(parents=True,exist_ok=True);d.write_bytes(s.read_bytes());hashes[rel]=hashlib.sha256(s.read_bytes()).hexdigest()
shutil.copy2(HERE/'GuardControllerChecks.java',SRC/'GuardControllerChecks.java')
cmd=[str(JDK/'javac'),'--release','17','-encoding','UTF-8','-d',str(BUILD/'classes'),*map(str,SRC.rglob('*.java'))]
r=subprocess.run(cmd,text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT);(OUT/'controller-javac.log').write_text(r.stdout)
if r.returncode:print(r.stdout);raise SystemExit(r.returncode)
r=subprocess.run([str(JDK/'java'),'-ea','-cp',str(BUILD/'classes'),'com.yourname.radaraddon.ai.ground.core.GuardControllerChecks'],text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
(OUT/'controller-behavior.log').write_text(r.stdout);print(r.stdout)
(OUT/'controller-result.json').write_text(json.dumps({'exit':r.returncode,'production_sources':hashes,'facades':sorted(boundary),'boundary':'Complete controller, lifecycle, core persistence callbacks, acquisition gate. Native guns, engine, device delegate and policy target feed are explicit observable boundaries; their implementations have separate tests.'},indent=2)+'\n')
raise SystemExit(r.returncode)
