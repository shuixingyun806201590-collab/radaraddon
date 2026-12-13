#!/usr/bin/env python3
"""Native NBT persistence check; optional exact old CampaignUnit path provides the negative control."""
import argparse,hashlib,json,os,pathlib,subprocess
HERE=pathlib.Path(__file__).resolve().parent
ROOT=HERE.parents[3]
PREFIX=pathlib.Path('src/main/java/com/yourname/radaraddon/campaign')
def digest(p):return hashlib.sha256(p.read_bytes()).hexdigest()
def main():
    ap=argparse.ArgumentParser()
    ap.add_argument('--reference-command',type=pathlib.Path,required=True)
    ap.add_argument('--baseline',type=pathlib.Path)
    args=ap.parse_args()
    prior=json.loads(args.reference_command.read_text())
    javac=pathlib.Path(prior[0]);java=javac.with_name('java')
    cp=os.pathsep.join(p for p in prior[prior.index('-cp')+1].split(os.pathsep)
                       if pathlib.Path(p).is_file() and 'signatures' not in p and 'interface-only' not in p)
    build=HERE/'build'/('baseline' if args.baseline else 'current')
    for d in ('classes','empty','boundary'):(build/d).mkdir(parents=True,exist_ok=True)
    # Only unrelated SAM constructor/read constraints are external. No NBT/serialization implementation is replaced.
    boundaries={
      'CampaignVehicles':'public static int TOR_CELLS;',
      'CampaignPacCycle':'public static boolean launcher(CampaignKind kind){if(kind!=CampaignKind.T72)throw new AssertionError("test scope is T72 campaign kind");return false;} public static int capacity(CampaignKind kind){throw new AssertionError("unused SAM branch");}'
    }
    facades=[]
    for name,body in boundaries.items():
        p=build/'boundary'/(name+'.java')
        p.write_text('package com.yourname.radaraddon.campaign; public final class '+name+' {'+body+'}\n')
        facades.append(p)
    production=[args.baseline if args.baseline else ROOT/PREFIX/'CampaignUnit.java',ROOT/PREFIX/'CampaignKind.java']
    cmd=list(map(str,[javac,'--release','17','-proc:none','-implicit:none','-sourcepath',build/'empty','-cp',cp,'-d',build/'classes',*production,*facades,HERE/'CampaignGuardBudgetChecks.java']))
    compile=subprocess.run(cmd,text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
    (build/'compile.log').write_text(compile.stdout)
    if compile.returncode:raise SystemExit(compile.stdout)
    run=subprocess.run([str(java),'-cp',str(build/'classes')+os.pathsep+cp,'CampaignGuardBudgetChecks',*(['baseline'] if args.baseline else [])],text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
    report={'baseline':bool(args.baseline),'compileExit':compile.returncode,'runExit':run.returncode,
            'sourceSha256':{str(p):digest(p) for p in production},'output':run.stdout,
            'scope':'Full CampaignUnit and CampaignKind; actual Minecraft compressed NBT. SAM unrelated branches are explicit boundaries.'}
    (HERE/('baseline-result.json' if args.baseline else 'result.json')).write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n')
    print(run.stdout.strip())
    raise SystemExit(0 if (run.returncode!=0 if args.baseline else run.returncode==0) else 1)
if __name__=='__main__':main()
