"""Execute mine lifecycle rules, validate promoted assets and all new registry/resource contracts.
Does not claim Minecraft/VS/CBC runtime acceptance.
"""
from pathlib import Path
import json, re, subprocess, tempfile, shutil
from PIL import Image
from install_naval_assets import ROOT, SETS, ASSETS, JAVA, RES

with tempfile.TemporaryDirectory(prefix='naval-life-') as td:
    p=Path(td)/'NavalLifeProbe.java'
    p.write_text('''import com.yourname.radaraddon.fleet.*;
public class NavalLifeProbe {
 static int checks;static void c(boolean b){checks++;if(!b)throw new AssertionError("check "+checks);}
 public static void main(String[] args){
  for(boolean contact:new boolean[]{false,true}){
   int delay=contact?100:200;var s=new NavalMineState();
   for(int i=0;i<1000;i++)c(!s.sample(contact,false,true));
   for(int i=0;i<1000;i++)c(!s.sample(contact,true,false));
   for(int i=0;i<delay-1;i++)c(!s.sample(contact,true,true));
   c(s.sample(contact,true,true));c(s.sample(contact,true,true));
   c(!s.sample(contact,false,true));c(s.wetTicks()==0);
   for(int i=0;i<delay-1;i++)c(!s.sample(contact,true,true));
   c(s.sample(contact,true,true));s.restore(false);c(s.wetTicks()==0);
   for(int i=0;i<delay-1;i++)c(!s.sample(contact,true,true));c(s.sample(contact,true,true));
   c(s.claimDetonation());for(int i=0;i<200;i++)c(!s.claimDetonation());
   s.restore(true);for(int i=0;i<500;i++)c(!s.sample(contact,true,true));c(!s.claimDetonation());
   c(NavalMineRules.radius(contact)==(contact?.7:5));
  }
  System.out.println("PASS mine lifecycle: "+checks+" assertions: dry, unsettled, delay, dry reset, reload rearm, exactly-once terminal");
 }
}''')
    src=ROOT/'src/main/java/com/yourname/radaraddon/fleet'
    subprocess.run([shutil.which('javac'),'-encoding','UTF-8','-d',td,str(p),str(src/'NavalMineState.java'),str(src/'NavalMineRules.java')],check=True)
    subprocess.run([shutil.which('java'),'-cp',td,'NavalLifeProbe'],check=True)

# Only variable names/layer namespace/interface are changed during promotion, never geometry/UV.
cubes=0
for visual,(folder,cls,stem) in SETS.items():
    original=(ASSETS/folder/(cls+'.java')).read_text(encoding='utf-8')
    live=(JAVA/(cls+'.java')).read_text(encoding='utf-8')
    assert 'implements FleetGeometry' in live and f'"fleet/{visual}"' in live,cls
    boxes=r'\.texOffs\((\d+),\s*(\d+)\)\.addBox\(([-\d.F, ]+)'
    before=re.findall(boxes,original);after=re.findall(boxes,live)
    assert before==after and len(after)==live.count('.addBox('),(cls,len(after))
    image=Image.open(RES/'textures/fleet'/(visual+'.png')).convert('RGBA')
    for u,v,values in after:
        u,v=int(u),int(v);x,y,z,dx,dy,dz=map(lambda s:float(s.strip().removesuffix('F')),values.rstrip(', ').split(','))
        assert min(dx,dy,dz)>0
        faces=[(u+dz,v,dx,dz),(u+dz+dx,v,dx,dz),(u,v+dz,dz,dy),(u+dz,v+dz,dx,dy),(u+dz+dx,v+dz,dz,dy),(u+2*dz+dx,v+dz,dx,dy)]
        for left,top,width,height in faces:
            for a in [.001,.25,.5,.75,.999]:
                for b in [.001,.25,.5,.75,.999]:
                    px,py=int(left+a*width),int(top+b*height)
                    assert 0<=px<image.width and 0<=py<image.height and image.getpixel((px,py))[3]==255,(cls,px,py)
        cubes+=1
print(f'PASS {len(SETS)} promoted models: {cubes} positive cubes; original geometry/UV unchanged; all six sampled UV faces opaque')

new_ammo=['rim162_essm','sm6_standard','mk62_quickstrike','ww2_contact_mine']
launchers={'mk41_essm_cell':1,'mk41_essm_vls':8,'mk41_sm6_cell':1,'mk41_sm6_vls':8,'sm6_canister':1,'mk62_rack':1}
data=ROOT/'src/main/resources/data/radaraddon'
for lang in ['zh_cn','en_us']:
    names=json.loads((RES/'lang'/f'{lang}.json').read_text(encoding='utf-8'))
    for name in new_ammo:assert names['item.radaraddon.'+name]
    for name in launchers:assert names['block.radaraddon.'+name]
for name in [*new_ammo,*launchers]:
    assert json.loads((RES/'models/item'/f'{name}.json').read_text())['parent']=='builtin/entity'
    if name!='mk62_rack':json.loads((data/'recipes'/f'{name}.json').read_text())
for name,count in launchers.items():
    pools=json.loads((data/'loot_tables/blocks'/f'{name}.json').read_text())['pools']
    assert len(pools)==count+1
    for n,pool in enumerate(pools[1:],1):
        assert pool['conditions'][0]['properties']['ammo']==str(n)
        assert pool['entries'][0]['functions'][0]['count']==n
print('PASS four ammunition items, six launchers, both languages, models, recipes and exact loaded-ammo loot')
print('NOT_RUN Minecraft client/server, model/shader rendering, VS contact, actual radar hit rate and performance')
