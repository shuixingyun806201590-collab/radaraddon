"""Independent cross-boundary review: full runtime + real flight link/rack/directory.

Only world/device optics, ray answers, munitions, transport and Forge dispatch are
boundaries. Unlike the separate author harnesses, runtime and bridge call each
other here. Primitive Minecraft values are from the real 1.20.1 Mojmap jar.
"""
from pathlib import Path
import hashlib, importlib.util, json, os, subprocess, sys, tempfile

sys.dont_write_bytecode = True
HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]
JAVA = ROOT / 'src/main/java'
P = 'com/yourname/radaraddon/'

def module(name, path):
    spec = importlib.util.spec_from_file_location(name, path)
    obj = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(obj)
    return obj

def fixtures():
    server = module('review_server_fixtures', HERE.parent/'server/check_runtime.py')
    boundary, names = server.fixtures()
    link = module('review_link_fixtures', HERE.parent/'client_and_link/link_fixtures.py')
    combined = dict(link.S)
    for path, source in boundary.items():
        if path not in combined:
            combined[path] = source
    for name in ('OpticalVisibilityService', 'OpticalTargets', 'EoDiagnostics', 'OpticalReasons', 'net/EoStatePacket', 'net/EoNetwork'):
        combined[P+'eo/'+name+'.java'] = boundary[P+'eo/'+name+'.java']
    for path in list(combined):
        if path in ('StationProbe.java', 'LaserHoldProbe.java') or path in (
            'net/minecraft/core/BlockPos.java', 'net/minecraft/world/phys/Vec3.java',
            'net/minecraft/util/Mth.java', 'net/minecraft/nbt/CompoundTag.java',
            'net/minecraft/resources/ResourceLocation.java', 'net/minecraft/network/chat/Component.java'):
            del combined[path]
    key = 'net/minecraft/server/level/ServerLevel.java'
    combined[key] = combined[key].replace('public long getGameTime()', '''
        public Dimension dimension(){return new Dimension();}
        public static class Dimension { public net.minecraft.resources.ResourceLocation location(){
          return new net.minecraft.resources.ResourceLocation("test:world");}}
        public long getGameTime()''')
    key = P+'crew/CrewOpticalStations.java'
    combined[key] = combined[key].replace('public static boolean handle',
        'public static boolean configurationAllowed(Object level,Object rack,Object pod,Object player){return true;}public static boolean handle')
    key = P+'block/entity/LaserTargetingPodBlockEntity.java'
    combined[key] = combined[key].replace('public float getZoom(){return 1;}', '''
        public float zoom=1;public Vec3 aim=Vec3.ZERO;public double aimRange;
        public void setZoom(float value){zoom=value;}public float getZoom(){return zoom;}
        public Vec3 getAimPoint(){return aim;}public double getAimRange(){return aimRange;}
        public void eoSetObservation(Vec3 point,double range,long ship,boolean live){aim=point;aimRange=range;lasing=live;}
        public Vec3 eoRackOrigin(BlockPos rack){return eoOrigin();}
        public Vec3 eoRackDirection(BlockPos rack){return computeLookDir(getBlockState());}''')
    key = P+'eo/OpticalWeaponService.java'
    combined[key] = combined[key].replace('public static int fires;', '''
        public static WeaponSeekerMode mode=WeaponSeekerMode.LASER;
        public static WeaponSeekerMode mode(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p,Boolean liveLaser){return mode;}
        public static void configure(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p,WeaponSeekerMode m){mode=m;}
        public static net.minecraft.world.phys.Vec3 savedGpsAim(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return null;}
        public static int fires;''')
    names = list(dict.fromkeys(names + ['EoFlightLaserLink','EoRackDevice','EoRackStations','EoStations','EoRackSessionHistory']))
    production = [P+'eo/'+name+'.java' for name in names]
    combined = {path:source for path,source in combined.items() if path not in production}
    return combined, production

def main():
    sources, production = fixtures()
    runtime = Path('/workspace/scratch/6437c2debb1a/weather-vis3-runtime')
    javac = os.environ.get('RADAR_JAVAC', str(runtime/'jdk/jdk-17.0.21.1+2/bin/javac'))
    java = str(Path(javac).with_name('java'))
    classpath = os.pathsep.join(map(str, [runtime/'client-mojmap-1.20.1.jar', *sorted((runtime/'libraries').rglob('*.jar'))]))
    hashes, transcript = {}, []
    with tempfile.TemporaryDirectory(prefix='runtime-link-', dir=HERE) as temp:
        work = Path(temp)
        files = []
        for name, source in sources.items():
            path = work/'boundary'/name
            path.parent.mkdir(parents=True, exist_ok=True);path.write_text(source);files.append(str(path))
        for name in production:
            origin = JAVA/name
            if not origin.exists(): origin = HERE.parent/'server/baseline'/Path(name).name
            source = origin.read_bytes();hashes[str(origin.relative_to(ROOT))]=hashlib.sha256(source).hexdigest()
            path = work/'production'/name
            path.parent.mkdir(parents=True, exist_ok=True);path.write_bytes(source);files.append(str(path))
        files.append(str(HERE/'RuntimeLinkProbe.java'))
        commands = [[javac,'--release','17','-encoding','UTF-8','-cp',classpath,'-d',str(work/'out'),*files],
                    [java,'-cp',os.pathsep.join([str(work/'out'),classpath]),'RuntimeLinkProbe']]
        for command in commands:
            run = subprocess.run(command,capture_output=True,text=True,timeout=60)
            text = run.stdout+run.stderr;transcript.append(text);print(text,end='')
            if run.returncode:
                (HERE/'runtime-link-output.log').write_text(''.join(transcript))
                raise SystemExit(run.returncode)
    (HERE/'runtime-link-output.log').write_text(''.join(transcript))
    (HERE/'runtime-link-source-sha256.json').write_text(json.dumps(hashes,indent=2)+'\n')
    print(f'Compiled {len(production)} complete production classes, including interacting runtime and flight bridge.')

if __name__ == '__main__':main()
