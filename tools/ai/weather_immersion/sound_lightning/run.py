#!/usr/bin/env python3
"""Actual weather subscribers/field + real MC API compile; explicit device/world/Forge boundaries."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import subprocess
import sys

from fixtures import write

HERE=Path(__file__).resolve().parent
ROOT=HERE.parents[3]
PRODUCTION=[
 'weather/client/RainAudioSample.java', 'weather/client/RegionalRainAudio.java',
 'weather/client/RegionalRainSound.java', 'weather/client/StormThunderAudio.java',
 'weather/StormFlash.java', 'weather/StormFlashField.java', 'weather/WeatherMotion.java',
 'weather/WeatherNoise.java', 'weather/WeatherSample.java', 'weather/RegionalWeatherField.java',
 'weather/PrecipitationLayout.java', 'dhground/client/cloud/StormWeatherVisual.java',
 'dhground/client/cloud/StormBoltVisibility.java',
]


def main():
    ap=argparse.ArgumentParser()
    ap.add_argument('--root',type=Path,default=ROOT)
    ap.add_argument('--output',type=Path,required=True)
    ap.add_argument('--client-classpath',type=Path,default=Path('/workspace/scratch/9486b68cb995/far-objects-client-runtime/classpath.txt'))
    ap.add_argument('--source-override',type=Path)
    ap.add_argument('--expect-old',action='store_true')
    ap.add_argument('--checks',nargs='+',choices=['rain','thunder','field','visual','dump'],default=['rain','thunder','field','visual','dump'])
    ap.add_argument('--java',default='java',help='Java 17 runtime with its compiler and ct.sym')
    args=ap.parse_args();args.output.mkdir(parents=True,exist_ok=True)
    cp=args.client_classpath.read_text().strip();src=[];identities=[]
    for name in PRODUCTION:
        relative=Path('src/main/java/com/yourname/radaraddon')/name
        path=args.root/relative
        if args.source_override and (args.source_override/relative).is_file():path=args.source_override/relative
        data=path.read_bytes();src.append(path)
        identities.append({'path':str(relative),'source':str(path),'sha256':hashlib.sha256(data).hexdigest(),'git_blob':hashlib.sha1(b'blob '+str(len(data)).encode()+b'\0'+data).hexdigest()})
    report={'full_forge_or_device':False,'expect_old':args.expect_old,'production':identities,'stages':{}}
    for api in [True,False]:
        name='api' if api else 'behavior';work=args.output/name;work.mkdir(exist_ok=True)
        fixtures=write(work/'fixtures',api);classes=work/'classes';classes.mkdir(exist_ok=True)
        command=[args.java,'-m','jdk.compiler/com.sun.tools.javac.Main','-proc:none','--release','17','-encoding','UTF-8','-cp',cp,'-d',str(classes),*map(str,fixtures),*map(str,src)]
        if not api:command.append(str(HERE/'WeatherAudioChecks.java'))
        r=subprocess.run(command,capture_output=True,text=True);(work/'compile.txt').write_text(r.stdout+r.stderr)
        report['stages'][name+'_compile']={'exit':r.returncode,'command':command}
        if r.returncode:print(r.stdout+r.stderr);raise SystemExit(r.returncode)
        if api:continue
        expected={'rain':'continuous rain must schedule overlapping','thunder':'thunder uses vanilla event-specific pitch','field':'cloud-base fork emerges below','visual':"regional lightning drives vanilla's short sky"}
        for mode in args.checks:
            command=[args.java,'-cp',str(classes)+os.pathsep+cp,'com.yourname.radaraddon.dhground.client.cloud.WeatherAudioChecks',mode]
            r=subprocess.run(command,capture_output=True,text=True);log=r.stdout+r.stderr;(work/(mode+'.txt')).write_text(log)
            report['stages'][mode]={'exit':r.returncode,'command':command,'output':log}
            if mode=='dump':
                if r.returncode:print(log);raise SystemExit(r.returncode)
                (args.output/'field-scene.json').write_text(r.stdout)
            elif args.expect_old:
                if r.returncode==0 or 'AssertionError' not in log or expected[mode] not in log:print(log);raise SystemExit('old counterexample did not fail in expected behavior: '+mode)
                print('EXPECTED_FAILURE',mode,expected[mode])
            elif r.returncode:print(log);raise SystemExit(r.returncode)
            else:print(log,end='')
    (args.output/'results.json').write_text(json.dumps(report,indent=2)+'\n')
    print('PASS real Minecraft API compilation; production checks and boundaries recorded')


if __name__=='__main__':main()
