#!/usr/bin/env python3
"""Inspect original 1.20.1 mapped bytecode; no reconstructed gameplay substitutes."""
import argparse
import hashlib
import json
from pathlib import Path
import subprocess
import zipfile


def excerpts(lines, needle, before=12, after=20):
    spans=[]
    for i,line in enumerate(lines):
        if needle not in line:continue
        a=max(0,i-before);b=min(len(lines),i+after)
        if spans and a<=spans[-1][1]:spans[-1]=(spans[-1][0],max(b,spans[-1][1]))
        else:spans.append((a,b))
    return '\n\n'.join('\n'.join(lines[a:b]) for a,b in spans)+'\n'


def main():
    p=argparse.ArgumentParser()
    p.add_argument('--javap',type=Path,required=True)
    p.add_argument('--client-jar',type=Path,required=True)
    p.add_argument('--output',type=Path,required=True)
    args=p.parse_args();args.output.mkdir(parents=True,exist_ok=True)
    rules={
        'net.minecraft.world.entity.LightningBolt': [('setSkyFlashTime',14,16)],
        'net.minecraft.world.entity.EntityType': [('String lightning_bolt',4,18)],
        'net.minecraft.client.multiplayer.ClientLevel': [('Method getSkyFlashTime:',12,20),('public int getSkyFlashTime();',0,38)],
        'net.minecraft.client.renderer.LightTexture': [('getSkyFlashTime',15,21)],
        'net.minecraft.server.level.ChunkMap': [('Method net/minecraft/world/entity/EntityType.clientTrackingRange:',4,12)],
        'net.minecraft.server.level.ChunkMap$TrackedEntity': [('Method getEffectiveRange:',14,26),('private int scaledRange',0,58)],
    }
    report={'jar':str(args.client_jar),'sha256':hashlib.sha256(args.client_jar.read_bytes()).hexdigest(),
            'javap':str(args.javap),'source':'Official Mojang 1.20.1 client artifact remapped with official mappings; inspected for this task.',
            'classes':[],
            'observations':{
                'custom_global_path':'StormWeatherVisual formerly setSkyFlashTime(2) for strong flashes up to 6000m with no local storm/cloud qualification.',
                'lightmap':'LightTexture.updateLightTexture selects a sky light factor of 1 when getSkyFlashTime() is positive.',
                'sky_colour':'ClientLevel.getSkyColor also reads getSkyFlashTime and mixes a flash colour globally.',
                'native_lightning':'LightningBolt.tick calls Level.setSkyFlashTime(2) during live client flashes.',
                'native_tracking':'LIGHTNING_BOLT declares clientTrackingRange 16; ChunkMap multiplies by 16 (256 blocks before server scaling), then tracking is bounded by view distance. This is not an unconditional 6km client event.',
                'scope_limit':'Server scaling, tracking changes by other mods and shader-pack exposure are not verified. Native lightning mechanics and flashes are intentionally unchanged.'}}
    with zipfile.ZipFile(args.client_jar) as jar:
        for name,needles in rules.items():
            command=[str(args.javap),'-p','-c','-classpath',str(args.client_jar),name]
            run=subprocess.run(command,capture_output=True,text=True,check=True)
            lines=run.stdout.splitlines()
            text='\n'.join(excerpts(lines,*rule) for rule in needles)
            (args.output/(name.rsplit('.',1)[-1]+'.txt')).write_text(text)
            data=jar.read(name.replace('.','/')+'.class')
            report['classes'].append({'class':name,'sha256':hashlib.sha256(data).hexdigest(),'command':command})
    (args.output/'artifact.json').write_text(json.dumps(report,indent=2)+'\n')
    print(json.dumps({'classes':len(report['classes']),'jar_sha256':report['sha256'],'output':str(args.output)}))


if __name__=='__main__':main()
