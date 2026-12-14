"""JDK 17. Run from repo after compileJava with the local beta.10 pack directory as argv[1]."""
from pathlib import Path
import json, os, subprocess, sys, tempfile, zipfile

tests = Path(__file__).resolve().parent
pack = Path(sys.argv[1]).resolve()
lib = pack.parents[1] / 'libraries'
out = Path(tempfile.mkdtemp(prefix='vs-idle-', dir=sys.argv[2] if len(sys.argv)>2 else None))
print(out, flush=True)
woven = out/'woven'
vs = next((pack/'mods').glob('valkyrienskies-120-2.3.0-beta.10.jar'))
kotlin = next((pack/'mods').glob('kotlinforforge-*.jar'))
cp = [woven, out, vs, kotlin]
for mod in [vs, kotlin]:
    with zipfile.ZipFile(mod) as jar:
        for name in jar.namelist():
            if name.endswith('.jar') or name == 'KrunchJni64.dll':
                path = out / Path(name).name
                path.write_bytes(jar.read(name))
                if name.endswith('.jar'):
                    cp.append(path)
for folder in ['org/joml/joml','it/unimi/dsi/fastutil','com/google/guava/guava/31.1-jre',
               'org/apache/logging/log4j/log4j-api','org/apache/logging/log4j/log4j-core','org/slf4j/slf4j-api','org/apache/commons/commons-lang3',
               'com/google/code/gson/gson','org/spongepowered/mixin/0.8.5']:
    cp.extend((lib/folder).rglob('*.jar'))
cp.extend((lib/'org/ow2/asm').glob('*/9.7.1/*.jar'))
cp.append(Path(sys.argv[3] if len(sys.argv)>3 else 'build/classes/java/main').resolve())
classpath = os.pathsep.join(map(str,cp))
services = out/'META-INF/services'
services.mkdir(parents=True)
for name in ['IMixinService','IGlobalPropertyService']:
    (services/('org.spongepowered.asm.service.'+name)).write_text('ProbeService\n')
config = dict(required=True, minVersion='0.8.5', package='com.yourname.radaraddon.mixin.vs',
              compatibilityLevel='JAVA_17', mixins=['MixinKrunchWorldPreStep','MixinKrunchIslandTiming',
              'MixinPhysShipApplyQueuedForces','MixinGameTickForceApplier','MixinVsInducerMeter','MixinVsIslandBudget'])
(out/'probe.mixins.json').write_text(json.dumps(config))
java = ['java','-ea','-Xmx384m','-Djava.library.path='+str(out),'-cp',classpath]
javac = ['javac','-encoding','UTF-8','-proc:none','-cp',classpath,'-d',str(out)]
subprocess.run(javac+[tests/'ProbeService.java'], cwd=out, check=True)
# Also weave the pack's actual thread-fix redirects, in both discovery orders.
# Use a separate destination to keep the standalone callback tests unchanged.
vsafe = next((pack/'mods').glob('vsafe-forge-1201-*.jar'), None)
if vsafe:
    with zipfile.ZipFile(vsafe) as jar:
        conf = json.loads(jar.read('vsafe-common.mixins.json'))
    compat = dict(required=True, minVersion='0.8.5', package=conf['package'],
                  compatibilityLevel='JAVA_17', mixins=['threadfix.VSPhysicsPipelineStageMixin'])
    (out/'vsafe.probe.json').write_text(json.dumps(compat))
    for order in ['before','after']:
        dest = out/('vsafe-'+order)
        subprocess.run(java[:-1]+[classpath+os.pathsep+str(vsafe),'ProbeService',dest,order],cwd=out,check=True)
        code = subprocess.check_output(['javap','-p','-c','-classpath',str(dest),
                'org.valkyrienskies.core.impl.shadow.Aq'],cwd=out,text=True)
        calls = [line for line in code.splitlines() if 'invoke' in line and '// Method' in line]
        assert sum('vsafe_ApplyForces' in line for line in calls)==2
        assert not any('radar$plain' in line or 'radar$lookup' in line for line in calls)
        assert any('radar$backlog' in line for line in calls)
        print('PASS VSafe',order,'both guarded callbacks, backlog active',flush=True)
subprocess.run(java+['ProbeService',woven], cwd=out, check=True)
# Reuse the repository's native test world, unchanged collision parameters and voxel builder.
base = (tests.parent/'NativeProbe.java').read_text(encoding='utf8').split('   var a=body(')[0]
src = out/'NativeProbe.java'
src.write_text('package com.yourname.radaraddon.vs2;\n'+base+(tests/'IdleTest.inc').read_text(encoding='utf8'),encoding='utf8')
subprocess.run(javac+[src], cwd=out, check=True)
subprocess.run(java+['com.yourname.radaraddon.vs2.NativeProbe','8','8','4','16','hollow'], cwd=out, check=True)
