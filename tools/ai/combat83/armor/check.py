"""N-54 core, target feed, controller, review and fire vetoes, with engine/native gun boundaries.

Supply a javac argument file containing -cp "..." for the mapped 1.20.1 dependencies.
--base HEAD runs these same scenarios with the pre-change sources.
"""
import argparse
import importlib.util
import os
from pathlib import Path
import subprocess
import sys
import tempfile

sys.dont_write_bytecode = True
here = Path(__file__).resolve().parent
tools = here.parents[1]
root = tools.parents[1]
prefix = 'com/yourname/radaraddon/'
prior = tools / 'guard_retarget_20261213'
spec = importlib.util.spec_from_file_location('guard_boundary', prior / 'check.py')
guard = importlib.util.module_from_spec(spec)
spec.loader.exec_module(guard)


def boundaries():
    files = guard.boundaries()

    def amend(name, old, new):
        path, = [k for k in files if k.endswith('/'+name+'.java')]
        assert old in files[path], name
        files[path] = files[path].replace(old, new)

    amend('FriendlySoldier', 'public java.util.UUID owner()', 'public boolean onFront(){return false;} public java.util.UUID owner()')
    amend('FriendlyArmor', 'public final class FriendlyArmor {', '''public final class FriendlyArmor {
        public static long ally, enemy;
        public static boolean frontAlly(net.minecraft.server.level.ServerLevel l,long id){return ally==id;}
        public static boolean frontEnemy(net.minecraft.server.level.ServerLevel l,long id){return enemy==id;}''')
    files[prefix+'campaign/FilmMode.java'] = '''package com.yourname.radaraddon.campaign;
        public class FilmMode {public static boolean filming; public static boolean hidden(net.minecraft.world.entity.Entity e){return filming;}}'''
    amend('GroundTacSight', 'public class GroundTacSight {', '''public class GroundTacSight {
        public long hit; public long hitHull(){return hit;}''')
    amend('GroundOpticalSight', 'final net.minecraft.server.level.ServerLevel level;',
          '''final net.minecraft.server.level.ServerLevel level;
             final GroundTacSight base;
             public static boolean trench, cover, missing, other, low;
             public static int firstShot;''')
    amend('GroundOpticalSight', 'level=l;', 'level=l; base=ignored;')
    amend('GroundOpticalSight', 'return level.visible', '''base.hit = 0;
        if (trench && ay<1.25 && level.time < firstShot) return false;
        if (cover && by<1.25) return false;
        if ((cover || low) && !missing) base.hit = other ? 99 : 81;
        return level.visible''')
    amend('NativeGunBoundary', 'return solved&&target!=null', '''return solved&&target!=null
        && (!com.yourname.radaraddon.ai.ground.GroundOpticalSight.low || target.position().y > 1.25)''')
    amend('NativeGunBoundary', 'new Vec3(0,1,0),250,target)', 'new Vec3(0,1,0),384,target)')
    return files


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('classpath', type=Path)
    parser.add_argument('--base')
    args = parser.parse_args()
    production = ('core/GroundCoreBlockEntity guards/GroundGuardCombat guards/GroundGuardState '
                  'guards/GroundGuardRules guards/GroundGuardGun guards/GroundGuardReview '
                  'ifv/GroundIfvFireGate ifv/GroundIfvTarget ifv/GroundIfvTargetRef ifv/GroundIfvTargetProvider '
                  'ifv/GroundIfvTargetBody ifv/GroundIfvTargetWorld ifv/GroundIfvTargets ifv/GroundIfvInfantry')
    with tempfile.TemporaryDirectory(prefix='front83-') as tmp:
        work = Path(tmp)
        src, out = work/'src', work/'out'
        out.mkdir()
        for name, content in boundaries().items():
            target = src/name
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_text(content, encoding='utf-8')
        for name in ['ai/ground/'+s for s in production.split()]+['campaign/soldier/SoldierSide']:
            rel = 'src/main/java/'+prefix+name+'.java'
            content = (root/rel).read_bytes() if not args.base else subprocess.check_output(
                ['git', 'show', args.base+':'+rel], cwd=root)
            (src/(prefix+name+'.java')).write_bytes(content)
        for source in (prior/'GuardRetargetChecks.java', here/'FrontArmorChecks.java'):
            (src/source.name).write_bytes(source.read_bytes())
        cp = args.classpath.read_text(encoding='utf-8-sig').strip().split(maxsplit=1)[1].strip('"')
        argfile = work/'args'
        argfile.write_text('-cp "'+str(out.as_posix())+os.pathsep+cp+'"', encoding='utf-8')
        subprocess.run(['javac', '-proc:none', '--release', '17', '-encoding', 'UTF-8', '-d', str(out),
                        '-sourcepath', str(src), '@'+str(argfile), *map(str, src.rglob('*.java'))], check=True, cwd=work)
        subprocess.run(['java', '-ea', '@'+str(argfile), 'com.yourname.radaraddon.ai.ground.core.FrontArmorChecks'],
                       check=True, cwd=work)
        subprocess.run(['java', '-ea', '@'+str(argfile), 'com.yourname.radaraddon.ai.ground.core.GuardRetargetChecks'],
                       check=True, cwd=work)


if __name__ == '__main__':
    main()
