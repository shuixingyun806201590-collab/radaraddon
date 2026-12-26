#!/usr/bin/env python3
"""Actual weather subscribers/field + real MC API compile; explicit device/world/Forge boundaries."""
import argparse
import hashlib
import importlib.util
import json
import os
from pathlib import Path
import subprocess
import sys

HERE=Path(__file__).resolve().parent
ROOT=HERE.parents[3]
# Use the retained VS / cloud-column fixtures from the thunder coverage suite.
THUNDER=ROOT/'tools/ai/weather_rain2/thunder'
spec=importlib.util.spec_from_file_location('weather_audio_boundaries',THUNDER/'run.py')
boundary=importlib.util.module_from_spec(spec)
spec.loader.exec_module(boundary)
PRODUCTION=[
 'weather/client/StormThunderCoverage.java','dhground/client/cloud/StormSkyFlashCoverage.java',
 'weather/client/RainAudioSample.java', 'weather/client/RegionalRainAudio.java',
 'weather/client/RegionalRainSound.java', 'weather/client/StormThunderAudio.java',
 'weather/StormFlash.java', 'weather/StormFlashField.java', 'weather/WeatherMotion.java',
 'weather/WeatherNoise.java', 'weather/WeatherSample.java', 'weather/RegionalWeatherField.java',
 'weather/PrecipitationLayout.java', 'dhground/client/cloud/StormWeatherVisual.java',
 'dhground/client/cloud/StormBoltVisibility.java',
]


def audio_manifest(root):
    assets = root/'src/main/resources/assets/radaraddon'
    sounds = json.loads((assets/'sounds.json').read_text(encoding='utf-8'))
    result = {}
    for name in ('rain_light_loop','rain_moderate_loop','rain_heavy_loop','rain_muffled_loop',
                 'sad_wind_loop','roof_drip','thunder_low'):
        key='weather.'+name
        entry=sounds[key]['sounds']
        assert len(entry)==1 and entry[0]['name']=='radaraddon:weather/'+name
        assert not entry[0].get('stream',False), key
        data=(assets/'sounds/weather'/(name+'.ogg')).read_bytes()
        header=data.index(b'\x01vorbis')
        end=data.rindex(b'OggS')
        assert data.startswith(b'OggS') and data[end+5]&4, key
        channels=data[header+11]
        rate=int.from_bytes(data[header+12:header+16],'little')
        samples=int.from_bytes(data[end+6:end+14],'little')
        assert channels==(2 if name.endswith('_loop') else 1) and rate>0 and samples>0,key
        result[key]=dict(channels=channels,rate=rate,seconds=samples/rate,sha256=hashlib.sha256(data).hexdigest())
    return result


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
    src.extend(THUNDER/'reference'/name for name in ('PlaySoundEvent.java','SoundEvent.java'))
    report={'full_forge_or_device':False,'expect_old':args.expect_old,'production':identities,'stages':{}}
    if not args.expect_old:
        report['audio']=audio_manifest(args.root)
        print('PASS seven weather events, asset paths and Vorbis headers')
    for api in [True,False]:
        name='api' if api else 'behavior';work=args.output/name;work.mkdir(exist_ok=True)
        fixtures=boundary.fixtures(work/'fixtures',api);classes=work/'classes';classes.mkdir(exist_ok=True)
        command=[args.java,'-m','jdk.compiler/com.sun.tools.javac.Main','-proc:none','--release','17','-encoding','UTF-8','-cp',cp,'-d',str(classes),*map(str,fixtures),*map(str,src)]
        if not api:command.append(str(HERE/'WeatherAudioChecks.java'))
        r=subprocess.run(command,capture_output=True,text=True);(work/'compile.txt').write_text(r.stdout+r.stderr)
        report['stages'][name+'_compile']={'exit':r.returncode,'command':command}
        if r.returncode:print(r.stdout+r.stderr);raise SystemExit(r.returncode)
        if api:continue
        expected={'rain':'steady drizzle loops','thunder':'low thunder recording','field':'lightning restricted to severe cores','visual':"a regional flash leaves vanilla global lighting alone"}
        for mode in args.checks:
            command=[args.java,'-cp',str(classes)+os.pathsep+cp,'com.yourname.radaraddon.dhground.client.cloud.WeatherAudioChecks',mode]
            r=subprocess.run(command,capture_output=True,text=True);log=r.stdout+r.stderr;(work/(mode+'.txt')).write_text(log)
            report['stages'][mode]={'exit':r.returncode,'command':command,'output':log}
            if mode=='dump':
                if r.returncode:print(log);raise SystemExit(r.returncode)
                # The Minecraft client classpath can print logging notices before the payload.
                scene=json.loads(r.stdout.strip().splitlines()[-1])
                (args.output/'field-scene.json').write_text(json.dumps(scene)+'\n')
            elif args.expect_old:
                if r.returncode==0 or 'AssertionError' not in log or expected[mode] not in log:print(log);raise SystemExit('old counterexample did not fail in expected behavior: '+mode)
                print('EXPECTED_FAILURE',mode,expected[mode])
            elif r.returncode:print(log);raise SystemExit(r.returncode)
            else:print(log,end='')
    (args.output/'results.json').write_text(json.dumps(report,indent=2)+'\n')
    print('PASS real Minecraft API compilation; production checks and boundaries recorded')


if __name__=='__main__':main()
