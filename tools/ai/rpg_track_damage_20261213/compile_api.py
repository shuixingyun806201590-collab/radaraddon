#!/usr/bin/env python3
"""Compile the three RPG-track changes against actual Minecraft/Forge APIs.

No Minecraft or Forge replacement class is emitted. Unavailable project sibling
types are declaration facades, not implementations; javax Nullable is annotation
metadata. This is not a ForgeGradle/reobfuscation or in-game validation.
"""
import hashlib
import json
import os
from pathlib import Path
import subprocess
import tempfile

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[2]
BASE = ROOT / 'src/main/java/com/yourname/radaraddon'

IMPORTS = '''
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.Vec3;
import com.yourname.radaraddon.vehicle.wheel.WheelKind;
'''

DECLARATIONS = {
    'ai.ground.guards.GroundGuardCasualties': 'public class GroundGuardCasualties { public static native void hit(ServerLevel l,BlockPos p); }',
    'destruction.WeaponDestructionService': 'public class WeaponDestructionService { public static native boolean mayAlterSurface(ServerLevel l,BlockPos p); }',
    'vs2.VS2ReflectionHelper': 'public class VS2ReflectionHelper { public static native boolean isLiveMinecraftLevel(Level l); }',
    'vs2.VsPhysics': '''public class VsPhysics {
        public static native Object shipAt(Level l,BlockPos p);
        public static native Vec3 pointToLocal(Object ship,Vec3 p,boolean render);
        public static native Vec3 directionToLocal(Object ship,Vec3 p,boolean render);
    }''',
    'campaign.CampaignKind': 'public class CampaignKind { public native boolean mobile(); }',
    'campaign.CampaignUnit': 'public class CampaignUnit { public final CampaignKind kind=null; public Vec3 pos; }',
    'campaign.CampaignBases': 'public class CampaignBases { public static native CampaignUnit at(Level l,BlockPos p); }',
    'fleet.FleetPartBlock': 'public class FleetPartBlock extends Block { public FleetPartBlock(){super(Properties.of());} }',
    'fleet.FleetLauncherBlock': 'public class FleetLauncherBlock extends Block { public FleetLauncherBlock(){super(Properties.of());} }',
    'vehicle.wheel.TrackBlock': '''public class TrackBlock extends Block {
        public static final DirectionProperty FACING=net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING;
        public static final BooleanProperty SKIRT=BooleanProperty.create("skirt");
        public TrackBlock(){super(Properties.of());}
    }''',
    'vehicle.wheel.CarTireBlock': 'public class CarTireBlock { public static native Direction outboard(BlockState s); }',
    'vehicle.wheel.WheelTuning': 'public class WheelTuning { public static final double G=9.81; }',
    'vehicle.wheel.TrackDamage': '''public class TrackDamage {
        public static final int BELT=0,BIG_AP=0,AUTO_AP=1,HEAT=2;
        public static native double damage(int round,boolean fast,boolean skirt);
        public static native boolean armourPiercing(String key);
        public static native int part(WheelKind k,int type,int dy,int dz,int drop,double s,double y,int big);
    }''',
    'vehicle.wheel.TrackBlockEntity': '''public class TrackBlockEntity extends BlockEntity {
        public TrackBlockEntity(BlockPos p,BlockState s){super(null,p,s);}
        public native WheelKind kind(); public native int cellType(); public native int endDy(); public native int endDz();
        public native int activeDrop(); public native int bigCode();
        public native boolean applyHit(int part,double damage,Vec3 at,boolean heat);
        public native boolean applyHit(int part,double damage,Vec3 at,boolean heat,boolean small,Vec3 velocity,int round);
    }''',
    'vehicle.wheel.GiantSprocketBlockEntity': '''public class GiantSprocketBlockEntity extends BlockEntity {
        public GiantSprocketBlockEntity(BlockPos p,BlockState s){super(null,p,s);}
        public native void applyHit(Vec3 p,double damage,boolean heat,boolean small,boolean beltOnly);
    }''',
    'vehicle.wheel.GiantParts': '''public class GiantParts {
        public static native GiantKind kindOf(BlockState s);
        public static native GiantSprocketBlockEntity master(Level l,BlockPos p);
    }''',
    'vehicle.wheel.GiantKind': 'public enum GiantKind {;}',
}


def digest(p):
    return hashlib.sha256(p.read_bytes()).hexdigest()


def main():
    reference = json.loads((HERE.parent / 'ifv8_combat_20261213/evidence/api-command.json').read_text())
    javac = reference[0]
    jars = [Path(p) for p in reference[reference.index('-cp') + 1].split(os.pathsep)]
    if not Path(javac).is_file() or not all(p.is_file() for p in jars):
        raise SystemExit('Genuine Minecraft/Forge/JDK dependencies unavailable')
    files = [BASE / name for name in ('bread/rpg/BreadRpgBlockBreak.java', 'vehicle/wheel/TrackArmor.java',
                                      'vehicle/wheel/GiantArmor.java', 'bread/rpg/BreadRpgCell.java', 'vehicle/wheel/WheelKind.java')]
    report = {'scope': __doc__.strip(), 'changed_production_classes': 3, 'total_production_classes': len(files),
              'production_sources': {str(p.relative_to(ROOT)): digest(p) for p in files},
              'dependencies': [{'path': str(p), 'sha256': digest(p)} for p in jars]}
    with tempfile.TemporaryDirectory(prefix='rpg-track-api-') as temporary:
        work = Path(temporary)
        declarations = []
        for suffix, body in DECLARATIONS.items():
            name = 'com.yourname.radaraddon.' + suffix
            p = work / 'declarations' / (name.replace('.', '/') + '.java')
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text('package ' + name.rsplit('.', 1)[0] + ';\n' + IMPORTS + '\n' + body + '\n')
            declarations.append(p)
        p = work / 'declarations/javax/annotation/Nullable.java'; p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text('package javax.annotation; public @interface Nullable {}\n'); declarations.append(p)
        empty = work / 'empty'; empty.mkdir()
        classes = work / 'classes'; classes.mkdir()
        command = [javac, '--release', '17', '-proc:none', '-implicit:none', '-encoding', 'UTF-8',
                   '-sourcepath', str(empty), '-cp', os.pathsep.join(map(str, jars)), '-d', str(classes)]
        result = subprocess.run(command + list(map(str, files + declarations)), capture_output=True, text=True)
        report['compile_exit'] = result.returncode
        report['compiler_output'] = result.stdout + result.stderr
        report['declarations'] = {str(p.relative_to(work)): digest(p) for p in declarations}
        report['unchanged'] = all(digest(ROOT / name) == h for name, h in report['production_sources'].items())
    evidence = HERE / 'evidence'; evidence.mkdir(exist_ok=True)
    (evidence / 'api-result.json').write_text(json.dumps(report, ensure_ascii=False, indent=2) + '\n')
    print(json.dumps({k: report[k] for k in ('compile_exit', 'changed_production_classes', 'total_production_classes', 'unchanged')}))
    print(report['compiler_output'], end='')
    raise SystemExit(result.returncode if report['unchanged'] else 1)


if __name__ == '__main__':
    main()
