#!/usr/bin/env python3
"""Extract local vanilla preview dependencies only. Never package Minecraft's textures in the mod or commit them."""
from pathlib import Path
import argparse,zipfile
ROOT=Path(__file__).resolve().parents[2]
p=argparse.ArgumentParser();p.add_argument('--client-jar',type=Path,required=True,help='本机Minecraft 1.20.1 client.jar');a=p.parse_args()
out=ROOT/'art/campaign_nodes/preview/_minecraft';count=0
with zipfile.ZipFile(a.client_jar) as jar:
 for name in jar.namelist():
  if any(name.startswith('assets/minecraft/'+kind+'/') for kind in ['textures/block','models/block','blockstates']) and name.endswith(('.json','.png')):
   rel=name.removeprefix('assets/minecraft/');dest=out/rel;dest.parent.mkdir(parents=True,exist_ok=True);dest.write_bytes(jar.read(name));count+=1
print('preview-only files',count)
