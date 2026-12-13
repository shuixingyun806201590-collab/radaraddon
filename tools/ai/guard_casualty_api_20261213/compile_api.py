#!/usr/bin/env python3
"""Compile eight frozen casualty classes against genuine MC 1.20.1 / Forge 47.2 APIs.

The Forge overlay adds only official patched signatures to genuine Minecraft
classes. Unavailable mod/project dependencies are non-executable declarations
extracted from their actual source, preserving member visibility and generics.
This is not a full ForgeGradle build or a runtime Mixin application test.
"""
from pathlib import Path
import hashlib
import json
import os
import re
import shutil
import subprocess

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[2]
BASE = ROOT / 'src/main/java/com/yourname/radaraddon'
REFERENCES = Path('/workspace/scratch/ba11ae7bb8f9/guard-casualty-api-reference')
PRIOR = Path('/workspace/scratch/ba11ae7bb8f9/rpg-track-api-pinned-reads/src/main/java/com/yourname/radaraddon')
MANAGER = Path('/workspace/scratch/ba11ae7bb8f9/guard-casualty-reference/AIManagerBlockEntity.java')
ON_SHIP = Path('/workspace/scratch/b77c4cd2036e/turret-chain-reference/docs/ai/reference/decompiled/controlcraft-2.25.6/src/com/verr1/controlcraft/content/blocks/OnShipBlockEntity.java')
BUILD = HERE / 'build'
EVIDENCE = HERE / 'evidence'
VERIFIED = []

IMPORTS = '''
import java.util.*;
import java.util.function.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.effect.MobEffect;
import net.minecraftforge.registries.RegistryObject;
import org.slf4j.Logger;
import com.yourname.radaraddon.ai.ground.core.GroundCoreBlockEntity;
import com.verr1.taov.foundation.data.battles.AIVehicleBlackboard;
import com.verr1.taov.foundation.data.battles.AIDestroyType;
import com.verr1.taov.unstable.ai.core.Address;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.valkyrienskies.attachments.AIBlockNetwork;
import org.valkyrienskies.core.api.ships.LoadedServerShip;
import org.valkyrienskies.core.api.ships.ServerShip;
'''


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def source(path):
    text = re.sub(r'/\*.*?\*/|//[^\n]*', '', path.read_text(), flags=re.S)
    return re.sub(r'@(?:Nullable|NonnullType)\s*', '', text)


def checked(path, pattern, declaration=None):
    match = re.search(pattern, source(path), re.M)
    if match is None:
        raise AssertionError(f'Actual declaration absent: {path}: {pattern}')
    VERIFIED.append({'source': str(path), 'sha256': digest(path),
                     'source_declaration': re.sub(r'\s+', ' ', match[0]).strip(),
                     'emitted_declaration': declaration})
    return declaration


def methods(path, names):
    result = []
    for name in names:
        pattern = (r'^[ \t]*((?:(?:public|private|protected|static|final|synchronized|abstract)\s+)*'
                   r'(?:[\w.<>?,\[\] ]+)\s+' + re.escape(name) + r'\([^)]*\))\s*\{')
        found = list(re.finditer(pattern, source(path), re.M))
        if not found:
            raise AssertionError(f'Method absent in actual source: {path}: {name}')
        for match in found:
            header = re.sub(r'\s+', ' ', match[1]).strip()
            # Preserve access and static modifiers. Native replaces only the body.
            parts = re.match(r'((?:(?:public|private|protected|static|final|synchronized)\s+)*)(.*)', header)
            declaration = parts[1] + 'native ' + parts[2] + ';'
            VERIFIED.append({'source': str(path), 'sha256': digest(path),
                             'source_declaration': header, 'emitted_declaration': declaration})
            result.append(declaration)
    return '\n'.join(result)


def project_source(relative):
    for path in (BASE / relative, REFERENCES / 'project' / relative, PRIOR / relative):
        if path.is_file():
            return path
    raise FileNotFoundError(relative)


def write(name, body, imports=IMPORTS):
    path = BUILD / 'declarations' / (name.replace('.', '/') + '.java')
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text('package ' + name.rsplit('.', 1)[0] + ';\n' + imports + '\n' + body + '\n')
    return path


def main():
    EVIDENCE.mkdir(exist_ok=True)
    if BUILD.exists():
        shutil.rmtree(BUILD)
    (BUILD / 'classes').mkdir(parents=True)
    (BUILD / 'empty').mkdir()
    manifest = json.loads((HERE / 'reference-sources.json').read_text())
    for record in manifest:
        path = Path(record['path'])
        blob = path.read_bytes()
        assert digest(path) == record['sha256']
        assert hashlib.sha1(b'blob ' + str(len(blob)).encode() + b'\0' + blob).hexdigest() == record['upstream_blob']
    assert digest(MANAGER) == '8ddb00251ad5e7735fc7ac4bc5fb07e27e4c91ab40884b0e6014e7d28a90095a'
    command_ref = json.loads((HERE.parent / 'ifv8_combat_20261213/evidence/api-command.json').read_text())
    javac = Path(command_ref[0])
    javap = javac.with_name('javap')
    jars = [Path(p) for p in command_ref[command_ref.index('-cp') + 1].split(os.pathsep)
            if 'signatures-only' not in p and 'interface-only' not in p]
    overlay = HERE.parent / 'turret_blowoff_20261213/build/api/forge-signatures-only.jar'
    assert javac.is_file() and overlay.is_file() and all(p.is_file() for p in jars)
    generated = []
    # Extract the exact current source signatures, including package-private GroundCores methods.
    project = {
        'ai/ground/GroundPilots.java': ['coreTick', 'coreBroken', 'coreUnloaded', 'forget'],
        'ai/ground/body/GroundTankSpawner.java': ['building'],
        'ai/ground/body/GroundTaovTurret.java': ['inertiaMass'],
        'arena/TaovAiBridge.java': ['pooled'],
        'campaign/CampaignBodies.java': ['isRetiring'],
        'campaign/CampaignCombat.java': ['damage'],
        'campaign/CampaignSavedData.java': ['get', 'byShip'],
        'campaign/CampaignUnit.java': ['alive'],
        'crew/CrewShipScan.java': ['forEach'],
        'munitions/AiCombatMass.java': ['noteHpSpan', 'effectiveMass', 'sinkNow', 'discardAi'],
        'shipyard/ShipYardCaptureGuard.java': ['isActive'],
        'ai/ground/guards/GroundGuardCombat.java': ['supports', 'coreTick', 'coreRemoved', 'forget'],
        'ai/ground/guards/GroundGuardRules.java': ['supports'],
        'ai/ground/ifv/GroundIfvCombat.java': ['coreTick', 'coreRemoved', 'forget'],
        'ai/ground/debris/GroundTurretBlowoff.java': ['detach'],
        'ai/ground/core/GroundCores.java': ['loaded', 'removed'],
        'ai/ground/GroundTacTest.java': ['forget'],
        'ai/ground/GroundCrewHits.java': ['forget'],
        'ai/ground/gun/GroundTurretArmor.java': ['forget'],
        'ai/ground/gun/GroundGunRegistry.java': ['forget'],
        'ai/ground/GroundNavGoto.java': ['stop'],
        'vehicle/wheel/TrackRowWatch.java': ['forget'],
        'vehicle/wheel/TrackCrushQueue.java': ['forget'],
        'bread/procedures/ShellrackexplodeProcedure.java': ['execute'],
        'destruction/WeaponDestructionService.java': ['mayAlterSurface'],
        'world/ExistingBlockEntities.java': ['get'],
        'vs2/VsPhysics.java': ['isLiveLevel', 'shipAt', 'shipId', 'loadedShipById', 'shipLevel', 'worldPos', 'pointToWorld'],
        'diag/RadarDiagGate.java': ['on'],
        'diag/RadarDiagWeapons.java': ['kinetic'],
        'strike/StrikeZoneOps.java': ['protectsBlocks'],
        'magazine/MagazineBreakCause.java': ['markAp'],
    }
    for relative, selected in project.items():
        path = project_source(relative)
        name = 'com.yourname.radaraddon.' + relative[:-5].replace('/', '.')
        short = name.rsplit('.', 1)[1]
        checked(path, r'public\s+(?:final\s+)?class\s+' + short + r'\b')
        body = methods(path, selected)
        if short == 'CampaignUnit':
            body += '\n' + checked(path, r'public\s+String\s+blueprint\b', 'public String blueprint;')
            body += '\n' + checked(path, r'public\s+double\s+hp\b', 'public double hp;')
        generated.append(write(name, 'public class ' + short + ' {\n' + body + '\n}'))
    # Field signatures cannot be inferred from call sites; validate the actual declarations.
    path = project_source('RadarAddonMod.java')
    fields = [checked(path, r'public static final String MOD_ID\s*=\s*"radaraddon"', 'public static final String MOD_ID="radaraddon";'),
              checked(path, r'public static final Logger LOGGER\b', 'public static final Logger LOGGER=null;'),
              checked(path, r'public static final RegistryObject<Block> AMMO_MAGAZINE\b', 'public static final RegistryObject<Block> AMMO_MAGAZINE=null;')]
    generated.append(write('com.yourname.radaraddon.RadarAddonMod', 'public class RadarAddonMod {' + '\n'.join(fields) + '}'))
    path = project_source('ai/ground/core/GroundCoreRegistry.java')
    field = checked(path, r'public static final RegistryObject<BlockEntityType<GroundCoreBlockEntity>> CORE_BE\b',
                    'public static final RegistryObject<BlockEntityType<GroundCoreBlockEntity>> CORE_BE=null;')
    generated.append(write('com.yourname.radaraddon.ai.ground.core.GroundCoreRegistry', 'public class GroundCoreRegistry {' + field + '}'))
    for relative in ('block/entity/MagazineBlockEntity.java', 'magazine/MagazineDiagLog.java'):
        path = project_source(relative)
        short = path.stem
        checked(path, r'public\s+(?:final\s+)?class\s+' + short + r'\b')
        generated.append(write('com.yourname.radaraddon.' + relative[:-5].replace('/', '.'), 'public class ' + short + ' {}'))
    # TAOV inherited Create base is deliberately flattened to a genuine Forge BlockEntity.
    # Only methods actually present in each archived native owner are included.
    native = REFERENCES / 'native'
    manager_methods = methods(MANAGER, ['sendDestructionMessage', 'clearPlayerOn', 'getPlayersAround', 'generateLoots',
                                       'shouldGenerateLoot', 'lootNums', 'shouldAddProtection', 'protectionDuration'])
    manager_methods += '\n' + methods(native / 'TaovBlockEntityBase.java', ['aiNetwork'])
    manager_methods += '\n' + methods(ON_SHIP, ['getLoadedServerShip', 'getShipOrGroundID'])
    hp = checked(MANAGER, r'public double hpLeft\b', 'public double hpLeft;')
    generated.append(write('com.verr1.taov.blocks.ai_manager.AIManagerBlockEntity',
        'public class AIManagerBlockEntity extends BlockEntity { public AIManagerBlockEntity(BlockEntityType<?> t,BlockPos p,BlockState s){super(t,p,s);}'
        + hp + '\n' + manager_methods + '\n}'))
    path = native / 'AIVehicleBlackboard.java'
    fields = checked(path, r'public double hpRemain\b', 'public double hpRemain;') + '\n' + checked(path, r'public boolean dropLoots\b', 'public boolean dropLoots;')
    generated.append(write('com.verr1.taov.foundation.data.battles.AIVehicleBlackboard', 'public class AIVehicleBlackboard {' + fields + '}'))
    generated.append(write('com.verr1.taov.unstable.valkyrienskies.attachments.AIBlockNetwork',
                           'public class AIBlockNetwork {' + methods(native / 'AIBlockNetwork.java', ['getAttachedData']) + '}'))
    field = checked(native / 'TaovAISpawningUtils.java', r'public static final Address<AIVehicleBlackboard> AI_INFO\b',
                    'public static final Address<AIVehicleBlackboard> AI_INFO=null;')
    generated.append(write('com.verr1.taov.util.TaovAISpawningUtils', 'public class TaovAISpawningUtils {' + field + '}'))
    field = checked(native / 'TaovEffects.java', r'public static final RegistryEntry<MobEffect> SHIP_PROTECTION_EFFECT\b',
                    'public static final com.tterrag.registrate.util.entry.RegistryEntry<MobEffect> SHIP_PROTECTION_EFFECT=null;')
    generated.append(write('com.verr1.taov.index.TaovEffects', 'public class TaovEffects {' + field + '}'))
    generated.append(write('com.tterrag.registrate.util.entry.RegistryEntry',
                           'public class RegistryEntry<T> {' + methods(native / 'RegistryEntry.java', ['get']) + '}'))
    # Native AIManager kickAll passes a LoadedServerShip directly to clearPlayerOn(ServerShip,...).
    checked(MANAGER, r'LoadedServerShip ship = this.getLoadedServerShip\(\)')
    checked(MANAGER, r'clearPlayerOn\(ship, this.level\(\)\)')
    generated.append(write('org.valkyrienskies.core.api.ships.ServerShip', 'public interface ServerShip {}', ''))
    generated.append(write('org.valkyrienskies.core.api.ships.LoadedServerShip', 'public interface LoadedServerShip extends ServerShip {}', ''))
    generated.append(write('rbasamoyai.createbigcannons.base.PartialBlockDamageManager',
                           'public class PartialBlockDamageManager {' + methods(native / 'PartialBlockDamageManager.java', ['damageBlock']) + '}'))
    # Compile these small archived TAOV classes in full, including their real generic Address<T> key contract.
    native_full = [native / name for name in ('Blackboard.java', 'Address.java', 'AIDestroyType.java')]
    production = [BASE / name for name in (
        'ai/ground/guards/GroundGuardCasualties.java', 'ai/ground/guards/GroundGuardLife.java',
        'ai/ground/guards/GroundGuardNativeDeath.java', 'ai/ground/core/GroundCoreBlockEntity.java',
        'ai/ground/GroundShipReset.java', 'mixin/MixinGuardCriticalBlocks.java',
        'mixin/taov/MixinAIManagerGuardCasualty.java', 'mixin/cbc/MixinPartialBlockDamageManager.java')]
    hashes = {str(p.relative_to(ROOT)): digest(p) for p in production}
    cp = os.pathsep.join(map(str, [overlay] + jars))
    command = [str(javac), '--release', '17', '-proc:none', '-implicit:none', '-encoding', 'UTF-8',
               '-sourcepath', str(BUILD / 'empty'), '-cp', cp, '-d', str(BUILD / 'classes')]
    command += list(map(str, production + native_full + generated))
    result = subprocess.run(command, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    (EVIDENCE / 'api-command.json').write_text(json.dumps(command, indent=2) + '\n')
    (EVIDENCE / 'api-javac.log').write_text(result.stdout)
    (EVIDENCE / 'verified-declarations.json').write_text(json.dumps(VERIFIED, indent=2) + '\n')
    # Javac with -proc:none does not validate Mixin selectors. Check their native source/binary targets separately.
    gates = {}
    for name in ('tickAI', 'scheduleDiscardEvaluation', 'scheduleCrash', 'discardOnCondition', 'selfExplode', 'massDeadline'):
        gates['TAOV.' + name] = methods(MANAGER, [name])
    checked(MANAGER, r'protected double initialMass\b')
    checked(MANAGER, r'this.scheduleCrash\(\);')
    gates['TAOV.initialMass'] = 'protected double'
    gates['TAOV.discardOnCondition.scheduleCrash'] = 'Archived NO_MASS branch invokes this.scheduleCrash(); AFTER gate selector matches owner and ()V'
    mc_target = subprocess.run([str(javap), '-classpath', cp, '-p', '-s', 'net.minecraft.world.level.chunk.LevelChunk'],
                               text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    assert mc_target.returncode == 0
    target_descriptor = '(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Z)Lnet/minecraft/world/level/block/state/BlockState;'
    assert 'setBlockState(' in mc_target.stdout and target_descriptor in mc_target.stdout
    gates['MC.LevelChunk.setBlockState'] = target_descriptor
    gates['CBC.damageBlock'] = methods(native / 'PartialBlockDamageManager.java', ['damageBlock'])
    gates['CBC.floatCompatibilitySelector'] = 'Not present in official 5.8.3 reference; optional require=0 injection remains an explicit unvalidated compatibility path.'
    if result.returncode == 0:
        descriptors = subprocess.run([str(javap), '-classpath', str(BUILD / 'classes'), '-public', '-s',
            'com.yourname.radaraddon.ai.ground.guards.GroundGuardCasualties'], text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
        assert descriptors.returncode == 0
        for name, descriptor in {
            'hit': '(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;)V',
            'beforeBlockChange': '(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/block/state/BlockState;)V',
            'managerTick': '(Ljava/lang/Object;DD)V', 'managerCrash': '(Ljava/lang/Object;)V',
            'replacesExplosion': '(Ljava/lang/Object;)Z', 'forget': '(J)V',
        }.items():
            assert re.search(r'public static [^\n]* ' + name + r'\([^\n]*\);\s+descriptor: ' + re.escape(descriptor), descriptors.stdout)
            gates['compiledReflection.' + name] = descriptor
        (EVIDENCE / 'compiled-callback-descriptors.txt').write_text(descriptors.stdout)
    (EVIDENCE / 'mixin-targets.json').write_text(json.dumps(gates, indent=2) + '\n')
    record = {'scope': __doc__.strip(), 'compile_exit': result.returncode, 'production_count': len(production),
              'production_sources': hashes, 'unchanged': all(digest(ROOT / p) == h for p, h in hashes.items()),
              'actual_native_source_classes': {str(p): digest(p) for p in native_full},
              'declarations': {str(p.relative_to(BUILD)): digest(p) for p in generated},
              'real_jars': [{'path': str(p), 'sha256': digest(p)} for p in jars],
              'forge_signature_overlay': {'path': str(overlay), 'sha256': digest(overlay), 'executable': False,
                  'source_evidence': 'tools/ai/turret_weapons_20261213/api/evidence/forge-patches.json'},
              'native_source_hashes': {'AIManagerBlockEntity.java': digest(MANAGER), 'OnShipBlockEntity.java': digest(ON_SHIP)},
              'limits': ['Unavailable Create/TAOV/ControlCraft/VS/Registrate and project sibling binaries use source-verified declarations; inherited Create base flattened to genuine Forge BlockEntity.',
                         'VS LoadedServerShip-to-ServerShip covariance is evidenced by native AIManager use, not a VS binary.',
                         'CBC selectors verified against official fixed 5.8.3 source, not the unavailable createbigcannons-5.8.3edited.jar.',
                         'No runtime injection, native physics, loot/protection in a running game, full ForgeGradle build, reobfuscation, or packaged mod validation.']}
    (EVIDENCE / 'api-result.json').write_text(json.dumps(record, indent=2) + '\n')
    print(json.dumps({k: record[k] for k in ('compile_exit', 'production_count', 'unchanged')}))
    print(result.stdout, end='')
    raise SystemExit(result.returncode if record['unchanged'] else 1)


if __name__ == '__main__':
    main()
