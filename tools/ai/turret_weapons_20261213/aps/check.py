#!/usr/bin/env python3
"""Execute complete APS production classes plus exact block-use methods with explicit engine/common-bridge boundaries."""
from pathlib import Path
import argparse,hashlib,importlib.util,json,subprocess,shutil

HERE=Path(__file__).resolve().parent
ROOT=HERE.parents[3]
SRC=ROOT/'src/main/java/com/yourname/radaraddon/bread/hardkill'

def digest(p):return hashlib.sha256(p.read_bytes()).hexdigest()

def method(s,decl):
    begin=s.index(decl);a=s.index('{',begin);depth=1;b=a+1
    while depth:
        if s[b]=='{':depth+=1
        elif s[b]=='}':depth-=1
        b+=1
    return s[begin:b]

def module(name,path):
    spec=importlib.util.spec_from_file_location(name,path);m=importlib.util.module_from_spec(spec);spec.loader.exec_module(m);return m

def main():
    parser=argparse.ArgumentParser();parser.add_argument('--jdk',type=Path,required=True);parser.add_argument('--baseline',default='8c0e6ae');args=parser.parse_args()
    javac=args.jdk/'bin/javac';java=args.jdk/'bin/java'
    build=HERE/'build';evidence=HERE/'evidence';evidence.mkdir(exist_ok=True)
    if build.exists():shutil.rmtree(build)
    build.mkdir();fixtures=build/'fixtures';classes=build/'classes';classes.mkdir()
    f=module('aps_facades',HERE/'facades.py');f.FACADES.update(module('aps_bridge_facades',HERE/'bridge_facades.py').FACADES)
    module('aps_ai_facades',HERE/'ai_facades.py').extend(f.FACADES)
    generated=f.write(fixtures)
    imports='''package com.yourname.radaraddon.bread.hardkill;
import net.minecraft.core.*;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;import net.minecraft.world.item.ItemStack;import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;import net.minecraft.world.level.block.entity.*;import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;import net.minecraft.world.phys.BlockHitResult;import net.minecraft.network.chat.Component;
import com.yourname.radaraddon.contraption.weapon.ContraptionWeapons;import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
'''
    extracted={}
    launch=(SRC/'BreadApsLauncherBlock.java').read_text()
    declarations=['public static IntegerProperty roundsProperty(int capacity)','public IntegerProperty roundsProperty()',
      'public BreadApsColor color()','public int capacity()','public BreadApsKind kind()',
      'public <T extends BlockEntity> BlockEntityTicker<T> getTicker(',
      'public InteractionResult use(','private void reload(','void toggle(','public static void status(']
    bodies=[method(launch,d) for d in declarations]
    extracted.update({d:{'source':'BreadApsLauncherBlock.java','sha256':hashlib.sha256(b.encode()).hexdigest()} for d,b in zip(declarations,bodies)})
    header='''public class BreadApsLauncherBlock extends Block {
public static final DirectionProperty FACING=new DirectionProperty();public static final BooleanProperty POWERED=new BooleanProperty();
public static final IntegerProperty ROUNDS_2=new IntegerProperty(),ROUNDS_4=new IntegerProperty();
private final BreadApsColor color;private final int capacity;private final BreadApsKind kind;
public final BlockEntityType<BreadApsBlockEntity> type=new BlockEntityType<>();private final java.util.function.Supplier<BlockEntityType<BreadApsBlockEntity>> entityType=()->type;
public BreadApsLauncherBlock(BreadApsColor c,int n,BreadApsKind k){color=c;capacity=n;kind=k;}
public BlockState defaultBlockState(){return super.defaultBlockState().setValue(FACING,Direction.NORTH).setValue(POWERED,false).setValue(roundsProperty(),0);}
'''
    p=fixtures/'com/yourname/radaraddon/bread/hardkill/BreadApsLauncherBlock.java';p.write_text(imports+header+'\n'.join(bodies)+'\n}\n');generated.append(p)
    base=(SRC/'BreadApsBaseBlock.java').read_text();base_method=method(base,'public net.minecraft.world.InteractionResult use(')
    extracted['base.use']={'source':'BreadApsBaseBlock.java','sha256':hashlib.sha256(base_method.encode()).hexdigest()}
    p=fixtures/'com/yourname/radaraddon/bread/hardkill/BreadApsBaseBlock.java';p.write_text(imports+'public class BreadApsBaseBlock extends Block {private final BreadApsColor color;public BreadApsBaseBlock(BreadApsColor c){color=c;}public BreadApsColor color(){return color;}\n'+base_method+'\n}\n');generated.append(p)
    complete=['BreadApsBlockEntity.java','BreadApsContraptionDevice.java','BreadApsFrame.java','BreadApsEngage.java','BreadApsShipPower.java','BreadApsPower.java','BreadApsRules.java','BreadApsKind.java','BreadApsColor.java','BreadApsEligibility.java']
    sources=[SRC/x for x in complete]
    sources += [SRC.parents[1]/'ai/ground/secondary'/name for name in ['GroundTankAps.java','GroundTankApsLease.java']]
    all_sources=sources+[SRC/'BreadApsLauncherBlock.java',SRC/'BreadApsBaseBlock.java']
    before={str(p.relative_to(ROOT)):digest(p) for p in all_sources}
    cmd=[str(javac),'--release','17','-proc:none','-encoding','UTF-8','-d',str(classes),*map(str,sources+generated+[HERE/'ApsChecks.java',HERE/'AiApsChecks.java',HERE/'FrameRegression.java'])]
    compile=subprocess.run(cmd,text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT);(evidence/'javac.log').write_text(compile.stdout)
    if compile.returncode:print(compile.stdout);raise SystemExit(compile.returncode)
    run=subprocess.run([str(java),'-ea','-cp',str(classes),'com.yourname.radaraddon.bread.hardkill.ApsChecks'],text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT);(evidence/'behavior.log').write_text(run.stdout);print(run.stdout,end='')
    current=subprocess.run([str(java),'-ea','-cp',str(classes),'com.yourname.radaraddon.bread.hardkill.FrameRegression'],text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT);(evidence/'frame-current.log').write_text(current.stdout);print(current.stdout,end='')
    old=subprocess.run(['git','show',args.baseline+':src/main/java/com/yourname/radaraddon/bread/hardkill/BreadApsFrame.java'],cwd=ROOT,check=True,stdout=subprocess.PIPE).stdout
    old_blob=hashlib.sha1(b'blob '+str(len(old)).encode()+b'\0'+old).hexdigest()
    if old_blob!='87a9e3bebf118344e4f378afeaa713636e3ab790':
        raise SystemExit('Old source does not match the directly retrieved integration baseline blob')
    old_source=build/'baseline/BreadApsFrame.java';old_source.parent.mkdir();old_source.write_bytes(old)
    old_classes=build/'baseline-classes';old_classes.mkdir()
    old_compile=subprocess.run([str(javac),'--release','17','-proc:none','-cp',str(classes),'-d',str(old_classes),str(old_source)],text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT);(evidence/'baseline-javac.log').write_text(old_compile.stdout)
    if old_compile.returncode:print(old_compile.stdout);raise SystemExit(old_compile.returncode)
    baseline=subprocess.run([str(java),'-ea','-cp',str(old_classes)+':'+str(classes),'com.yourname.radaraddon.bread.hardkill.FrameRegression'],text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT);(evidence/'frame-baseline.log').write_text(baseline.stdout)
    expected=baseline.returncode!=0 and 'captured APS world origin must follow the Create frame' in baseline.stdout
    unchanged=all(digest(ROOT/p)==sha for p,sha in before.items())
    record={'boundary':'Deterministic Minecraft/Forge/VS/common contraption-bridge facades; not native Create/CBC or game/save-file execution','completeProductionClasses':[str(p.relative_to(ROOT)) for p in sources],'sourceSha256':before,'exactProductionMethods':extracted,'compileExit':compile.returncode,'behaviorExit':run.returncode,'currentFrameExit':current.returncode,'oldSourceFrameExit':baseline.returncode,'oldSourceFrameRegressionExpected':expected,'oldSourceGitBlob':old_blob,'baselineRef':args.baseline,'realIntegrationBaseline':'863789e6b86a354ce432184222c224ae12f94d29','sourceUnchangedDuringTest':unchanged}
    (evidence/'command.json').write_text(json.dumps(cmd,ensure_ascii=False,indent=2)+'\n')
    (evidence/'result.json').write_text(json.dumps(record,ensure_ascii=False,indent=2)+'\n')
    print('Old unmodified frame regression expected failure:',expected)
    raise SystemExit(0 if run.returncode==0 and current.returncode==0 and expected and unchanged else 1)

if __name__=='__main__':main()
