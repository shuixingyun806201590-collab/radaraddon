"""python check.py named-cp.args game-directory scratch [release.jar]"""
from pathlib import Path
import tempfile, subprocess, sys, os, json
tests = Path(__file__).resolve().parent
root = tests.parents[2]
src = root / 'src/main/java/com/yourname/radaraddon'
mods = Path(sys.argv[2]) / 'mods'
libs = Path(sys.argv[1]).read_text(encoding='utf-8-sig').split('"')[1]
targets = ['vmod.MixinPlacementEntities','xaero.MixinXaeroFrame']
with tempfile.TemporaryDirectory(dir=sys.argv[3]) as tmp:
    out = Path(tmp)
    jars = [next(mods.glob(p)) for p in ['VMod-*.jar','XaerosWorldMap_*.jar']]
    import zipfile, shutil
    jars = [shutil.copyfile(p, out/p.name) for p in jars]
    with zipfile.ZipFile(next(mods.glob("valkyrienskies-120-*.jar"))) as vs:
        primitives = out/"primitives.jar"
        primitives.write_bytes(vs.read("META-INF/jars/joml-primitives-1.10.0.jar"))
        jars.append(primitives)
    cp = os.pathsep.join([out.as_posix(), *sys.argv[4:], *(p.as_posix() for p in jars), libs])
    (out/'class.args').write_text('-cp "' + cp.replace('\\','/') + '"', encoding='utf8')
    files = [tests.parent/p for p in ['vs_idle/ProbeService.java','capital90/CapitalChecks.java','combat84/BackgroundCheck.java']]
    files.extend([src/'world/TerrainPacing.java',src/'world/FlightFramePressure.java',src/'campaign/CityPlanningSlice.java'])
    if len(sys.argv)==4:
        files += [src/'mixin'/(p.replace('.','/')+'.java') for p in targets]
    subprocess.run(['javac','-encoding','UTF-8','--release','17','-proc:none','@class.args','-d',tmp,*files,
                    tests/'Weave92.java',tests/'StreamChecks.java'],cwd=tmp,check=True)
    service = out/'META-INF/services'
    service.mkdir(parents=True)
    for key in ['IMixinService','IGlobalPropertyService']:
        (service/('org.spongepowered.asm.service.'+key)).write_text("Weave92\n")
    config = dict(required=True,minVersion='0.8.5',package='com.yourname.radaraddon.mixin',
                  compatibilityLevel='JAVA_17',mixins=targets)
    (out/'fix92.mixins.json').write_text(json.dumps(config))
    for name in ['world.CapitalChecks','world.StreamChecks','campaign.BackgroundCheck','Weave92']:
        test = 'com.yourname.radaraddon.'+name if '.' in name else name
        subprocess.run(['java','-ea','-Xmx256m','@class.args',test],cwd=tmp,check=True)
