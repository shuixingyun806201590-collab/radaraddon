#!/usr/bin/env python3
"""Compile the production streaming template loader, verify every shipped resource and its actual MC palette, and optionally reproduce the pre-fix failure."""
import argparse,hashlib,json,subprocess
from pathlib import Path
ROOT=Path(__file__).resolve().parents[4]
HERE=Path(__file__).resolve().parent
P='com/yourname/radaraddon/'

def run(command,out,name,expected_failure=False):
 r=subprocess.run(command,cwd=out,text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,timeout=120)
 (out/(name+'.txt')).write_text(r.stdout);print(r.stdout,end='',flush=True)
 if expected_failure:
  if r.returncode==0 or 'unsupported template metadata: type' not in r.stdout:raise SystemExit('The original production loader did not reproduce the required command_l failure')
  return {'status':'EXPECTED_FAILURE','exit_code':r.returncode}
 if r.returncode:raise SystemExit(r.returncode)
 return {'status':'PASS','exit_code':0}

def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('--runtime',type=Path,required=True);p.add_argument('--output',type=Path,required=True);p.add_argument('--baseline-loader',type=Path);a=p.parse_args()
 out=a.output.resolve();out.mkdir(parents=True,exist_ok=True)
 resources=ROOT/'src/main/resources/data/radaraddon/campaign_structures/clusters'
 manifest=json.loads((HERE/'shipped-clusters-manifest.json').read_text())
 expected={row['path']:row['sha'] for row in manifest['files']}
 found={str(f.relative_to(ROOT)):f for f in resources.glob('*.json')}
 if expected.keys()!=found.keys():raise SystemExit('The shipped cluster directory differs from the pinned 12-file manifest')
 for path,source in found.items():
  content=source.read_bytes();actual=hashlib.sha1(b'blob '+str(len(content)).encode()+b'\0'+content).hexdigest()
  if actual!=expected[path]:raise SystemExit('Resource was modified: '+path)
 print('PASS all 12 shipped resource Git blobs match pinned manifest',flush=True)
 fixture=out/'fixture'/P/'vs2/VS2ReflectionHelper.java';fixture.parent.mkdir(parents=True,exist_ok=True)
 fixture.write_text('package com.yourname.radaraddon.vs2; public final class VS2ReflectionHelper {public static boolean isLiveMinecraftLevel(Object level){return level!=null;}}\n')
 base=ROOT/'src/main/java'/P/'campaign';cp=(a.runtime/'classpath.txt').read_text().strip()
 common=[base/(name+'.java') for name in ['CampaignVillageTemplate','CampaignVillageTemplateMetadata','CampaignVillageTemplateIo','CampaignVillageTemplateRead','CampaignVillageTemplateReader']]+[fixture,HERE/'ShippedVillageTemplateChecks.java']
 result={'source_ref':manifest['source_ref'],'resources_verified':12,'runtime':'official Minecraft 1.20.1 palette parser','live_forge_dh':False}
 versions=[]
 if a.baseline_loader:
  source=a.baseline_loader.resolve();data=source.read_bytes();blob=hashlib.sha1(b'blob '+str(len(data)).encode()+b'\0'+data).hexdigest()
  if blob!='91563a4a6af0232890d45fc917b2927aacc42e5d':raise SystemExit('Baseline loader must be the exact 98ed991 production blob')
  versions.append(('before',source,True))
 versions.append(('after',base/'CampaignVillageTemplateLoad.java',False))
 for name,loader,expected_failure in versions:
  classes=out/(name+'-classes');classes.mkdir(exist_ok=True)
  compile_command=['java','-m','jdk.compiler/com.sun.tools.javac.Main','-source','17','-target','17','-proc:none','-encoding','UTF-8','-cp',cp,'-d',str(classes),*map(str,common),str(loader)]
  run(compile_command,out,name+'-compile')
  cmd=['java','-ea','-Xmx768m','-XX:ActiveProcessorCount=4','-cp',str(classes)+':'+cp,'com.yourname.radaraddon.campaign.ShippedVillageTemplateChecks',str(resources)]
  if expected_failure:cmd.append('baseline-command')
  result[name]=run(cmd,out,name+'-checks',expected_failure)
 (out/'result.json').write_text(json.dumps(result,indent=2)+'\n')
if __name__=='__main__':main()
