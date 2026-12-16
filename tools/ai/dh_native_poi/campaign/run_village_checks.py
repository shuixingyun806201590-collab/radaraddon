#!/usr/bin/env python3
"""Compile and exercise production native-DH military scenery with official Minecraft 1.20.1 classes and explicit project-service fixtures."""
import argparse,json,os,subprocess
from pathlib import Path
from village_fixtures import FIXTURES,P
ROOT=Path(__file__).resolve().parents[4]
HERE=Path(__file__).resolve().parent

def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('--runtime',type=Path,required=True);p.add_argument('--libs',type=Path,help='Library directory when --runtime points to a mapped jar');p.add_argument('--output',type=Path,required=True);a=p.parse_args()
 out=a.output.resolve();out.mkdir(parents=True,exist_ok=True);classes=out/'classes';classes.mkdir(exist_ok=True)
 files=[]
 for path,source in FIXTURES.items():
  f=out/'fixtures'/path;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(source,encoding='utf8');files.append(f)
 base=ROOT/'src/main/java'/P/'campaign'
 names=['VillageContinuation','CampaignVillages','CampaignVillageAccess','CampaignVillageFarJob','CampaignVillageFarWork','CampaignVillageLayout','CampaignVillageClusters','CampaignClusterPlan','CampaignClusterPiece','CampaignVillageSite','CampaignVillageLink','CampaignVillageWrite','CampaignVillagePath','CampaignVillagePlot','CampaignVillagePlan','CampaignVillageRoadSearch','CampaignVillageTemplate','CampaignVillageTemplateLoad','CampaignVillageTemplateMetadata','CampaignVillageTemplateReader','CampaignVillageTemplateRead','CampaignVillageTemplateIo','CampaignVillageTemplateSource','CampaignVillageWorld','CampaignFarPreparation','CampaignFarLease','CampaignNode']
 files += [base/(n+'.java') for n in names] + [base/'road/RoadLine.java',base/'road/RoadEdge.java',HERE/'NativeVillageChecks.java']
 if a.runtime.is_file():
  if not a.libs or not a.libs.is_dir():p.error('Use --libs DIR with a mapped 1.20.1 jar')
  cp=os.pathsep.join([str(a.runtime.resolve()),str(a.libs.resolve()/'*')])
 else:cp=(a.runtime/'classpath.txt').read_text().strip()
 commands=[('compile',['javac','-J-Xmx384m','-J-XX:ActiveProcessorCount=2','-J-Dfile.encoding=UTF-8','-J-Duser.language=en','--release','17','-proc:none','-encoding','UTF-8','-cp',cp,'-d',str(classes),*map(str,files)]),('checks',['java','-Dfile.encoding=UTF-8','-ea','-Xmx448m','-XX:ActiveProcessorCount=2','-cp',str(classes)+os.pathsep+cp,'com.yourname.radaraddon.campaign.NativeVillageChecks'])]
 for name,cmd in commands:
  r=subprocess.run(cmd,cwd=out,text=True,encoding='utf8',errors='replace',stdout=subprocess.PIPE,stderr=subprocess.STDOUT,timeout=120);(out/(name+'.txt')).write_text(r.stdout,encoding='utf8');print(r.stdout,end='',flush=True)
  if r.returncode:raise SystemExit(r.returncode)
 (out/'result.json').write_text(json.dumps({'status':'PASS','runtime':'official Minecraft 1.20.1 classes','boundaries':'explicit project services and probe ServerLevel; not a live Forge/DH world'},indent=2)+'\n')
if __name__=='__main__':main()
