#!/usr/bin/env python3
"""Run current native APS control paths plus the original-code fifth-shot counterexample."""
from pathlib import Path
import argparse, hashlib, importlib.util, json, os, shutil, subprocess

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]
SRC = ROOT / 'src/main/java/com/yourname/radaraddon'
PRIOR = ROOT / 'tools/ai/turret_weapons_20261213/aps'

def module(name, path):
    spec = importlib.util.spec_from_file_location(name, path)
    m = importlib.util.module_from_spec(spec); spec.loader.exec_module(m); return m

def method(s, declaration):
    start = s.index(declaration); end = s.index('{', start) + 1; depth = 1
    while depth:
        depth += (s[end] == '{') - (s[end] == '}'); end += 1
    return s[start:end]

def digest(p): return hashlib.sha256(p.read_bytes()).hexdigest()

def main():
    ap = argparse.ArgumentParser(); ap.add_argument('--jdk', type=Path, required=True)
    ap.add_argument('--baseline', default='ed9a201e6e3e0a3ff41f6fea7c6690ade97a9681'); args = ap.parse_args()
    build = HERE / 'build'; evidence = HERE / 'evidence'
    if build.exists(): shutil.rmtree(build)
    classes = build / 'classes'; classes.mkdir(parents=True); evidence.mkdir(exist_ok=True)
    f = module('sealed_aps_facades', PRIOR / 'facades.py')
    f.FACADES.update(module('sealed_aps_bridge', PRIOR / 'bridge_facades.py').FACADES)
    module('sealed_aps_ai', PRIOR / 'ai_facades.py').extend(f.FACADES)
    # New native API uses only existing vanilla setItem; preserve native insertion semantics at this boundary.
    key = 'net/minecraft/world/level/block/entity/RandomizableContainerBlockEntity'
    f.FACADES[key] = f.FACADES[key].replace('public abstract boolean canPlaceItem',
        'public void setItem(int slot,net.minecraft.world.item.ItemStack item){getItems().set(slot,item);setChanged();}public abstract boolean canPlaceItem')
    key = 'net/minecraft/world/entity/Entity'
    f.FACADES[key] = f.FACADES[key].replace('public boolean removed,friendly;',
        'public net.minecraft.world.level.Level world;public net.minecraft.world.level.Level level(){return world;}public boolean removed,friendly;')
    # Actual RadarFeBuffer.setStored has no dirty callback. Avoid reviving the old erroneous test observation.
    key = 'com/yourname/radaraddon/energy/RadarFeBuffer'
    f.FACADES[key] = f.FACADES[key].replace('dirty.run();', '')
    f.FACADES['net/minecraft/core/particles/ParticleTypes'] = 'public final class ParticleTypes {public static final Object FLASH=new Object();}'
    f.FACADES['com/yourname/radaraddon/bread/fx/BreadCombatEffects'] = '''public final class BreadCombatEffects {
      public static void particles(net.minecraft.server.level.ServerLevel l,Object p,net.minecraft.world.phys.Vec3 at,int n,double x,double y,double z,double speed){l.particles++;}
      public static void sound(net.minecraft.server.level.ServerLevel l,net.minecraft.sounds.SoundEvent s,net.minecraft.sounds.SoundSource source,net.minecraft.world.phys.Vec3 at,float v,float pitch){l.sounds.add(at);}
    }'''
    f.FACADES['com/yourname/radaraddon/campaign/CampaignGuardAps'] = '''public final class CampaignGuardAps {
      public static int calls,remaining=-1;
      public static void reconcile(net.minecraft.server.level.ServerLevel l,long ship,com.yourname.radaraddon.bread.hardkill.BreadApsBlockEntity be){
        calls++;if(remaining>=0){be.capSealedRounds(remaining);remaining=Math.min(remaining,be.rounds());}}
    }'''
    f.FACADES['com/yourname/radaraddon/ai/ground/guards/GroundGuardCombat'] = '''public final class GroundGuardCombat {
      public static void apsRoundSpent(net.minecraft.server.level.ServerLevel l,long ship,com.yourname.radaraddon.bread.hardkill.BreadApsBlockEntity be){}
    }'''
    fixtures = build / 'fixtures'; generated = f.write(fixtures)
    imports = '''package com.yourname.radaraddon.bread.hardkill;
import net.minecraft.core.*;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;import net.minecraft.world.item.ItemStack;import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;import net.minecraft.world.level.block.entity.*;import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;import net.minecraft.world.phys.BlockHitResult;import net.minecraft.network.chat.Component;
import com.yourname.radaraddon.contraption.weapon.ContraptionWeapons;import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
'''
    header = '''public class BreadApsLauncherBlock extends Block {
public static final DirectionProperty FACING=new DirectionProperty();public static final BooleanProperty POWERED=new BooleanProperty();
public static final IntegerProperty ROUNDS_2=new IntegerProperty(),ROUNDS_4=new IntegerProperty();
private final BreadApsColor color;private final int capacity;private final BreadApsKind kind;
public final BlockEntityType<BreadApsBlockEntity> type=new BlockEntityType<>();private final java.util.function.Supplier<BlockEntityType<BreadApsBlockEntity>> entityType=()->type;
public BreadApsLauncherBlock(BreadApsColor c,int n,BreadApsKind k){color=c;capacity=n;kind=k;}
public BlockState defaultBlockState(){return super.defaultBlockState().setValue(FACING,Direction.NORTH).setValue(POWERED,false).setValue(roundsProperty(),0);}
'''
    declarations = ['public static IntegerProperty roundsProperty(int capacity)', 'public IntegerProperty roundsProperty()',
        'public BreadApsColor color()', 'public int capacity()', 'public BreadApsKind kind()',
        'public <T extends BlockEntity> BlockEntityTicker<T> getTicker(', 'public InteractionResult use(',
        'private void reload(', 'void toggle(', 'public static void status(']
    launch = SRC / 'bread/hardkill/BreadApsLauncherBlock.java'
    extracted = {d: hashlib.sha256(method(launch.read_text(), d).encode()).hexdigest() for d in declarations}
    def launcher(source, path):
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(imports + header + '\n'.join(method(source, d) for d in declarations) + '\n}\n')
    target = fixtures / 'com/yourname/radaraddon/bread/hardkill/BreadApsLauncherBlock.java'
    launcher(launch.read_text(), target); generated.append(target)
    base_source = SRC / 'bread/hardkill/BreadApsBaseBlock.java'
    target = fixtures / 'com/yourname/radaraddon/bread/hardkill/BreadApsBaseBlock.java'
    target.write_text(imports + 'public class BreadApsBaseBlock extends Block {private final BreadApsColor color;public BreadApsBaseBlock(BreadApsColor c){color=c;}public BreadApsColor color(){return color;}\n' + method(base_source.read_text(), 'public net.minecraft.world.InteractionResult use(') + '\n}\n')
    generated.append(target)
    sources = [SRC / 'bread/hardkill' / name for name in ['BreadApsBlockEntity.java', 'BreadApsContraptionDevice.java',
        'BreadApsFrame.java', 'BreadApsEngage.java', 'BreadApsShipPower.java', 'BreadApsPower.java', 'BreadApsRules.java',
        'BreadApsKind.java', 'BreadApsColor.java', 'BreadApsEligibility.java']]
    sources += [SRC / 'ai/ground/secondary' / name for name in ['GroundTankAps.java', 'GroundTankApsLease.java']]
    before = {str(p.relative_to(ROOT)): digest(p) for p in sources + [launch, base_source]}
    def run(command, log):
        result = subprocess.run(list(map(str, command)), cwd=ROOT, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
        (evidence / log).write_text(result.stdout); return result
    command = [args.jdk / 'bin/javac', '--release', '17', '-proc:none', '-encoding', 'UTF-8', '-d', classes,
        *sources, *generated, HERE / 'SealedApsChecks.java']
    compiled = run(command, 'current-javac.log')
    if compiled.returncode: raise SystemExit(compiled.stdout)
    current = run([args.jdk / 'bin/java', '-ea', '-cp', classes, 'com.yourname.radaraddon.bread.hardkill.SealedApsChecks'], 'current.log')
    print(current.stdout, end='')
    if current.returncode: raise SystemExit(current.returncode)
    # Baseline compiles independently and overrides all four modified classes. Test mode uses only pre-existing APIs.
    old_sources = []; old_hashes = {}
    expected_blobs = {
        'BreadApsBlockEntity.java': '37b6c147bb7c2aeca6432aa11ab8f62812a69a71',
        'BreadApsEngage.java': '419452b7d8da9e72fab35032a72d60a7f200a2be',
        'GroundTankAps.java': '3b062bb20fc79224890d7a5ee648c6616a3c017e',
        'BreadApsLauncherBlock.java': '6ee24b6c99b5536e458a31181a8dab053ca216bd',
    }
    for p in [SRC / 'bread/hardkill/BreadApsBlockEntity.java', SRC / 'bread/hardkill/BreadApsEngage.java', SRC / 'ai/ground/secondary/GroundTankAps.java', launch]:
        raw = subprocess.check_output(['git', 'show', args.baseline + ':' + str(p.relative_to(ROOT))], cwd=ROOT)
        old_hashes[str(p.relative_to(ROOT))] = hashlib.sha1(b'blob ' + str(len(raw)).encode() + b'\0' + raw).hexdigest()
        if old_hashes[str(p.relative_to(ROOT))] != expected_blobs[p.name]:
            raise SystemExit('Baseline is not the exact integration source: ' + p.name)
        out = build / 'baseline' / p.name; out.parent.mkdir(exist_ok=True)
        if p == launch: launcher(raw.decode(), out)
        else: out.write_bytes(raw)
        old_sources.append(out)
    old_classes = build / 'baseline-classes'; old_classes.mkdir()
    old_compiled = run([args.jdk / 'bin/javac', '--release', '17', '-proc:none', '-cp', classes, '-d', old_classes, *old_sources], 'baseline-javac.log')
    if old_compiled.returncode: raise SystemExit(old_compiled.stdout)
    old = run([args.jdk / 'bin/java', '-ea', '-cp', str(old_classes) + os.pathsep + str(classes), 'com.yourname.radaraddon.bread.hardkill.SealedApsChecks', 'limit'], 'baseline.log')
    expected = old.returncode != 0 and 'fifth incoming round must survive' in old.stdout
    report = {'baseline': args.baseline, 'baselineGitBlobs': old_hashes, 'sourceSha256': before,
        'exactLauncherMethodsSha256': extracted, 'currentExit': current.returncode, 'baselineExit': old.returncode,
        'oldSourceFifthShotCounterexample': expected, 'sourcesUnchangedDuringTest': all(digest(ROOT / p) == h for p, h in before.items()),
        'boundary': 'Twelve complete production APS classes plus exact launcher/base interaction methods. Engine, NBT container, VS/Create frames and campaign persistence are declared fixtures; this is not a native game, VMOD, disk restart or ForgeGradle build.'}
    (evidence / 'result.json').write_text(json.dumps(report, indent=2) + '\n')
    (evidence / 'command.json').write_text(json.dumps(list(map(str, command)), indent=2) + '\n')
    print('Exact old source fifth-shot failure:', expected)
    if not expected or not report['sourcesUnchangedDuringTest']: raise SystemExit(1)

if __name__ == '__main__': main()
