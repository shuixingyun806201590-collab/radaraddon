#!/usr/bin/env python3
"""Small real-shape positive control, separate from controlled boundary cases."""
import argparse
import hashlib
import importlib.util
import json
import os
from pathlib import Path
import subprocess

HERE=Path(__file__).resolve().parent
ROOT=HERE.parents[3]
spec=importlib.util.spec_from_file_location('sky_flash_suite',HERE/'run.py')
suite=importlib.util.module_from_spec(spec);spec.loader.exec_module(suite)


def main():
    ap=argparse.ArgumentParser()
    ap.add_argument('--java',type=Path,required=True)
    ap.add_argument('--client-classpath',type=Path,required=True)
    ap.add_argument('--shape',type=Path,required=True)
    ap.add_argument('--output',type=Path,required=True)
    args=ap.parse_args();args.output.mkdir(parents=True,exist_ok=True)
    shape_hash=hashlib.sha256(args.shape.read_bytes()).hexdigest()
    assert shape_hash=='af5cd13bf0408f6b8e69f2d849fd9c17ce9ca5be508e2af8c7b2f9de62cfb803','not the authored production shape'
    fixtures=suite.previous.fixtures(args.output/'fixtures',False)
    fixtures=[p for p in fixtures if p.name!='StormCloudFootprint.java']
    sources=[];identities=[]
    for name in suite.previous.PRODUCTION+[suite.NEW_HELPER,'dhground/client/cloud/CloudShear.java','dhground/client/cloud/StormCloudFootprint.java']:
        p=ROOT/'src/main/java/com/yourname/radaraddon'/name
        sources.append(p);identities.append(dict(path=str(p.relative_to(ROOT)),**suite.identity(p)))
    sources += [suite.PREVIOUS/'reference'/name for name in ('PlaySoundEvent.java','SoundEvent.java')]
    sources.append(HERE/'RealSkyColumnChecks.java')
    classes=args.output/'classes';classes.mkdir(exist_ok=True)
    cp=args.client_classpath.read_text().strip()
    command=[str(args.java),'-m','jdk.compiler/com.sun.tools.javac.Main','--release','17','-proc:none','-encoding','UTF-8','-cp',cp,'-d',str(classes),*map(str,fixtures),*map(str,sources)]
    compile_run=subprocess.run(command,capture_output=True,text=True)
    (args.output/'compile.txt').write_text(compile_run.stdout+compile_run.stderr)
    report={'compile_exit':compile_run.returncode,'compile_command':command,'shape_sha256':shape_hash,
            'production':identities,'world_and_device_boundaries':True,'actual_cloud_column':True,'full_game':False}
    if compile_run.returncode:
        (args.output/'results.json').write_text(json.dumps(report,indent=2)+'\n')
        raise SystemExit(compile_run.stdout+compile_run.stderr)
    command=[str(args.java),'-cp',str(classes)+os.pathsep+cp,'com.yourname.radaraddon.dhground.client.cloud.RealSkyColumnChecks',str(args.shape)]
    run=subprocess.run(command,capture_output=True,text=True)
    (args.output/'run.txt').write_text(run.stdout+run.stderr)
    report['run_exit']=run.returncode;report['run_command']=command
    if run.returncode==0:report['results']=json.loads(run.stdout)
    report['command_classpath_token']={'token':'@MC_CLASSPATH@','value':cp}
    for name in ['compile_command','run_command']:
        report[name]=[value.replace(cp,'@MC_CLASSPATH@') for value in report[name]]
    (args.output/'results.json').write_text(json.dumps(report,indent=2)+'\n')
    print(run.stdout+run.stderr)
    if run.returncode:raise SystemExit(run.returncode)


if __name__=='__main__':main()
