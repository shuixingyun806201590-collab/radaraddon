#!/usr/bin/env python3
"""Compile real changed sources against MC 1.20.1/Forge 47.2 and declared external boundaries.

No engine implementations are substituted. The signature-only Forge augmentation is
not executable. Create/CBC and sibling declarations are NOT binary/runtime validation.
"""
from pathlib import Path
import argparse,hashlib,importlib.util,json,os,re,shutil,subprocess,zipfile

HERE=Path(__file__).resolve().parent
ROOT=HERE.parents[3]
BASE=ROOT/'src/main/java/com/yourname/radaraddon'
def sha(p): return hashlib.sha256(p.read_bytes()).hexdigest()
def call(command):
    r=subprocess.run(list(map(str,command)),stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True)
    if r.returncode: raise RuntimeError(r.stdout)
    return r.stdout

def production():
    selected=[]
    for directory in ('bread/hardkill','contraption/weapon','ai/ground/secondary'):
        selected+=sorted((BASE/directory).glob('*.java'))
    selected += [p for p in sorted((BASE/'linecharge').glob('*.java'))
                 if p.name not in ('LineChargeLevelWorld.java','LineChargeLauncherItem.java','LineChargeAmmoItem.java')]
    paths='''bread/block/BreadHmgAccess.java bread/block/BreadHmgAim.java bread/block/BreadHmgAmmo.java
    bread/block/BreadHmgCbcRound.java bread/block/BreadHmgControl.java bread/block/BreadHmgFire.java
    bread/block/BreadHmgContraptionDevice.java bread/block/BreadHmgGun.java bread/block/BreadHmgRules.java
    bread/block/BreadHmgBlock.java bread/block/BreadHmgStandBlock.java bread/block/BreadStaticSpec.java
    bread/block/entity/HeavymachinegunBlockEntity.java bread/block/entity/Heavymachinegun2BlockEntity.java
    bread/block/entity/Heavymachinegun3BlockEntity.java bread/entity/BreadHmgSeatEntity.java
    bread/network/BreadHmgNetwork.java bread/world/inventory/HeavymachinegunguiMenu.java
    bread/client/renderer/BreadApsHeadRenderer.java client/bread/BreadHmgClient.java client/bread/BreadHmgRenderer.java
    rcws/MgRcwsBlock.java rcws/LegacyMgRcwsBlock.java rcws/RcwsContraptionDevice.java rcws/RcwsContraptionFrame.java
    rcws/RcwsMountPose.java rcws/RcwsStationBlockEntity.java rcws/RcwsStationMenu.java rcws/RcwsStationOpener.java
    rcws/RcwsBallistics.java rcws/GunPodBallistics.java rcws/RcwsCrewControl.java rcws/RcwsTurretFrame.java
    rcws/RcwsStationKey.java rcws/RcwsRound.java rcws/RcwsRoundSim.java rcws/RcwsRoundService.java
    network/RcwsActionPacket.java network/RcwsNetwork.java client/RcwsStationRenderer.java client/RcwsGroupedModel.java
    linecharge/client/LineChargeLauncherRenderer.java
    ai/ground/GroundTacUnit.java ai/ground/ChunkLineLoaded.java ai/ground/tac/GroundTrack.java ai/ground/tac/GroundObs.java
    mixin/create/MixinBlockEntityWeaponDirty.java mixin/create/MixinContraptionWeapons.java
    mixin/create/MixinMountedWeaponStorage.java mixin/create/MixinContraptionWeaponClicks.java
    mixin/create/MixinContraptionWeaponClientState.java mixin/taov/MixinCannonCompanionWeapons.java'''.split()
    selected += [BASE/p for p in paths]
    for p in selected:
        if not p.exists():raise SystemExit('Missing actual production source: '+str(p))
    return sorted(set(selected))

def main():
    ap=argparse.ArgumentParser()
    ap.add_argument('--reference-command',type=Path,required=True)
    ap.add_argument('--asm-runtime',type=Path,required=True)
    ap.add_argument('--reuse',action='store_true',help='Reuse signature output while correcting external declarations')
    args=ap.parse_args()
    prior=json.loads(args.reference_command.read_text());javac=Path(prior[0]);java=javac.with_name('java')
    jars=[Path(x) for x in prior[prior.index('-cp')+1].split(os.pathsep) if 'forge-entity-interface-only.jar' not in x]
    asms=[args.asm_runtime/'asm.jar',args.asm_runtime/'asm-tree.jar']
    if not javac.exists() or any(not p.is_file() for p in jars+asms):raise SystemExit('Real dependency missing')
    client=next(p for p in jars if p.name=='client-mojmap-1.20.1.jar')
    forge=next(p for p in jars if p.name=='forge-universal.jar')
    with zipfile.ZipFile(forge) as z: at=z.read('META-INF/accesstransformer.cfg').decode()
    projectile='protected net.minecraft.world.entity.projectile.Projectile <init>(Lnet/minecraft/world/entity/EntityType;Lnet/minecraft/world/level/Level;)V'
    if projectile not in at:raise SystemExit('Official actual Forge Projectile rule absent')
    be_supplier='public net.minecraft.world.level.block.entity.BlockEntityType$BlockEntitySupplier'
    if be_supplier not in at:raise SystemExit('Official actual Forge BlockEntitySupplier rule absent')
    patches=json.loads((HERE/'evidence/forge-patches.json').read_text())+[json.loads((HERE/'evidence/forge-blockstate-patch.json').read_text())]+json.loads((HERE/'evidence/forge-extra-patches.json').read_text())
    for p in patches:
        data=p['content'].encode()
        if hashlib.sha1(('blob '+str(len(data))+'\0').encode()+data).hexdigest()!=p['sha']:raise SystemExit('Official Forge patch hash mismatch')
    text='\n'.join(p['content'] for p in patches)
    for required in ('CapabilityProvider<BlockEntity>','IForgeBlockEntity','IForgeBlockState','IForgeBakedModel','IForgeKeyMapping','public void renderModel(', 'public KeyMapping(String description, net.minecraftforge.client.settings.IKeyConflictContext'):
        if required not in text:raise SystemExit('Unverified Forge signature: '+required)
    build=HERE/'build';evidence=HERE/'evidence';evidence.mkdir(exist_ok=True)
    if build.exists() and not args.reuse:shutil.rmtree(build)
    build.mkdir(exist_ok=True)
    for sub in ('classes','empty','generator','facades','references'): (build/sub).mkdir(exist_ok=True)
    asmcp=os.pathsep.join(map(str,asms))
    call([javac,'--release','17','-proc:none','-cp',asmcp,'-d',build/'generator',HERE/'ForgeSignatures.java',HERE/'SignatureSources.java',HERE/'ExactMethods.java'])
    overlay=build/'forge-signatures-only.jar'
    call([java,'-cp',str(build/'generator')+os.pathsep+asmcp,'ForgeSignatures',client,overlay,forge])
    prod=production()
    spec=importlib.util.spec_from_file_location('api_facades',HERE/'api_facades.py');f=importlib.util.module_from_spec(spec);spec.loader.exec_module(f)
    generated,origins,extracts=f.write(build,BASE,prod,java,call,args.reuse)
    before={str(p.relative_to(ROOT)):sha(p) for p in prod}
    for method in extracts:
        p=ROOT/method['source'];before[str(p.relative_to(ROOT))]=sha(p)
    cp=os.pathsep.join(map(str,[overlay]+jars))
    command=list(map(str,[javac,'--release','17','-proc:none','-implicit:none','-encoding','UTF-8','-Xmaxerrs','500','-sourcepath',build/'empty','-cp',cp,'-d',build/'classes']+prod+generated))
    result=subprocess.run(command,text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
    log=evidence/'javac.log';log.write_text(result.stdout)
    unchanged=all(sha(ROOT/p)==h for p,h in before.items())
    record={'scope':'Actual MC 1.20.1/Forge 47.2 APIs; official signature-only augmentation; Create/CBC/sibling declarations are explicit boundaries',
      'compileExitCode':result.returncode,'completeProductionFileCount':len(prod),'completeProductionSources':{str(p.relative_to(ROOT)):before[str(p.relative_to(ROOT))] for p in prod},
      'allVerifiedSources':before,
      'extractedProductionMethods':extracts,'sourceUnchangedDuringVerification':unchanged,
      'declarationSources':origins,'signatureFacades':{str(p.relative_to(build/'facades')):sha(p) for p in generated},
      'engineAugmentation':{'source':'ForgeSignatures.java','sha256':sha(HERE/'ForgeSignatures.java'),'jarSha256':sha(overlay),'methodBodiesAdded':0,
        'note':'Native declarations only (including constructor declaration); cannot run as Forge. BlockEntity superclass signature matches official patch; original constructor code is intentionally not transformed.',
        'sourcePatches':[{'path':p['path'],'sha':p['sha'],'url':p.get('display_url')} for p in patches],'accessTransformerRules':[projectile,be_supplier]},
      'dependencies':[{'path':str(p),'sha256':sha(p)} for p in jars+asms],'jdk':str(javac.parent.parent),'command':'evidence/command.json','logSha256':sha(log),
      'notValidated':['ForgeGradle/reobfJar/sealCores','Actual Create/CBC/TAOV/VS binaries and Mixin application','Implementation of sibling service/registration boundaries','Native saved-world, client/server, assembly/disassembly gameplay and FPS']}
    (evidence/'command.json').write_text(json.dumps(command,ensure_ascii=False,indent=2)+'\n')
    (evidence/'result.json').write_text(json.dumps(record,ensure_ascii=False,indent=2)+'\n')
    print(json.dumps({k:record[k] for k in ('compileExitCode','completeProductionFileCount','sourceUnchangedDuringVerification')},ensure_ascii=False))
    if result.returncode: print(result.stdout[:28000])
    raise SystemExit(0 if result.returncode==0 and unchanged else 1)
if __name__=='__main__':main()
