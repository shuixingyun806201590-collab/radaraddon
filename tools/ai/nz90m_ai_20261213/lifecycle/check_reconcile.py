#!/usr/bin/env python3
from pathlib import Path
import argparse,hashlib,json,os,subprocess
HERE=Path(__file__).resolve().parent
ROOT=HERE.parents[3]
BASE=ROOT/'src/main/java/com/yourname/radaraddon'
def digest(p):return hashlib.sha256(p.read_bytes()).hexdigest()
def main():
    ap=argparse.ArgumentParser();ap.add_argument('--reference-command',type=Path,required=True);a=ap.parse_args()
    prior=json.loads(a.reference_command.read_text());javac=Path(prior[0]);java=javac.with_name('java')
    cp=os.pathsep.join(p for p in prior[prior.index('-cp')+1].split(os.pathsep) if Path(p).is_file() and 'signatures' not in p and 'interface-only' not in p)
    build=HERE/'build/reconcile';evidence=HERE/'evidence';evidence.mkdir(exist_ok=True)
    for d in ['classes','empty','boundary']:(build/d).mkdir(parents=True,exist_ok=True)
    boundary={
      'campaign.CampaignVehicles':'public static int TOR_CELLS;',
      'campaign.CampaignPacCycle':'public static boolean launcher(CampaignKind k){return false;}public static int capacity(CampaignKind k){throw new AssertionError("unrelated SAM");}',
      'campaign.CampaignSavedData':'''public static final CampaignSavedData INSTANCE=new CampaignSavedData();public static int reads;public CampaignUnit unit;public int dirty;
        public static CampaignSavedData get(net.minecraft.server.level.ServerLevel level){reads++;return INSTANCE;}
        public CampaignUnit byShip(long id){return unit!=null&&unit.shipId==id?unit:null;}public void setDirty(){dirty++;}''',
      'vs2.VsPhysics':'public static boolean live=true;public static boolean isLiveLevel(net.minecraft.world.level.Level l){return live;}',
      'bread.hardkill.BreadApsBlockEntity':'public boolean sealed;public boolean sealedMagazine(){return sealed;}',
      'ai.ground.guards.GroundGuardCombat':'''public static int observed,caps,lastCap;
        public static int apsRemaining(net.minecraft.server.level.ServerLevel level,long id){return observed;}
        public static void capApsRemaining(net.minecraft.server.level.ServerLevel level,long id,int limit){caps++;lastCap=limit;observed=Math.min(observed,limit);}''',
    }
    facades=[]
    for name,body in boundary.items():
        full='com.yourname.radaraddon.'+name;package,cls=full.rsplit('.',1)
        p=build/'boundary'/(full.replace('.','/')+'.java');p.parent.mkdir(parents=True,exist_ok=True)
        p.write_text('package '+package+';public final class '+cls+'{'+body+'}\n');facades.append(p)
    sources=[BASE/'campaign'/p for p in ['CampaignGuardAps.java','CampaignUnit.java','CampaignKind.java']]
    before={str(p.relative_to(ROOT)):digest(p) for p in sources}
    command=[javac,'--release','17','-proc:none','-implicit:none','-sourcepath',build/'empty','-cp',cp,'-d',build/'classes',*sources,*facades,HERE/'CampaignReconcileChecks.java']
    result=subprocess.run(list(map(str,command)),cwd=ROOT,text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
    (evidence/'reconcile-javac.log').write_text(result.stdout)
    if result.returncode:raise SystemExit(result.stdout)
    run=subprocess.run([str(java),'-cp',str(build/'classes')+os.pathsep+cp,'CampaignReconcileChecks'],cwd=ROOT,text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
    (evidence/'reconcile-current.log').write_text(run.stdout);print(run.stdout)
    report={'compileExit':result.returncode,'runExit':run.returncode,'sourceSha256':before,'sourcesUnchanged':all(digest(ROOT/p)==h for p,h in before.items()),
      'boundary':'Complete CampaignGuardAps, CampaignUnit and CampaignKind; real MC NBT and native getServer/isSameThread on reflectively initialized identity-only server objects. Actual world tick, SavedData ship lookup, sealed launcher and core observations are not executed.'}
    (evidence/'reconcile-result.json').write_text(json.dumps(report,indent=2)+'\n')
    (evidence/'reconcile-command.json').write_text(json.dumps(list(map(str,command)),indent=2)+'\n')
    raise SystemExit(run.returncode or (0 if report['sourcesUnchanged'] else 1))
if __name__=='__main__':main()
