#!/usr/bin/env python3
"""Compile and exercise production native-DH military scenery with official Minecraft 1.20.1 classes and explicit project-service fixtures."""
import argparse,json,subprocess
from pathlib import Path
from village_fixtures import FIXTURES,P
ROOT=Path(__file__).resolve().parents[4]
HERE=Path(__file__).resolve().parent

def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('--runtime',type=Path,required=True);p.add_argument('--output',type=Path,required=True);a=p.parse_args()
 out=a.output.resolve();out.mkdir(parents=True,exist_ok=True);classes=out/'classes';classes.mkdir(exist_ok=True)
 files=[]
 for path,source in FIXTURES.items():
  f=out/'fixtures'/path;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(source);files.append(f)
 base=ROOT/'src/main/java'/P/'campaign'
 names=['CampaignVillages','CampaignVillageAccess','CampaignVillageFarJob','CampaignVillageFarWork','CampaignVillageLayout','CampaignVillageClusters','CampaignClusterPlan','CampaignClusterPiece','CampaignVillageSite','CampaignVillageLink','CampaignVillageWrite','CampaignVillagePath','CampaignVillagePlot','CampaignVillagePlan','CampaignVillageRoadSearch','CampaignVillageTemplate','CampaignVillageTemplateLoad','CampaignVillageTemplateMetadata','CampaignVillageTemplateReader','CampaignVillageTemplateRead','CampaignVillageTemplateIo','CampaignVillageTemplateSource','CampaignVillageWorld','CampaignFarPreparation','CampaignFarLease','CampaignNode']
 files += [base/(n+'.java') for n in names] + [base/'road/RoadLine.java',base/'road/RoadEdge.java',HERE/'NativeVillageChecks.java']
 cp=(a.runtime/'classpath.txt').read_text().strip()
 commands=[('compile',['java','-m','jdk.compiler/com.sun.tools.javac.Main','-source','17','-target','17','-proc:none','-encoding','UTF-8','-cp',cp,'-d',str(classes),*map(str,files)]),('checks',['java','-ea','-Xmx768m','-XX:ActiveProcessorCount=4','-cp',str(classes)+':'+cp,'com.yourname.radaraddon.campaign.NativeVillageChecks'])]
 for name,cmd in commands:
  r=subprocess.run(cmd,cwd=out,text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,timeout=120);(out/(name+'.txt')).write_text(r.stdout);print(r.stdout,end='',flush=True)
  if r.returncode:raise SystemExit(r.returncode)
 (out/'result.json').write_text(json.dumps({'status':'PASS','runtime':'official Minecraft 1.20.1 classes','boundaries':'explicit project services and probe ServerLevel; not a live Forge/DH world'},indent=2)+'\n')
if __name__=='__main__':main()
