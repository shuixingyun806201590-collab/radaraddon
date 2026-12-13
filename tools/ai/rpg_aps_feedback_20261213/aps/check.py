#!/usr/bin/env python3
"""Exercise real APS NBT/display lifecycle with explicit engine and Create boundaries.

Uses the real RadarFeBuffer (setStored does NOT call setChanged) and inline server
execute semantics. Native VMOD/Forge execution is not simulated or claimed.
"""
from pathlib import Path
import argparse, hashlib, importlib.util, json, shutil, subprocess

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]
BASE = ROOT / 'src/main/java/com/yourname/radaraddon'
OLD = ROOT / 'tools/ai/turret_weapons_20261213/aps'

def module(name, path):
    spec = importlib.util.spec_from_file_location(name, path)
    value = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(value)
    return value

def method(source, signature):
    start = source.index(signature)
    end = source.index('{', start) + 1
    depth = 1
    while depth:
        depth += (source[end] == '{') - (source[end] == '}')
        end += 1
    return source[start:end]

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--baseline', default='ab8e07bf7db3ecbc24d4021ddbc3eb640ffa4494')
    ap.add_argument('--javac', default=shutil.which('javac'))
    ap.add_argument('--java', default=shutil.which('java'))
    args = ap.parse_args()
    if not args.javac or not args.java:
        ap.error('Provide --javac and --java from an installed JDK 17 or newer')
    build = HERE / 'build'
    evidence = HERE / 'evidence'
    if build.exists(): shutil.rmtree(build)
    build.mkdir(); evidence.mkdir(exist_ok=True)
    f = module('aps_state_facades', OLD / 'facades.py')
    f.FACADES.update(module('aps_state_bridge', OLD / 'bridge_facades.py').FACADES)
    module('aps_state_ai', OLD / 'ai_facades.py').extend(f.FACADES)
    del f.FACADES['com/yourname/radaraddon/energy/RadarFeBuffer']
    f.FACADES['net/minecraft/util/Mth'] = 'public final class Mth {public static int clamp(int n,int lo,int hi){return Math.max(lo,Math.min(hi,n));}}'
    f.FACADES['net/minecraftforge/energy/EnergyStorage'] = '''public class EnergyStorage implements IEnergyStorage {
      protected int energy,capacity,maxReceive,maxExtract;
      public EnergyStorage(int c,int r,int e){capacity=c;maxReceive=r;maxExtract=e;}
      public int receiveEnergy(int n,boolean simulate){int got=Math.min(capacity-energy,Math.min(maxReceive,n));if(!simulate)energy+=got;return got;}
      public int extractEnergy(int n,boolean simulate){int got=Math.min(energy,Math.min(maxExtract,n));if(!simulate)energy-=got;return got;}
      public int getEnergyStored(){return energy;}public int getMaxEnergyStored(){return capacity;}
      public boolean canExtract(){return maxExtract>0;}public boolean canReceive(){return maxReceive>0;}
    }'''
    f.FACADES['com/yourname/radaraddon/energy/InsertOnlyEnergy'] = '''public class InsertOnlyEnergy implements net.minecraftforge.energy.IEnergyStorage {
      private final RadarFeBuffer energy;public InsertOnlyEnergy(RadarFeBuffer e){energy=e;}
      public int receiveEnergy(int n,boolean simulate){return energy.receiveEnergy(n,simulate);}public int extractEnergy(int n,boolean s){return 0;}
      public int getEnergyStored(){return energy.getEnergyStored();}public int getMaxEnergyStored(){return energy.getMaxEnergyStored();}
      public boolean canReceive(){return true;}public boolean canExtract(){return false;}
    }'''
    f.FACADES['net/minecraft/server/level/ServerLevel'] = f.FACADES['net/minecraft/server/level/ServerLevel'].replace('public void execute(Runnable r){tasks.add(r);}', 'public void execute(Runnable r){r.run();}')
    f.FACADES['com/yourname/radaraddon/bread/hardkill/BreadApsBaseBlock'] = '''public class BreadApsBaseBlock extends net.minecraft.world.level.block.Block {
      public BreadApsColor color(){return BreadApsColor.GREEN;}
    }'''
    f.FACADES['com/yourname/radaraddon/bread/hardkill/BreadApsEngage'] = '''public class BreadApsEngage {
      public static int ticks;public static void tick(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p,net.minecraft.world.level.block.state.BlockState s,BreadApsBlockEntity be){ticks++;}
    }'''
    complete = [BASE / 'bread/hardkill' / name for name in ('BreadApsBlockEntity.java', 'BreadApsContraptionDevice.java', 'BreadApsRules.java', 'BreadApsPower.java', 'BreadApsColor.java', 'BreadApsKind.java')]
    complete += [BASE / 'ai/ground/secondary' / name for name in ('GroundTankAps.java', 'GroundTankApsLease.java')]
    complete += [BASE / 'energy/RadarFeBuffer.java']
    declarations = ['public static IntegerProperty roundsProperty(int capacity)', 'public IntegerProperty roundsProperty()', 'public BreadApsColor color()', 'public int capacity()', 'public BreadApsKind kind()', 'public <T extends BlockEntity> BlockEntityTicker<T> getTicker(']
    imports = '''package com.yourname.radaraddon.bread.hardkill;
import net.minecraft.core.*;import net.minecraft.world.level.Level;import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.*;import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;
'''
    header = '''public class BreadApsLauncherBlock extends Block {
public static final DirectionProperty FACING=new DirectionProperty();public static final BooleanProperty POWERED=new BooleanProperty();
public static final IntegerProperty ROUNDS_2=new IntegerProperty(),ROUNDS_4=new IntegerProperty();
private final BreadApsColor color;private final int capacity;private final BreadApsKind kind;
public final BlockEntityType<BreadApsBlockEntity> type=new BlockEntityType<>();private final java.util.function.Supplier<BlockEntityType<BreadApsBlockEntity>> entityType=()->type;
public BreadApsLauncherBlock(BreadApsColor c,int n,BreadApsKind k){color=c;capacity=n;kind=k;}
public BlockState defaultBlockState(){return super.defaultBlockState().setValue(FACING,Direction.NORTH).setValue(POWERED,false).setValue(roundsProperty(),0);}
'''
    source_hashes = {str(p.relative_to(ROOT)): hashlib.sha256(p.read_bytes()).hexdigest() for p in complete + [BASE / 'bread/hardkill/BreadApsLauncherBlock.java']}
    record = {'boundary': 'Deterministic engine, NBT container helper and Create binding facades. Complete production APS BE/device/AI lease and actual RadarFeBuffer; launcher ticker extracted verbatim. No native game or VMOD .vschem execution.', 'sourceSha256': source_hashes, 'cases': {}}
    for variant in ('current', 'baseline'):
        out = build / variant
        fixtures = out / 'fixtures'; fixtures.mkdir(parents=True)
        classes = out / 'classes'; classes.mkdir()
        generated = f.write(fixtures)
        sources = []
        for p in complete:
            if variant == 'baseline' and p.name in ('BreadApsBlockEntity.java', 'BreadApsContraptionDevice.java'):
                old = subprocess.run(['git', 'show', args.baseline + ':' + str(p.relative_to(ROOT))], cwd=ROOT, check=True, stdout=subprocess.PIPE).stdout
                target = out / p.name; target.write_bytes(old); sources.append(target)
            else: sources.append(p)
        launch_path = BASE / 'bread/hardkill/BreadApsLauncherBlock.java'
        launch = launch_path.read_text() if variant == 'current' else subprocess.run(['git', 'show', args.baseline + ':' + str(launch_path.relative_to(ROOT))], cwd=ROOT, check=True, text=True, stdout=subprocess.PIPE).stdout
        target = fixtures / 'com/yourname/radaraddon/bread/hardkill/BreadApsLauncherBlock.java'
        target.write_text(imports + header + '\n'.join(method(launch, d) for d in declarations) + '\n}\n')
        generated.append(target)
        command = [args.javac, '--release', '17', '-proc:none', '-encoding', 'UTF-8', '-d', str(classes), *map(str, sources + generated + [HERE / 'ApsStateChecks.java'])]
        compile = subprocess.run(command, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
        (evidence / (variant + '-javac.log')).write_text(compile.stdout)
        if compile.returncode: raise SystemExit(compile.stdout)
        run = subprocess.run([args.java, '-ea', '-cp', str(classes), 'com.yourname.radaraddon.bread.hardkill.ApsStateChecks'], text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
        (evidence / (variant + '.log')).write_text(run.stdout)
        record['cases'][variant] = {'compileExit': compile.returncode, 'runExit': run.returncode, 'log': run.stdout}
        print(variant + ': ' + run.stdout.strip())
    record['baselineRef'] = args.baseline
    record['baselineDetected'] = record['cases']['baseline']['runExit'] != 0 and 'post-NBT next tick repairs appearance count' in record['cases']['baseline']['log']
    record['sourceUnchangedDuringTest'] = all(hashlib.sha256((ROOT / p).read_bytes()).hexdigest() == h for p, h in source_hashes.items())
    (evidence / 'result.json').write_text(json.dumps(record, ensure_ascii=False, indent=2) + '\n')
    if record['cases']['current']['runExit'] or not record['baselineDetected'] or not record['sourceUnchangedDuringTest']: raise SystemExit(1)

if __name__ == '__main__': main()
