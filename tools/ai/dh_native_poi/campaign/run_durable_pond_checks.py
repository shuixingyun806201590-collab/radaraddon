#!/usr/bin/env python3
"""Exercise actual CityBuild -> durable pond -> actual global preparation queue with six/eight cities and real MC block/fluid types."""
import os
import argparse,json,shutil,subprocess
from pathlib import Path
from run_city_checks import make_fixtures,ROOT,HERE,P

def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('--runtime',type=Path,required=True);p.add_argument('--output',type=Path,required=True);p.add_argument('--baseline-source',type=Path,help='Optional exported campaign directory: substitute historical production files to reproduce the regression');a=p.parse_args()
 out=a.output.resolve();out.mkdir(parents=True,exist_ok=True);classes=out/'classes'
 (out/'result.json').unlink(missing_ok=True)
 if classes.exists():shutil.rmtree(classes)
 classes.mkdir(exist_ok=True)
 fixtures=make_fixtures()
 fixtures[P+'dh/DhPoiServer.java']='''package com.yourname.radaraddon.dh;
import java.util.UUID;import net.minecraft.server.level.ServerLevel;import com.yourname.radaraddon.campaign.DurablePondProgressChecks;
public final class DhPoiServer {public static boolean enabled=true,observing=true,budget=true;public static int claims,releases;
public static boolean available(ServerLevel l){return enabled;}public static boolean observes(ServerLevel l,double x,double z,double e){return enabled&&observing;}public static boolean hasBudget(ServerLevel l){return enabled&&observing&&budget;}
public static boolean prepareChunk(ServerLevel l,int x,int z,UUID owner){claims++;return DurablePondProgressChecks.prepare(l,x,z,owner,true);}public static void releasePrepared(ServerLevel l,int x,int z,UUID owner){releases++;DurablePondProgressChecks.release(l,x,z,owner,true);}public static void changed(ServerLevel l,int x,int z){DurablePondProgressChecks.changed(l,x,z);}}
'''
 fixtures[P+'dhground/DhGroundObjectServer.java']='''package com.yourname.radaraddon.dhground;
import java.util.UUID;import net.minecraft.server.level.ServerLevel;import com.yourname.radaraddon.campaign.DurablePondProgressChecks;
public final class DhGroundObjectServer {public static boolean observing=true;
public static boolean observes(ServerLevel l,double x,double z,double extent){return observing;}public static boolean prepareChunk(ServerLevel l,int x,int z,UUID owner){return DurablePondProgressChecks.prepare(l,x,z,owner,false);}public static void releasePrepared(ServerLevel l,int x,int z,UUID owner){DurablePondProgressChecks.release(l,x,z,owner,false);}public static void changed(ServerLevel l,int x,int z){}}
'''
 fixtures[P+'campaign/CampaignCityPondIntents.java']='''package com.yourname.radaraddon.campaign;
import net.minecraft.server.level.ServerLevel;import java.nio.file.Path;import com.yourname.radaraddon.campaign.city.*;
final class CampaignCityPondIntents {static Path file(ServerLevel l,int city){return DurablePondProgressChecks.intentFile(l,city);}static CityPondIdentity identity(ServerLevel l,int city){return DurablePondProgressChecks.identity(l,city);}static boolean cancel(ServerLevel l,int city){throw new AssertionError("outside pond scheduling test");}static boolean replace(ServerLevel l,int city){throw new AssertionError("outside pond scheduling test");}}
'''
 base=ROOT/'src/main/java'/P/'campaign';files=[*base.glob('city/CityPond*.java'),*[p for p in base.glob('CampaignCityPond*.java') if p.name!='CampaignCityPondIntents.java']]
 files += [base/(n+'.java') for n in ['CampaignCityBuild','CampaignCityWork','CampaignCityFarWork','CityFarWindow','CampaignCityFellLevel','CampaignFarLease','CampaignFarPreparation']]
 files += [base/'city/CityHeights.java',base/'city/CityTerrain.java',HERE/'CityFarChecks.java',HERE/'DurablePondProgressChecks.java']
 if a.baseline_source:
  files=[a.baseline_source/file.relative_to(base) if file.is_relative_to(base) and (a.baseline_source/file.relative_to(base)).is_file() else file for file in files]
 files += [ROOT/'src/main/java'/P/'dhground'/(n+'.java') for n in ['DhGroundObjectPrepareQueue','DhGroundObjectPrepareBackend','DhGroundObjectPrepareEntry','DhGroundObjectPrepareKey']]
 for name,source in fixtures.items():
  file=out/'fixtures'/name;file.parent.mkdir(parents=True,exist_ok=True);file.write_text(source,encoding="utf-8");files.append(file)
 cp=(a.runtime/'classpath.txt').read_text().strip()
 jobs=[('compile',['java','-m','jdk.compiler/com.sun.tools.javac.Main','-source','17','-target','17','-proc:none','-encoding','UTF-8','-cp',cp,'-d',str(classes),*map(str,files)]),('checks',['java','-ea','-Xmx768m','-XX:ActiveProcessorCount=4','-cp',str(classes)+os.pathsep+cp,'com.yourname.radaraddon.campaign.DurablePondProgressChecks',str(out/'worlds')])]
 for name,cmd in jobs:
  r=subprocess.run(cmd,cwd=out,text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,timeout=120);(out/(name+'.txt')).write_text(r.stdout);print(r.stdout,end='',flush=True)
  if r.returncode:
   (out/'result.json').write_text(json.dumps({'status':'FAIL','stage':name,'exit_code':r.returncode,'baseline_source':str(a.baseline_source) if a.baseline_source else None},indent=2)+'\n')
   raise SystemExit(r.returncode)
 (out/'result.json').write_text(json.dumps({'status':'PASS','actual_components':['CampaignCityBuild','CampaignCityWork','CampaignCityPonds','CityPondSafety','CityPondDependencies','CityPondIntentStore','DhGroundObjectPrepareQueue'],'runtime':'official MC 1.20.1 block/fluid/level classes','boundaries':['probe level/player','queue physical ticket backend','pond world-path identity','unrelated campaign planner/services'],'live_forge_dh':False},indent=2)+'\n')
if __name__=='__main__':main()
