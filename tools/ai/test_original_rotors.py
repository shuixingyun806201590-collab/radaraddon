"""Geometry/resource checks against preserved installation dimensions; no in-game rendering claim."""
import hashlib, json, math, subprocess
from pathlib import Path
from PIL import Image
from build_original_rotors import ROOT,ASSET,VARIANTS,model,stem,item_id,polygons
checks=0
def check(condition,message):
 global checks
 assert condition,message
 checks+=1
def read(path):return json.loads(path.read_text(encoding='utf8'))
for family,n in VARIANTS:
 name=stem(family,n);path=ASSET/'geo/rotor'/f'{name}.geo.json';data=read(path)
 check(data==model(family,n),'reproducible original generator '+name)
 bones=data['minecraft:geometry'][0]['bones'];by={b['name']:b for b in bones}
 check(len([b for b in bones if b.get('parent')=='Blades'])==n,'blade count '+name)
 radius=48 if family=='tail' else 221 if family=='heavy' else 149
 check(by['Propeller']['pivot']==[0,8,-12 if family=='tail' else -18],'axis '+name)
 if family!='tail':check(by['bone']['rotation']==[-90,0,0],'installation pitch '+name)
 for b in bones:
  check(not b.get('parent') or b['parent'] in by,'parent resolves '+name)
  for c in b.get('cubes',[]):
   check(all(math.isfinite(x)for x in c['origin']+c['size']),'finite geometry')
   check(all(x>0 for x in c['size']),'no transparent zero-thickness plane')
   check(set(c['uv'])=={'up','down','east','west','north','south'},'six faces')
   for uv in c['uv'].values():
    check(uv['uv'][0]>=0 and uv['uv'][1]>=0 and uv['uv'][0]+uv['uv_size'][0]<=128 and uv['uv'][1]+uv['uv_size'][1]<=16,'UV bounds')
 for i in range(n):
  cubes=by[f'Blade_{i+1}']['cubes']
  check(abs(min(c['origin'][0]for c in cubes)+radius)<1e-4,'span unchanged '+name)
  check(by[f'Blade_{i+1}']['rotation']==[0,0,-360*i/n],'uniform angular spacing')
 # Spin never scales or detaches the blade roots, and the total sweep fits the old tip envelope.
 for angle in (0,45,90,181,270):
  for pts,mat in polygons(data,angle):
   for x,y,z in pts:
    r=math.hypot(x,y-8) if family=='tail' else math.hypot(x,z)
    check(r<=math.hypot(radius,4)+.01,'preserved swept radius '+name)
 tex={'light':'modularbladehelirotor','heavy':'largemodularbladehelirotor','tail':'controlrotor'}[family]
 with Image.open(ASSET/'textures/block/rotor'/f'{tex}.png') as im:
  check(im.size==(128,16) and im.getextrema()[3]==(255,255),'opaque fresh atlas')
 item=item_id(family,n);ref=read(ASSET/'models/item'/f'{item}.json')['textures']['layer0']
 check(ref=='radaraddon:item/rotor/'+item,'separate inventory icon')
 with Image.open(ASSET/'textures'/f'{ref.split(":")[1]}.png') as im:
  box=im.getbbox();check(box is not None and max(box[2]-box[0],box[3]-box[1])>=100,'icon fills inventory frame')
 anim=read(ASSET/'animations/rotor'/f'{name}.animation.json')
 check(anim['animations']['1']['bones']['Blades']['scale']==[1,1,1],'runtime real-blade animation')
 check('Propeller' not in anim['animations']['1']['bones'],'no competing animation spin')
 # Confirm the old nonvisual control/physics code is byte-identical to the pre-task commit.
for name in ['rotor/HeliRotorBlock.java','rotor/RotorRegistry.java','rotor/RotorThrustApi.java','rotor/HeliAttitudeBus.java']:
 rel='src/main/java/com/yourname/radaraddon/'+name
 old=subprocess.check_output(['git','show','b50211a0:'+rel],cwd=ROOT).replace(b'\r\n',b'\n')
 now=(ROOT/rel).read_bytes().replace(b'\r\n',b'\n')
 check(old==now,'unchanged mechanics '+name)
# RS-1 (10-28) changed the block entity's client sync / dust / blade-angle code on purpose; its thrust, force, torque,
# command and save code must still match the pre-task commit byte for byte.
rel='src/main/java/com/yourname/radaraddon/rotor/HeliRotorBlockEntity.java'
old=subprocess.check_output(['git','show','b50211a0:'+rel],cwd=ROOT).decode('utf8').replace('\r\n','\n')
now=(ROOT/rel).read_text(encoding='utf8').replace('\r\n','\n')
def part(src,start,end):
 i=src.index(start);return src[i:src.index(end,i)]
for start,end in [('    public double maxThrustNewtons()','    public double getCommandedThrust()'),
                  ('    public double kineticFactor()','    public float getIntegrity()'),
                  ('    public void setCommandedThrust(double newtons)','    private void syncContainerData()'),
                  ('        int analog = analogCommand();','        double k = kineticFactor()'),
                  ('        shipRefresh++;','        syncContainerData();\n        if (syncCooldown-- <= 0) {\n            syncCooldown = 12;\n            sendData();\n        }\n    }\n\n    /**'),
                  ('    private int analogCommand()','    @Override\n    protected void write('),
                  ('    @Override\n    protected void write(','    @Override\n    public void registerControllers(')]:
 o=part(old,start,end)
 if start=='        shipRefresh++;':
  o=o[:o.index('        dustCooldown--;')]
 elif start=='    private int analogCommand()':
  o=o[:o.index('    private static void spawnDust(')]
 check(o.rstrip()==part(now,start,end).rstrip(),
       'unchanged mechanics HeliRotorBlockEntity: '+start.strip()[:40])
print(f'PASS {checks} original-rotor geometry/UV/animation/icon and unchanged-mechanics checks; game NOT_RUN')
