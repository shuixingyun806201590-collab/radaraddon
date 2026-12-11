#!/usr/bin/env python3
"""Production Java field comparison. No Minecraft/Forge or weather substitutes."""
import argparse
import hashlib
import json
from pathlib import Path
import shutil
import subprocess
import numpy as np

HERE=Path(__file__).resolve().parent
ROOT=HERE.parents[2]
SOURCES=['WeatherNoise.java','WeatherMotion.java','WeatherSample.java','RegionalWeatherField.java']

def run(root, output, java, javac):
    output.mkdir(parents=True,exist_ok=True)
    classes=output/'classes';classes.mkdir(exist_ok=True)
    production=[root/'src/main/java/com/yourname/radaraddon/weather'/n for n in SOURCES]
    command=[str(javac),'--release','17','-d',str(classes),*map(str,production),str(HERE/'StormFrequencyChecks.java')]
    compiled=subprocess.run(command,capture_output=True,text=True)
    (output/'compile.txt').write_text(compiled.stdout+compiled.stderr)
    if compiled.returncode:raise RuntimeError(compiled.stderr)
    executed=subprocess.run([str(java),'-cp',str(classes),'StormFrequencyChecks',str(output)],capture_output=True,text=True)
    (output/'run.txt').write_text(executed.stdout+executed.stderr)
    if executed.returncode:raise RuntimeError(executed.stdout+executed.stderr)
    return json.loads((output/'stats.json').read_text()),[
        {'path':str(p.relative_to(root)),'sha256':hashlib.sha256(p.read_bytes()).hexdigest()} for p in production]

def main():
    parser=argparse.ArgumentParser()
    parser.add_argument('--root',type=Path,default=ROOT)
    parser.add_argument('--baseline',type=Path,required=True)
    parser.add_argument('--jdk',type=Path,required=True)
    parser.add_argument('--output',type=Path,required=True)
    parser.add_argument('--expect-old',action='store_true')
    args=parser.parse_args();args.output.mkdir(parents=True,exist_ok=True)
    baseline,old_ids=run(args.baseline,args.output/'baseline',args.jdk/'java',args.jdk/'javac')
    candidate,new_ids=run(args.root,args.output/'candidate',args.jdk/'java',args.jdk/'javac')
    old=np.fromfile(args.output/'baseline/field.bin',dtype='>f8').reshape(-1,7)
    new=np.fromfile(args.output/'candidate/field.bin',dtype='>f8').reshape(-1,7)
    checks=[]
    def check(name,valid):checks.append({'name':name,'pass':bool(valid)})
    check('matching_sample_count',len(old)==len(new)==131072)
    check('ordinary_coverage_humidity_height_unchanged',np.array_equal(old[:,[0,1,2,6]],new[:,[0,1,2,6]]))
    check('storm_never_increased',np.all(new[:,3]<=old[:,3]+1e-12))
    ratio=candidate['thunder_eligible']/baseline['thunder_eligible']
    check('thunder_eligible_rate_reduced_to_20_to_50_percent',.2<=ratio<=.5)
    check('visible_storm_regions_reduced',candidate['visible_storm']<baseline['visible_storm']*.6)
    check('full_strength_storms_remain',candidate['full_strength']>100)
    clear=(old[:,3]==0)
    check('ordinary_rain_unchanged_outside_storms',np.array_equal(old[clear,4],new[clear,4]))
    checks_failed=[c['name'] for c in checks if not c['pass']]
    report={'baseline':baseline,'candidate':candidate,'thunder_eligible_ratio':ratio,
            'checks':checks,'failed':checks_failed,'production_baseline':old_ids,'production_candidate':new_ids,
            'expected_old_failure':args.expect_old,'scope':'Actual production field over fixed full-period spatial grid and eight evolution times; sample occupancy, not a measured Minecraft spawn clock, play session or FPS.'}
    (args.output/'results.json').write_text(json.dumps(report,indent=2)+'\n')
    print(json.dumps({'baseline':baseline,'candidate':candidate,'thunder_ratio':ratio,'failed':checks_failed,'expected_old_failure':args.expect_old},indent=2))
    if args.expect_old:
        if 'thunder_eligible_rate_reduced_to_20_to_50_percent' not in checks_failed:raise SystemExit('Expected baseline behavior failure missing')
    elif checks_failed:raise SystemExit('Field regression failed')
    if not args.expect_old:
        target=args.root/'build/weather-tests';target.mkdir(parents=True,exist_ok=True)
        for name in ('weather-oracle.csv','weather-noise.f32'):
            shutil.copy2(args.output/'candidate'/name,target/name)

if __name__=='__main__':main()
