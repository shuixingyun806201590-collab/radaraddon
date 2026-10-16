"""Production magazine rules + exported resource integrity. Not a Minecraft integration test."""
from pathlib import Path, PureWindowsPath
import json, tempfile, subprocess, shutil, hashlib, re
ROOT=Path(__file__).resolve().parents[2]
PROBE=r'''import com.yourname.radaraddon.fleet.FleetMagazine;
public class FleetMagazineProbe {
 static int checks;
 static void check(boolean ok){checks++;if(!ok)throw new AssertionError("check "+checks);}
 public static void main(String[] args){
  for(int cells=1;cells<=8;cells++)for(int raw=0;raw<512;raw++)for(int selected=0;selected<cells;selected++){
   int mask=FleetMagazine.sanitize(raw,cells);check((mask>>cells)==0);
   int next=FleetMagazine.next(mask,selected,cells);check((mask==0)==(next==-1));
   if(next>=0){check((mask&(1<<next))!=0);check(FleetMagazine.commit(mask,next,false)==mask);
    int fired=FleetMagazine.commit(mask,next,true);check(Integer.bitCount(fired)==Integer.bitCount(mask)-1);check((fired&(1<<next))==0);
    try{FleetMagazine.commit(fired,next,true);throw new AssertionError("duplicate consumed");}catch(IllegalStateException expected){checks++;}
   }
   int loaded=FleetMagazine.load(mask,selected,cells);check((loaded|mask)==loaded);
   check(Integer.bitCount(loaded)==Math.min(cells,Integer.bitCount(mask)+1));
   check(FleetMagazine.sanitize(loaded,cells)==loaded);
  }
  for(int open:new int[]{12,24,36}){
   check(FleetMagazine.hatch(-1,open)==0);check(FleetMagazine.hatch(0,open)==0);
   check(FleetMagazine.hatch(open,open)==1);check(FleetMagazine.hatch(open+54,open)==1);
   check(FleetMagazine.hatch(2*open+55,open)==0);
   for(int t=0;t<200;t++)check(FleetMagazine.hatch(t,open)>=0&&FleetMagazine.hatch(t,open)<=1);
  }
  System.out.println("PASS production FleetMagazine: "+checks+" assertions");
 }
}'''
with tempfile.TemporaryDirectory(prefix='fleet-tests-') as tmp:
 t=Path(tmp);(t/'FleetMagazineProbe.java').write_text(PROBE,encoding='utf-8')
 subprocess.run([shutil.which('javac'),'-encoding','UTF-8','-d',tmp,str(ROOT/'src/main/java/com/yourname/radaraddon/fleet/FleetMagazine.java'),str(t/'FleetMagazineProbe.java')],check=True)
 subprocess.run([shutil.which('java'),'-cp',tmp,'FleetMagazineProbe'],check=True)
a=ROOT/'src/main/resources/assets/radaraddon';d=ROOT/'src/main/resources/data/radaraddon'
manifest=json.loads((ROOT/'docs/ai/fleet-asset-manifest.json').read_text(encoding='utf-8'))
for e in manifest:
 v=e['visual'].lower();png=a/'textures/fleet'/f'{v}.png'
 assert hashlib.sha256(png.read_bytes()).hexdigest()==e['texture_sha256'],v
 source=ROOT/'docs/ai/assets/fleet_source'/v/PureWindowsPath(e['source']).name
 raw=source.read_bytes().replace(b'\r\n',b'\n')  # manifest hashes CRLF checkouts; accept LF too
 assert e['source_sha256'] in (hashlib.sha256(raw).hexdigest(),hashlib.sha256(raw.replace(b'\n',b'\r\n')).hexdigest()),v
 model=ROOT/'src/main/java/com/yourname/radaraddon/fleet/client/model'/source.name
 text=model.read_text(encoding='utf-8')
 assert f'"fleet/{v}"' in text and 'fleetRoot()' in text
 assert len(re.findall(r'\.addBox\(',text))==len(re.findall(r'\.addBox\(',source.read_text(encoding='utf-8'))),v
for model in (a/'models/item').glob('*.json'):
 if model.stem in ['rgm84_harpoon','spike_nlos','p800_oniks','p15_termit']:
  assert json.loads(model.read_text())['parent']=='builtin/entity'
for lang in ['zh_cn','en_us']:json.loads((a/f'lang/{lang}.json').read_text(encoding='utf-8'))
for id,cells in [('rgm84_rack',1),('spike_nlos_box',1),('spike_nlos_twin',2),('p800_canister',1),('p800_twin_launcher',2),('3s14_vls',8),('p15_rack',1),('p15_launcher',1)]:
 loot=json.loads((d/f'loot_tables/blocks/{id}.json').read_text())
 assert len(loot['pools'])==cells+1,id
 for count in range(1,cells+1):
  pools=[pool for pool in loot['pools'][1:] if pool['conditions'][0]['properties']['ammo']==str(count)]
  assert len(pools)==1 and pools[0]['entries'][0]['functions'][0]['count']==count,id
 for directory in ['blockstates','models/block','models/item']:json.loads((a/f'{directory}/{id}.json').read_text())
 if id!='rgm84_rack':json.loads((d/f'recipes/{id}.json').read_text())
 else:assert not (d/f'recipes/{id}.json').exists()
print('PASS 16 original textures/source hashes/cuboid counts; 8 launchers resource and loaded-loot rules')
print('NOT_RUN Minecraft render, CBC mount, VS launch, flight guidance, save/restart and performance')
