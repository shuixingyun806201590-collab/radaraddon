"""Compile actual encounter policy with minimal unit state; check scheduler integration separately.
This does not run the campaign scheduler, VS physics, sensors or Minecraft.
"""
from pathlib import Path
import subprocess, tempfile

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / 'src/main/java/com/yourname/radaraddon/campaign'
sources = {n: (SRC / (n+'.java')).read_text(encoding='utf-8') for n in ('CampaignEncounter','CampaignKind')}
runtime = (SRC/'CampaignRuntime.java').read_text(encoding='utf-8')
committed = next(line.strip() for line in runtime.splitlines() if line.strip().startswith('static boolean committed('))
sources['CampaignRuntime'] = 'package com.yourname.radaraddon.campaign; public class CampaignRuntime {'+committed+'}'
sources['CampaignUnit'] = '''package com.yourname.radaraddon.campaign;
public class CampaignUnit { public CampaignKind kind=CampaignKind.FIGHTER; public String task="ENGAGE";
 public boolean alive=true; public boolean alive(){return alive;} }'''
sources['EncounterProbe'] = '''package com.yourname.radaraddon.campaign;
public class EncounterProbe {
 static int n; static void check(boolean ok,String why){n++;if(!ok)throw new AssertionError(why);}
 public static void main(String[] args){
  CampaignUnit u=new CampaignUnit();
  for(CampaignKind kind:CampaignKind.values())for(String task:new String[]{"ENGAGE","INVESTIGATE","REINFORCE","RAID","RETURN","PATROL","SUPPLY","EGRESS"}){
   u.kind=kind;u.task=task;
   boolean intended=(kind==CampaignKind.FIGHTER||kind==CampaignKind.BOMBER||kind==CampaignKind.HELI||kind==CampaignKind.SHIP)
    &&(task.equals("ENGAGE")||task.equals("INVESTIGATE")||task.equals("REINFORCE")||task.equals("RAID"));
   boolean p=CampaignEncounter.participating(u);check(p==intended,"participation "+kind+"/"+task);
   check(CampaignEncounter.spawnRange(1800,p)==(intended?20000:1800),"spawn reach");
   check(CampaignEncounter.dropRange(2400,p)==(intended?20500:2400),"drop reach");
   check(CampaignEncounter.keepPhysical(p,16000)==intended,"old far-force distance cannot remove active unit");
   check(!CampaignEncounter.keepPhysical(p,20501),"outside encounter releases to normal lifecycle");
  }
  u.kind=CampaignKind.FIGHTER;u.task="ENGAGE";u.alive=false;
  check(!CampaignEncounter.participating(u),"dead units never retained");
  check(!CampaignEncounter.participating(null),"missing unit");
  for(double d:new double[]{0,1500,2400,8000,19999,20000,20499,20500})
   check(CampaignEncounter.keepPhysical(true,d),"inclusive retention boundary "+d);
  for(double d:new double[]{-1,20500.01,Double.NaN,Double.POSITIVE_INFINITY})
   check(!CampaignEncounter.keepPhysical(true,d),"invalid or outside boundary");
  check(CampaignEncounter.spawnRange(24000,true)==24000,"larger explicit range preserved");
  check(CampaignEncounter.dropRange(25000,true)==25000,"larger explicit drop preserved");
  System.out.println("PASS encounter policy "+n+" checks; native scheduler pending");
 }
}'''
with tempfile.TemporaryDirectory(prefix='campaign-encounter-') as tmp:
    folder=Path(tmp); files=[]
    for name,body in sources.items():
        p=folder/(name+'.java');p.write_text(body,encoding='utf-8');files.append(str(p))
    subprocess.run(['javac','-J-Xmx128m','--release','17','-encoding','UTF-8','-d',str(folder/'out'),*files],check=True)
    subprocess.run(['java','-Xmx128m','-cp',str(folder/'out'),'com.yourname.radaraddon.campaign.EncounterProbe'],check=True)

bodies=(SRC/'CampaignBodies.java').read_text(encoding='utf-8')
shell=(SRC/'CampaignShell.java').read_text(encoding='utf-8')
assert 'gap<=CampaignShell.spawnRange(d,u)' in bodies and 'distance>CampaignShell.dropRange(d,u)' in bodies
virtualize=bodies.split('private static boolean virtualize(')[1].split('static boolean spawnChunksReady(')[0]
assert virtualize.index('CampaignEncounter.keepPhysical')<virtualize.index('CampaignAiPilots.release')
assert '!CampaignEncounter.keepPhysical(CampaignEncounter.participating(x),CampaignRuntime.near(l,x.pos))&&!CampaignWeaponRetention.holds(l,x)&&x.alive()' in bodies
assert '&&!(CampaignShell.wants(l,d,u))' in bodies
assert 'return !CampaignEncounter.participating(u) && !CampaignWeaponRetention.holds(l,u) && !u.shell' in shell
tick=shell.split('static void tick(')[1].split('static final com.yourname')[0]
assert tick.index('waiting_encounter_physics')<tick.index('CampaignRuntime.move(')<tick.index('fire(l, d, u)')
for name in ('CampaignCitySiege','CampaignHerald'):
    assert 'CampaignShell.spawnRange(d, u)' in (SRC/(name+'.java')).read_text(encoding='utf-8') or 'CampaignShell.spawnRange(d,u)' in (SRC/(name+'.java')).read_text(encoding='utf-8')
print('PASS encounter scheduling wiring (not native behavior)')
