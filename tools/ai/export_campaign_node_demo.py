#!/usr/bin/env python3
"""Export the actual production layout grammar to the WebGL preview; no duplicate hand-authored site plan."""
from pathlib import Path
import json,os,shutil,subprocess,tempfile
ROOT=Path(__file__).resolve().parents[2]
JAVA='''import com.yourname.radaraddon.campaign.CampaignVillageLayout;public class Demo{public static void main(String[]args){for(String type:new String[]{"PAC","DEPOT","STRIKE","RADAR","COASTAL"})for(int v=0;v<3;v++){String[]a=CampaignVillageLayout.buildings(type,v);for(int s=0;s<a.length;s++){int[]p=CampaignVillageLayout.offset(s,v,0);System.out.println(type+","+v+","+a[s]+","+p[0]+","+p[1]+","+CampaignVillageLayout.facing(-p[0],-p[1]));}}}}'''
NAMES={'PAC':('防空阵地','指挥、通信与警戒 / 紧凑围合院区'),'DEPOT':('装备保障基地','维修车库、军需与医务 / 共享硬化场坪'),'STRIKE':('战区指挥基地','作战值勤、营房与勤务 / 同一院区'),'RADAR':('雷达勤务基地','通信机房与值守设施 / 集中布置'),'COASTAL':('海防警戒基地','沿岸观察、通信与补给 / 围合院区')}
def build():
 javac=str(Path(os.environ['JAVA_HOME'])/'bin/javac') if os.environ.get('JAVA_HOME') else shutil.which('javac')
 java=str(Path(os.environ['JAVA_HOME'])/'bin/java') if os.environ.get('JAVA_HOME') else shutil.which('java')
 if not javac or not java:raise SystemExit('需要JDK17：设置JAVA_HOME或将javac/java加入PATH。')
 with tempfile.TemporaryDirectory() as d:
  p=Path(d);(p/'Demo.java').write_text(JAVA);subprocess.run([javac,'-d',d,str(ROOT/'src/main/java/com/yourname/radaraddon/campaign/CampaignVillageLayout.java'),str(p/'Demo.java')],check=True)
  rows=subprocess.check_output([java,'-cp',d,'Demo'],text=True).splitlines()
 plans={}
 for row in rows:
  t,v,b,x,z,q=row.split(',');key=t+'_'+v
  plans.setdefault(key,{'type':t,'variant':int(v),'name':NAMES[t][0],'subtitle':NAMES[t][1],'pieces':[]})['pieces'].append([b,int(x),int(z),int(q)])
 (ROOT/'art/campaign_nodes/preview/layouts.json').write_text(json.dumps({'source':'CampaignVillageLayout.java (javac executed)','plans':plans},ensure_ascii=False,indent=2)+'\n')
 print('production layouts exported',len(plans))
if __name__=='__main__':build()
