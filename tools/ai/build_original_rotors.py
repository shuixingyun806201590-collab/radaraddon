"""Original cuboid rotor assets. No old model or texture is an input.
Preserve the existing installation envelope and Gecko Propeller/Blades animation contract.
Requires Pillow for deterministic UV atlases, inventory icons and geometry previews.
"""
from pathlib import Path
import json, math, shutil, sys
sys.path.insert(0,str(Path(__file__).resolve().parent))
import zfight_lib
from PIL import Image, ImageDraw, ImageFont

ROOT=Path(__file__).resolve().parents[2]
ASSET=ROOT/'src/main/resources/assets/radaraddon'
OUT=ROOT/'build/rotor-preview'
PALETTE=[(57,68,72),(100,116,120),(175,189,188),(67,79,84),(204,151,52),(117,74,49),(65,79,83),(221,222,202)]
MATS=['casing','edge','steel','blade','amber','copper','panel','label']
VARIANTS=[(family,n) for family in ('light','heavy') for n in range(2,7)]+[('tail',2)]

def write(path,data):
 path.parent.mkdir(parents=True,exist_ok=True)
 if path.name.endswith('.geo.json'):
  geo=data['minecraft:geometry'][0]
  lines=['{','  "format_version": "1.12.0",','  "minecraft:geometry": [{',
         '    "description": '+json.dumps(geo['description'])+',','    "bones": [']
  for i,bone in enumerate(geo['bones']):
   b=dict(bone);cubes=b.pop('cubes',[])
   header=json.dumps(b)[:-1]
   if cubes:
    lines.append('      '+header+', "cubes": [')
    lines.extend('        '+json.dumps(c)+(','if j<len(cubes)-1 else '')for j,c in enumerate(cubes))
    lines.append('      ]}'+(','if i<len(geo['bones'])-1 else ''))
   else:lines.append('      '+header+'}'+(','if i<len(geo['bones'])-1 else ''))
  lines+=['    ]','  }]','}']
  path.write_text('\n'.join(lines)+'\n',encoding='utf8');return
 path.write_text(json.dumps(data,ensure_ascii=False,indent=2)+'\n',encoding='utf8')

def cube(origin,size,material='casing'):
 i=MATS.index(material);u=(i%8)*16
 return {'origin':[round(v,5) for v in origin],'size':[round(v,5) for v in size],
         'uv':{face:{'uv':[u+1,1],'uv_size':[14,14]} for face in ('north','south','east','west','up','down')}}

def round_stack(cx,cy,z,r,depth,material):
 # Disjoint horizontal strips approximate an octagonal metal housing. No overlapping exterior faces.
 result=[]
 for i in range(8):
  lo=-r+2*r*i/8;hi=-r+2*r*(i+1)/8
  edge=max(abs(lo),abs(hi));half=min(r,r*(1+math.sqrt(2)-1)-edge)
  result.append(cube([cx-half,cy+lo,z],[2*half,hi-lo,depth],material))
 return result

def body(tail=False,heavy=False):
 # All inside the original 16x16x14 gearbox envelope. No hidden/copied source geometry.
 c=[cube([-7,1,-5],[14,14,12]),cube([-8,0,5],[16,16,3],'edge'),
    cube([-6.5,1.5,-7.7],[13,13,2.7],'panel'),cube([-5,3,-8],[10,10,.3],'edge')]
 for x in (-6,5):
  for y in (2,13):c.append(cube([x,y,-8],[1,1,.5],'steel'))
 for x in (-7.8,6.7):
  for y in (4,7,10):c.append(cube([x,y,-3.8],[1.1,1,5],'edge'))
 c += [cube([-4,2,-8.1],[8,1,.3],'amber'),cube([-2,12,-8.1],[4,1.4,.3],'label')]
 if not tail:
  c += round_stack(0,8,-25,2.7,17,'steel')
  for z in (-23,-19,-10):c+=round_stack(0,8,z,4,2,'edge')
  # Thin pitch links, bearing eyes and a swashplate instead of thick brown bars.
  c += round_stack(0,8,-22,6,1.2,'panel')
  for x in (-5,5):
   c.append(cube([x-.32,7.68,-25],[.64,.64,15],'steel'))
   for z in (-25,-12):c+=round_stack(x,8,z,.9,1,'edge')
  for x,y in ((-3,5),(3,5),(-3,11),(3,11)):
   c.append(cube([x-.4,y-.4,-10.4],[.8,.8,.4],'steel'))
 if heavy:
  for x in (-7.4,6.4):c.append(cube([x,2,-6],[1,12,10],'steel'))
 return c

def model(family,n):
 tail=family=='tail';heavy=family=='heavy';radius=48 if tail else 221 if heavy else 149
 z=-12 if tail else -30;root='bb_main' if tail else 'bone'
 rootbone={'name':root,'pivot':[0,0,0] if tail else [0,8,0],'cubes':body(tail,heavy)}
 if not tail:rootbone['rotation']=[-90,0,0]
 front=z-2 if tail else z-4
 hub=round_stack(0,8,front+1,4.8,5 if tail else 9,'edge')
 hub+=round_stack(0,8,front+.3,3.5,.7,'steel')+round_stack(0,8,front,2.4,.3,'panel')
 for x,y in ((-2.6,5.4),(2.6,5.4),(-2.6,10.6),(2.6,10.6)):
  hub.append(cube([x-.3,y-.3,front+.02],[.6,.6,.28],'steel'))
 bones=[rootbone,{'name':'Propeller','parent':root,'pivot':[0,8,-12 if tail else -18],'cubes':hub},
  {'name':'Blades','parent':'Propeller','pivot':[0,8,z]}]
 for i in range(n):
  c=[cube([-12,5.4,z-1],[8,5.2,2.4],'edge'),cube([-10,6.2,z-1.4],[3,3.6,.4],'steel')]
  for y in (6,9.2):c.append(cube([-9.8,y,z-1.7],[.65,.65,.3],'panel'))
  start=12
  distance=radius-start
  for j in range(16):
   t=(j+.5)/16;end=12+distance*(j+1)/16
   width=(5.3+3.3*min(1,t*5))*(1-.45*t)
   sweep=1.5*t*t
   thick=(.95 if tail else 1.25)*(1-.35*t)
   # Leading edge, skin and trailing bevel are separate chord regions, not stacked decals.
   y=8-width/2+sweep;edge=.45;trailing=.65
   mat='amber' if j==14 else 'panel' if j<2 else 'blade'
   c.append(cube([-end,y,z-.3],[end-start,edge,thick*.72],'steel'))
   c.append(cube([-end,y+edge,z-.3],[end-start,width-edge-trailing,thick],mat))
   c.append(cube([-end,y+width-trailing,z-.3],[end-start,trailing,thick*.5],mat))
   start=end
  bones.append({'name':f'Blade_{i+1}','parent':'Blades','pivot':[0,8,z],
                'rotation':[0,0,-360*i/n],'cubes':c})
 description={'identifier':f'geometry.radaraddon_rotor_{family}_{n}', 'texture_width':128,'texture_height':16,
              'visible_bounds_width':2*radius/16+2,'visible_bounds_height':9,
              'visible_bounds_offset':[0,1.5,0]}
 data={'format_version':'1.12.0','minecraft:geometry':[{'description':description,'bones':bones}]}
 zfight_lib.fix_data(data)  # ZF-1：同平面、同朝向、露在外面的重叠面错开 0.05 px（不然轮毂衔接处闪）
 return data

def atlas(family):
 im=Image.new('RGBA',(128,16),(0,0,0,255));px=im.load()
 for i,base in enumerate(PALETTE):
  if family=='heavy' and i in (0,6):base=tuple(int(v*.8) for v in base)
  if family=='tail' and i==0:base=(65,78,83)
  for y in range(16):
   for x in range(16):
    noise=((x*11+y*17+i*3)%7)-3
    edge=8 if y==1 else -9 if y==14 else 0
    px[i*16+x,y]=tuple(max(0,min(255,v+noise+edge)) for v in base)+(255,)
 return im

def rotate(p,pivot,rotation):
 x,y,z=[p[k]-pivot[k] for k in range(3)]
 # Gecko/Bedrock handedness; main root's -90 pitch puts the shaft above its mounting block.
 for axis,deg in enumerate(rotation):
  t=math.radians(-deg);c,s=math.cos(t),math.sin(t)
  if axis==0:y,z=y*c-z*s,y*s+z*c
  elif axis==1:x,z=x*c+z*s,-x*s+z*c
  else:x,y=x*c-y*s,x*s+y*c
 return [x+pivot[0],y+pivot[1],z+pivot[2]]

def polygons(data,spin=0):
 bones=data['minecraft:geometry'][0]['bones'];by={b['name']:b for b in bones};result=[]
 for bone in bones:
  for c in bone.get('cubes',[]):
   o=c['origin'];sz=c['size'];verts=[]
   for x,y,z in [(0,0,0),(1,0,0),(1,1,0),(0,1,0),(0,0,1),(1,0,1),(1,1,1),(0,1,1)]:
    p=[o[k]+sz[k]*a for k,a in enumerate((x,y,z))];b=bone
    while b:
     rot=list(b.get('rotation',[0,0,0]));
     if b['name']=='Propeller':rot[2]=spin
     p=rotate(p,b.get('pivot',[0,0,0]),rot);b=by.get(b.get('parent'))
    verts.append(p)
   mat=int(c['uv']['north']['uv'][0]//16)
   for ids in [(0,3,2,1),(4,5,6,7),(0,4,7,3),(1,2,6,5),(3,7,6,2),(0,1,5,4)]:
    result.append(([verts[i] for i in ids],mat))
 return result

def render(data,size=(640,400),spin=15,zoom=None):
 polys=polygons(data,spin);view=[];yaw=.7;pitch=.75
 for pts,mat in polys:
  q=[]
  for x,y,z in pts:
   a=x*math.cos(yaw)+z*math.sin(yaw);b=-x*math.sin(yaw)+z*math.cos(yaw)
   q.append((a,-y*math.cos(pitch)+b*math.sin(pitch), y*math.sin(pitch)+b*math.cos(pitch)))
  view.append((q,mat))
 allp=[p for q,_ in view for p in q];xs=[p[0]for p in allp];ys=[p[1]for p in allp]
 factor=min((size[0]-30)/(max(xs)-min(xs)),(size[1]-30)/(max(ys)-min(ys)))
 cx=(max(xs)+min(xs))/2;cy=(max(ys)+min(ys))/2
 if zoom:factor,cx,cy=zoom
 im=Image.new('RGBA',size,(0,0,0,0));d=ImageDraw.Draw(im)
 for pts,mat in sorted(view,key=lambda v:sum(p[2] for p in v[0])/4):
  a,b,c=pts[:3];u=[b[i]-a[i] for i in range(3)];v=[c[i]-a[i]for i in range(3)]
  normal=[u[1]*v[2]-u[2]*v[1],u[2]*v[0]-u[0]*v[2],u[0]*v[1]-u[1]*v[0]]
  length=math.sqrt(sum(t*t for t in normal)) or 1
  shade=.67+.33*abs(sum(normal[i]*(-.3,-.7,.65)[i]for i in range(3))/length)
  color=tuple(int(v*shade)for v in PALETTE[mat])+(255,)
  d.polygon([(size[0]/2+(p[0]-cx)*factor,size[1]/2+(p[1]-cy)*factor)for p in pts],fill=color)
 return im

def stem(family,n):return f'{n}blade'+('controlrotor' if family=='tail' else family+'rotor')
def item_id(family,n):
 if family=='tail':return 'tail_rotor'
 return ('large_'if family=='heavy'else '')+'heli_rotor'+(f'_{n}_blade'if n!=2 else '')

def main():
 OUT.mkdir(parents=True,exist_ok=True)
 ani={'format_version':'1.8.0','animations':{'1':{'loop':True,'bones':{'Blades':{'scale':[1,1,1]}}},
  '2':{'loop':True,'animation_length':1,'bones':{'Propeller':{'rotation':{'0.0':[0,0,0],'1.0':[0,0,360]}}}}},'geckolib_format_version':2}
 for family,n in VARIANTS:
  data=model(family,n);name=stem(family,n);item=item_id(family,n)
  write(ASSET/'geo/rotor'/f'{name}.geo.json',data)
  write(ASSET/'animations/rotor'/f'{name}.animation.json',ani)
  icon=render(data,(256,256),spin=28);icon.resize((128,128),Image.Resampling.LANCZOS).save(ASSET/'textures/item/rotor'/f'{item}.png')
  write(ASSET/'models/item'/f'{item}.json',{'parent':'minecraft:item/generated','textures':{'layer0':f'radaraddon:item/rotor/{item}'}})
 for family,files in [('light',['modularbladehelirotor','2bladehelirotor']),('heavy',['largemodularbladehelirotor','largehelirotor']),('tail',['controlrotor'])]:
  for name in files:atlas(family).save(ASSET/'textures/block/rotor'/f'{name}.png')
 # Replace unused legacy aliases too, without deleting paths a resource pack could reference.
 for family,geo,icon in [('light','helirotor','helirotor'),('heavy','largehelirotor','largerotor')]:
  write(ASSET/'geo/rotor'/f'{geo}.geo.json',model(family,2));write(ASSET/'animations/rotor'/f'{geo}.animation.json',ani)
  shutil.copyfile(ASSET/'textures/item/rotor'/f'{item_id(family,2)}.png',ASSET/'textures/item/rotor'/f'{icon}.png')
 shutil.copyfile(ASSET/'textures/item/rotor/tail_rotor.png',ASSET/'textures/item/rotor/controlrotor.png')
 for family,name in [('light','helicopterblade'),('heavy','heavyhelicopterblade')]:
  data=model(family,2);bones=data['minecraft:geometry'][0]['bones']
  for b in bones:
   if b['name']!='Blade_1':b.pop('cubes',None)
  render(data,(256,256),spin=15).resize((128,128),Image.Resampling.LANCZOS).save(ASSET/'textures/item/rotor'/f'{name}.png')
 sheet=Image.new('RGB',(1560,1140),'#151d25');d=ImageDraw.Draw(sheet)
 try:font=ImageFont.truetype('C:/Windows/Fonts/arial.ttf',22);small=ImageFont.truetype('C:/Windows/Fonts/arial.ttf',17)
 except OSError:font=small=ImageFont.load_default()
 d.text((28,22),'RADARADDON / ORIGINAL ROTOR SERIES',font=font,fill='#edf3f4')
 for k,(family,n) in enumerate(VARIANTS):
  x=(k%3)*520;y=70+(k//3)*265
  d.rounded_rectangle((x+12,y,x+508,y+250),radius=12,fill='#202c36')
  im=render(model(family,n),(490,205));sheet.paste(im,(x+15,y+10),im)
  diameter=6 if family=='tail' else 27.625 if family=='heavy' else 18.625
  d.text((x+26,y+221),f'{family.upper()} / {n} BLADES / {diameter:g} BLOCK DIA.',font=small,fill='#b9cbd2')
 # Last panel is a hub detail view, not a different-sized model.
 detail=render(model('heavy',4),(490,205),spin=25,zoom=(4,0,-20));sheet.paste(detail,(1055,875),detail)
 d.text((1066,1086),'GEARBOX / ROOT CLAMPS - DETAIL',font=small,fill='#b9cbd2')
 sheet.save(OUT/'rotor-series.png')
 frames=[]
 for i in range(32):
  frame=Image.new('RGB',(800,500),'#202c36');im=render(model('light',4),(800,500),spin=i*360/32,zoom=(2.1,0,-24))
  frame.paste(im,(0,0),im);frames.append(frame)
 frames[0].save(OUT/'rotor-spin.gif',save_all=True,append_images=frames[1:],duration=42,loop=0)
 print('Generated 11 original variants + 2 legacy aliases, 5 atlases, 16 icons, 13 animations; previews:',OUT)

if __name__=='__main__':main()
