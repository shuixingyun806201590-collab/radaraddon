"""Original MC soldier art. Units: 16 px/block, +Y up, -Z forward.

Vanilla 1.20.1 pillager facial pixels are retained by user request; equipment
textures are original. No weapon mechanics, AI or combat values are supplied.
Builds editable cuboids/meshes, pixel atlas, articulated GLB and SamModels.
"""
from pathlib import Path
import base64, copy, io, json, math, struct, uuid
import numpy as np
from PIL import Image, ImageDraw
from scipy.spatial.transform import Rotation as Rot

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / 'docs/ai/assets/soldier_20261106'
OUT.mkdir(parents=True, exist_ok=True)
NS = uuid.UUID('be629762-7535-4ac7-9591-d833aa859174')
def uid(s): return str(uuid.uuid5(NS, s))
def write(path, d): path.write_text(json.dumps(d, ensure_ascii=False, indent=2)+'\n')
def quat(a): return Rot.from_euler('ZYX', np.asarray(a)[::-1], degrees=True).as_quat()
def euler(q): return Rot.from_quat(q).as_euler('ZYX', degrees=True)[::-1]

# Outward winding. In each face vertex 0 is its visible top left.
FACES = {
 'north': [0,1,2,3], 'south': [5,4,7,6],
 'west': [4,0,3,7], 'east': [1,5,6,2],
 'up': [4,5,1,0], 'down': [3,2,6,7],
}
def corners(lo, hi):
 x,y,z=lo; X,Y,Z=hi
 return np.array([[x,Y,z],[X,Y,z],[X,y,z],[x,y,z], [x,Y,Z],[X,Y,Z],[X,y,Z],[x,y,Z]],float)

PALETTES = {
 'cloth':['#3e4a38','#515e44','#637154','#758164'],
 'helmet':['#303d30','#465440','#5b6950','#707d60'],
 'webbing':['#494d38','#626447','#7e7c57','#97916a'],
 'steel':['#252d2e','#394345','#515d5d','#6c7774'],
 'stock':['#353c32','#4e5642','#687052','#858a69'],
 'skin':['#616968','#8b9492','#99a4a2','#b4c0be'],
 'boot':['#252b29','#343d37','#465047','#5b6457'],
 'wood':['#50341f','#795034','#9b6a41','#bd8b53'],
 'wood_dark':['#382b23','#5d4231','#7a593e','#96744e'],
 'gunmetal':['#1c2428','#303b40','#48545a','#626d71'],
 'lens':['#152c32','#24434b','#3e6267','#789494'],
 'tube_olive':['#30372c','#4f5940','#677251','#818b68'],
 'control_olive':['#46432f','#686248','#898064','#a39778'],
 'missile_grey':['#484e4a','#737d77','#9ca79d','#c0c8ba'],
 'missile_light':['#717972','#a6aea3','#c5ccbe','#dfe2d4'],
}

VANILLA=Image.open(Path(__file__).parent/'reference/pillager.png').convert('RGBA')
def box_uv(tex,size,face):
 u,v=tex;x,y,z=size
 return {'north':(u+z,v+z,u+z+x,v+z+y),'south':(u+2*z+x,v+z,u+2*z+2*x,v+z+y),'west':(u,v+z,u+z,v+z+y),'east':(u+z+x,v+z,u+2*z+x,v+z+y),'up':(u+z,v,u+z+x,v+z),'down':(u+z+x,v,u+z+2*x,v+z)}[face]

class Atlas:
 def __init__(self,reference=False):
  self.reference=reference
  self.im=Image.new('RGBA',(256,256),(0,0,0,0));self.x=1;self.y=1;self.row=0;self.tiles=[]
 def alloc(self,w,h,kind,face,name):
  w=max(1,math.ceil(w));h=max(1,math.ceil(h))
  if self.x+w+1>256:self.x=1;self.y+=self.row+2;self.row=0
  if self.y+h+1>256:raise ValueError('atlas full')
  x,y=self.x,self.y;self.x+=w+2;self.row=max(self.row,h)
  tile=self.paint(w,h,kind,face,name)
  self.im.paste(tile,(x,y));self.im.paste(tile.crop((0,0,w,1)),(x,y-1));self.im.paste(tile.crop((0,h-1,w,h)),(x,y+h))
  self.im.paste(tile.crop((0,0,1,h)),(x-1,y));self.im.paste(tile.crop((w-1,0,w,h)),(x+w,y))
  self.tiles.append({'name':name,'face':face,'rect':[x,y,x+w,y+h],'material':kind})
  return [x,y,x+w,y+h]
 def paint(self,w,h,kind,face,name):
  # Preserve the actual vanilla facial identity, not a hand-drawn approximation.
  original={'face':((0,0),(8,10,8)),'illager_nose':((24,0),(2,4,2))}
  if self.reference:
   original.update({'uniform_body':((16,20),(8,12,6)),'robe':((0,38),(8,20,6)),
                    'uniform_right_arm':((40,46),(4,12,4)),'uniform_left_arm':((40,46),(4,12,4)),
                    'uniform_right_leg':((0,22),(4,12,4)),'uniform_left_leg':((0,22),(4,12,4))})
  if name in original:
   tex,size=original[name];f=face
   if 'left_' in name:f={'west':'east','east':'west'}.get(face,face)
   tile=VANILLA.crop(box_uv(tex,size,f))
   if 'left_' in name:tile=tile.transpose(Image.Transpose.FLIP_LEFT_RIGHT)
   return tile.resize((w,h),Image.Resampling.NEAREST)
  pal=PALETTES[kind];a=Image.new('RGBA',(w,h),pal[2 if face=='up' else 0 if face=='down' else 1]);d=ImageDraw.Draw(a)
  # Sparse authored clusters; never random noise or a repeated full-face border.
  if w>=4 and h>=4:
   d.line((1,0,w-2,0),fill=pal[2]);d.line((1,h-1,w-2,h-1),fill=pal[0])
  if kind=='cloth':
   if 'leg' in name:
    d.rectangle((0,h-4,w-1,h-1),fill=PALETTES['boot'][1]);d.line((0,h-1,w-1,h-1),fill=PALETTES['boot'][0])
    if face in ['north','south'] and h>7:
     d.line((1,5,w-2,5),fill=pal[0]);d.point((1,6),fill=pal[2]);d.line((w-1,0,w-1,h-5),fill=pal[0])
   elif 'arm' in name:
    if face not in ['up','down']:
     d.rectangle((0,h-3,w-1,h-1),fill=PALETTES['skin'][2]);d.line((0,h-4,w-1,h-4),fill=pal[0])
     if h>7:d.line((1,5,w-2,5),fill=pal[2])
     if face in ['east','west']:d.rectangle((1,2,min(w-1,2),3),fill=PALETTES['webbing'][2])
    elif face=='down':d.rectangle((0,0,w,h),fill=PALETTES['skin'][1])
   elif face=='north':
    d.line((w//2,0,w//2,h-1),fill=pal[0]);d.rectangle((1,2,2,4),fill=pal[2]);d.rectangle((w-3,2,w-2,4),fill=pal[2])
  elif kind=='skin':
   if name=='face':
    if face=='north':
     d.line((1,3,6,3),fill='#303b34')
     d.rectangle((1,4,2,4),fill='#d1d4bc');d.rectangle((5,4,6,4),fill='#d1d4bc')
     d.point((2,4),fill='#34594c');d.point((5,4),fill='#34594c')
     d.line((2,8,5,8),fill=pal[0]);d.line((1,6,1,7),fill=pal[2]);d.line((6,6,6,7),fill=pal[2])
    elif face in ['west','east']:
     d.line((4,2,4,h-2),fill=PALETTES['webbing'][0]);d.line((1,h-2,3,h-2),fill=pal[2])
    elif face=='south':d.line((1,h-2,w-2,h-2),fill=pal[2])
   elif name=='illager_nose' and face=='north':
    d.line((0,0,0,h-2),fill=pal[2]);d.line((0,h-1,w-1,h-1),fill=pal[0])
  elif kind=='webbing':
   if face in ['north','south'] and w>=4 and h>=4:
    d.line((0,2,w-1,2),fill=pal[0]);d.line((1,1,w-2,1),fill=pal[2])
    if 'pack' in name:
     for xx in [1,w-2]:d.line((xx,2,xx,h-1),fill=pal[0]);d.point((xx,h-2),fill=pal[3])
    elif 'vest' in name:
     d.line((1,0,1,h-1),fill=pal[2]);d.line((w-2,0,w-2,h-1),fill=pal[2]);d.line((3,h-2,w-4,h-2),fill=pal[0])
    else:d.point((w//2,2),fill=pal[3])
  elif kind=='helmet':
   if w>=5 and h>=3:
    d.line((2,0,min(w-2,5),0),fill=pal[2])
  elif kind in ['steel','gunmetal']:
   if face in ['west','east'] and w>=6 and h>=3:
    d.line((2,1,w-3,1),fill=pal[2])
    if kind=='steel':d.rectangle((max(1,w//2-1),1,w//2,2),fill=pal[0])
    if 'handguard' in name:
     for xx in range(2,w-2,3):d.line((xx,1,xx,min(h-2,3)),fill=pal[0])
   if 'muzzle' in name and face=='north' and w>=2:d.rectangle((w//3,h//3,w-1-w//3,h-1-h//3),fill='#111918')
   if 'magazine_' in name and face in ['west','east']:
    d.rectangle((0,0,w-1,h-1),fill=pal[1])
    for xx in [w//3,2*w//3]:d.line((xx,0,xx,h-1),fill=pal[0])
  elif kind=='stock' and w>4 and h>2:
   d.line((1,h-2,w-2,h-2),fill=pal[0]);d.line((1,1,max(1,w//2),1),fill=pal[2])
  elif kind in ['wood','wood_dark'] and w>=4 and h>=3:
   # Long deliberate grain clusters, without random mottling.
   d.line((1,h//2,max(1,w-3),h//2),fill=pal[0])
   if h>=6:d.line((max(1,w//3),h//2+2,w-2,h//2+2),fill=pal[2])
  elif kind=='lens':
   d.rectangle((0,0,w-1,h-1),fill=pal[1])
   if w>=3 and h>=3:d.line((1,1,w-2,1),fill=pal[3])
  elif kind in ['tube_olive','control_olive','missile_grey','missile_light']:
   if kind=='control_olive' and w>=7 and h>=4:
    d.line((2,h-2,w-3,h-2),fill=pal[0]);d.point((w-2,1),fill=pal[3])
  return a

class Model:
 def __init__(self,name):self.name=name;self.groups={};self.elements=[];self.atlas=Atlas(name=='pillager_reference');self.clips=[]
 def group(self,name,origin=(0,0,0),parent=None):
  self.groups[name]={'name':name,'uuid':uid(self.name+':'+name),'origin':list(origin),'parent':parent,'rotation':[0,0,0]};return name
 def box(self,name,lo,hi,material,parent,density=1):
  pts=corners(lo,hi);faces={}
  for face,ix in FACES.items():
   p=pts[ix];w=np.linalg.norm(p[1]-p[0])*density;h=np.linalg.norm(p[3]-p[0])*density
   faces[face]={'uv':self.atlas.alloc(w,h,material,face,name),'texture':0}
  e={'name':name,'uuid':uid(self.name+':cube:'+name),'type':'cube','from':list(lo),'to':list(hi),'origin':[0,0,0],'rotation':[0,0,0],'box_uv':False,'rescale':False,'faces':faces,'parent':parent}
  self.elements.append(e);return e
 def mesh(self,name,vertices,faces,material,parent,density=2):
  vs={str(i):list(map(float,p)) for i,p in enumerate(vertices)};fs={};tiles={}
  for i,ids in enumerate(faces):
   ps=np.array([vertices[j] for j in ids]);n=np.cross(ps[1]-ps[0],ps[2]-ps[0]);n/=np.linalg.norm(n)
   axis=int(np.argmax(np.abs(n)));axes=[a for a in [2,1,0] if a!=axis]
   uv=ps[:,axes].copy();uv[:,1]*=-1;lo=uv.min(0);hi=uv.max(0)
   face=['east' if n[0]>0 else 'west','up' if n[1]>0 else 'down','south' if n[2]>0 else 'north'][axis]
   # Coplanar triangles share one planar UV tile: no grain/seam reset.
   key=tuple(np.round(n,5))+tuple(np.round([np.dot(n,ps[0])],5))
   if key not in tiles:
    pp=np.array(vertices);on=pp[np.abs(pp@n-np.dot(n,ps[0]))<1e-5][:,axes].copy();on[:,1]*=-1
    lo=on.min(0);hi=on.max(0);tiles[key]=(lo,hi,self.atlas.alloc(*(hi-lo)*density,material,face,name))
   lo,hi,(u,v,U,V)=tiles[key]
   uv=(uv-lo)/(hi-lo)*[U-u,V-v]+[u,v]
   fs[str(i)]={'vertices':[str(j) for j in ids],'uv':{str(j):q.tolist() for j,q in zip(ids,uv)},'texture':0}
  e={'name':name,'uuid':uid(self.name+':mesh:'+name),'type':'mesh','vertices':vs,'faces':fs,'origin':[0,0,0],'rotation':[0,0,0],'parent':parent}
  self.elements.append(e);return e
 def data(self):
  def tree(name):
   g=copy.deepcopy(self.groups[name]);g.pop('parent');g['children']=[e['uuid'] for e in self.elements if e['parent']==name]+[tree(n) for n,v in self.groups.items() if v['parent']==name];g.update(export=True,isOpen=True,visibility=True);return g
  buf=io.BytesIO();self.atlas.im.save(buf,format='PNG')
  return {'meta':{'format_version':'4.10','model_format':'free','box_uv':False},'name':self.name,'model_identifier':self.name,'resolution':{'width':256,'height':256},'elements':[{k:v for k,v in e.items() if k!='parent'} for e in self.elements],'outliner':[tree(n) for n,g in self.groups.items() if g['parent'] is None], 'textures':[{'name':self.name+'.png','id':'0','uuid':uid(self.name+':texture'),'mode':'bitmap','internal':True,'saved':True,'source':'data:image/png;base64,'+base64.b64encode(buf.getvalue()).decode(),'width':256,'height':256,'uv_width':256,'uv_height':256}], 'animations':self.clips}

def soldier(m,reference=False):
 m.group('root');m.group('body',(0,24,0),'root');m.group('head',(0,24,0),'root')
 m.group('right_arm',(-5,22,0),'root');m.group('left_arm',(5,22,0),'root')
 m.group('right_leg',(-2,12,0),'root');m.group('left_leg',(2,12,0),'root')
 m.group('nose',(0,26,0),'head');m.group('hat',(0,24,0),'head')
 m.box('face',(-4,24,-4),(4,34,4),'skin','head')
 m.box('illager_nose',(-1,23,-6),(1,27,-4),'skin','nose')
 m.box('uniform_body',(-4,12,-3),(4,24,3),'cloth','body')
 m.box('uniform_right_arm',(-8,12,-2),(-4,24,2),'cloth','right_arm')
 m.box('uniform_left_arm',(4,12,-2),(8,24,2),'cloth','left_arm')
 m.box('uniform_right_leg',(-4,0,-2),(0,12,2),'cloth','right_leg')
 m.box('uniform_left_leg',(0,0,-2),(4,12,2),'cloth','left_leg')
 if reference:
  # Vanilla robe inflation (.5) changes geometry, not its UV extent.
  e=m.box('robe',(-4,4,-3),(4,24,3),'cloth','body');e['from']=(np.array(e['from'])-.5).tolist();e['to']=(np.array(e['to'])+.5).tolist();return
 m.box('helmet_shell',(-4.5,31,-4.5),(4.5,34,4.5),'helmet','hat')
 m.box('helmet_crown',(-4,34,-4),(4,35.5,4),'helmet','hat')
 m.box('helmet_brim',(-4.6,31,-4.9),(4.6,31.6,-4.4),'helmet','hat')
 m.box('helmet_nape',(-4.5,29.8,3.9),(4.5,31.1,4.5),'helmet','hat')
 m.box('vest',(-4.2,15,-3.4),(4.2,23,3.4),'webbing','body')
 for i in range(3):m.box('chest_pouch_'+str(i),(-3.6+i*2.4,16,-4.5),(-1.6+i*2.4,19,-3.3),'webbing','body')
 m.box('belt',(-4.3,13,-3.6),(4.3,14,3.6),'webbing','body')
 m.box('canteen',(-5.3,13,0),(-4.1,16,2.5),'stock','body')
 m.box('utility_pouch',(4.1,13,0),(5.3,16,2.5),'webbing','body')
 m.box('backpack',(-3.5,15,3.3),(3.5,23,6.3),'webbing','body')
 m.box('backpack_flap',(-3.6,21,6.2),(3.6,23,6.8),'webbing','body')
 m.box('pack_side_left',(3.4,16,4),(4.7,21,6.2),'webbing','body')
 m.box('pack_side_right',(-4.7,16,4),(-3.4,21,6.2),'webbing','body')

def element_faces(el):
 if el['type']=='mesh':
  for f in el['faces'].values():
   yield np.array([el['vertices'][i] for i in f['vertices']]),np.array([f['uv'][i] for i in f['vertices']])
 else:
  pts=corners(el['from'],el['to'])
  for face,ix in FACES.items():
   u,v,U,V=el['faces'][face]['uv'];yield pts[ix],np.array([[u,v],[U,v],[U,V],[u,V]])

from weapons import weapon
import verba
from poses import SCALES,SUPPORT,RIGHT_GRIP,LMG_CARRY_SUPPORT,clips_for

def articulate(m):
 m.group('torso',(0,14,0),'root')
 for name in ['body','head','right_arm','left_arm']:m.groups[name]['parent']='torso'
 for side,x in [('right',-6),('left',6)]:
  bone=side+'_forearm';m.group(bone,(x,18,0),side+'_arm')
  upper=next(e for e in m.elements if e['name']=='uniform_'+side+'_arm');lower=copy.deepcopy(upper)
  lower.update(name='uniform_'+side+'_forearm',uuid=uid(m.name+':cube:uniform_'+side+'_forearm'),parent=bone)
  upper['from'][1]=18;lower['to'][1]=18
  for face in ['north','south','west','east']:
   uv=upper['faces'][face]['uv'];mid=(uv[1]+uv[3])/2
   upper['faces'][face]['uv'][3]=mid;lower['faces'][face]['uv'][1]=mid
  upper['faces']['down']['uv']=m.atlas.alloc(4,4,'cloth','down','elbow_cap_'+side)
  lower['faces']['up']['uv']=m.atlas.alloc(4,4,'cloth','up','elbow_cap_'+side)
  m.elements.append(lower)

def scale_held(m):
 s=SCALES[m.kind]
 for name in ['weapon','magazine']:m.groups[name]['origin']=(np.array(m.groups[name]['origin'])*s).tolist()
 for e in m.elements:
  if e['parent'] not in ['weapon','magazine']:continue
  if e['type']=='mesh':e['vertices']={k:(np.array(v)*s).tolist() for k,v in e['vertices'].items()}
  else:
   for key in ['from','to']:e[key]=(np.array(e[key])*s).tolist()

SHOULDERS=[np.array([-5,22,0.]),np.array([5,22,0.])]
HANDS=[np.array([-1,-9,0.]),np.array([1,-9,0.])]

def align(a,b):
 a=a/np.linalg.norm(a);b=b/np.linalg.norm(b);cross=np.cross(a,b)
 q=np.r_[cross,1+np.dot(a,b)];return Rot.from_quat(q/np.linalg.norm(q))
def smooth(t,a,b):
 t=np.clip((t-a)/(b-a),0,1);return t*t*(3-2*t)
def legacy_pose(clip,t,kind='rifle'):
 # Equal-radius sphere intersection keeps both rigid vanilla arms connected.
 yaw=12.;pitch=-19.;mag=0.;hand=np.array([0,.5,-3.5]);leg=0.;down=.55;chin=-5.
 if clip=='aim':
  p=smooth(t,0,.75)*(1-smooth(t,2.25,3));pitch=-19+19*p;yaw=12*(1-p);down=.55-.35*p
 elif clip=='reload':
  reach=smooth(t,0,.55)*(1-smooth(t,2.65,3.2));mag=-3*smooth(t,.6,1.15)*(1-smooth(t,1.85,2.5))
  hand=hand*(1-reach)+np.array([0,-1.7+mag,-1.9])*reach;pitch=-19+19*reach;yaw=12+13*reach;down=.55+.55*reach
  chin=-5+15*reach
 elif clip=='walk':leg=20*math.sin(2*math.pi*t/1.2)
 if kind=='svd':down+=.3;chin+=3
 breath=.25*math.sin(2*math.pi*t/(1.2 if clip=='walk' else 2.4)) if clip in ['hold','walk'] else 0
 q=Rot.from_euler('ZYX',[0,yaw,pitch+breath],degrees=True)
 d=q.apply(hand);a=SHOULDERS[0];b=SHOULDERS[1]-d
 axis=(b-a)/np.linalg.norm(b-a);center=(a+b)/2;radius=np.linalg.norm(HANDS[0]);rr=radius*radius-np.linalg.norm(b-a)**2/4
 assert rr>0
 v=np.array([0,-down,-1.]);v-=axis*np.dot(v,axis);v/=np.linalg.norm(v)
 grip=center+v*math.sqrt(rr)
 right=align(HANDS[0],grip-a);left=align(HANDS[1],grip+d-SHOULDERS[1])
 poses={n:{'rotation':[0,0,0],'position':[0,0,0]} for n in ['head','right_arm','left_arm','right_leg','left_leg','weapon','magazine']}
 poses['right_arm']['rotation']=right.as_euler('ZYX',degrees=True)[::-1].tolist();poses['left_arm']['rotation']=left.as_euler('ZYX',degrees=True)[::-1].tolist()
 poses['weapon']={'rotation':q.as_euler('ZYX',degrees=True)[::-1].tolist(),'position':grip.tolist()}
 poses['magazine']['position']=[0,mag,0]
 poses['head']['rotation']=[chin,0,0]
 poses['right_leg']['rotation']=[leg,0,0];poses['left_leg']['rotation']=[-leg,0,0]
 return poses, {'right_grip':grip.tolist(),'left_grip':(grip+d).tolist(),'magazine_offset':mag}

from poses import pose,LENGTHS
def rest_pose(m):
 # Editable project and ordinary GLB viewers open with the gun in the hands.
 p,_=pose('hold',0,m.kind);grip=np.array(p['weapon']['position'])
 for bone,state in p.items():m.groups[bone]['rotation']=state['rotation']
 for bone in ['weapon','magazine']:m.groups[bone]['origin']=(np.array(m.groups[bone]['origin'])+grip).tolist()
 for el in m.elements:
  if el['parent'] in ['weapon','magazine']:
   if el['type']=='mesh':el['vertices']={k:(np.array(v)+grip).tolist() for k,v in el['vertices'].items()}
   else:
    for field in ['from','to']:el[field]=(np.array(el[field])+grip).tolist()

def animate(m):
 for name,duration in clips_for(m.kind).items():
  clip={'name':name,'uuid':uid(m.name+':clip:'+name),'loop':'loop' if name in ['hold','walk'] else 'hold','length':duration,'animators':{}}
  fps=120
  times=np.linspace(0,duration,round(duration*fps)+1)
  for bone in pose('hold',0,m.kind)[0]:
   keys=[]
   for t in times:
    p,_=pose(name,t,m.kind)
    for ch in ['rotation','position']:
     value=np.array(p[bone][ch])
     if ch=='rotation':value-=m.groups[bone]['rotation']
     elif bone=='weapon':value-=m.groups['weapon']['origin']
     keys.append({'channel':ch,'time':round(float(t),7),'interpolation':'linear','uuid':uid(f'{m.name}:{name}:{bone}:{ch}:{t}'),'data_points':[dict(zip('xyz',map(float,value)))]})
   clip['animators'][m.groups[bone]['uuid']]={'name':bone,'type':'bone','keyframes':keys}
  m.clips.append(clip)

def export_glb(m):
 binary=bytearray();g={'asset':{'version':'2.0','generator':'radaraddon original soldier cuboid exporter'},'scene':0,'scenes':[{'nodes':[]}],'nodes':[],'meshes':[],'accessors':[],'bufferViews':[],
 'materials':[{'name':'original_pixel_atlas','pbrMetallicRoughness':{'baseColorTexture':{'index':0},'metallicFactor':0,'roughnessFactor':1},'alphaMode':'MASK','alphaCutoff':.5,'doubleSided':False}],
 'textures':[{'source':0,'sampler':0}],'samplers':[{'magFilter':9728,'minFilter':9728,'wrapS':33071,'wrapT':33071}]}
 def blob(raw,target=None):
  binary.extend(b'\0'*(-len(binary)%4));v={'buffer':0,'byteOffset':len(binary),'byteLength':len(raw)}
  if target:v['target']=target
  g['bufferViews'].append(v);binary.extend(raw);return len(g['bufferViews'])-1
 def acc(vals,kind,index=False):
  a=np.array(vals,dtype='<u4' if index else '<f4');v={'bufferView':blob(a.tobytes(),34963 if index else None),'componentType':5125 if index else 5126,'type':kind,'count':len(a),'min':np.atleast_1d(a.min(0)).astype(float).tolist(),'max':np.atleast_1d(a.max(0)).astype(float).tolist()};g['accessors'].append(v);return len(g['accessors'])-1
 s=io.BytesIO();m.atlas.im.save(s,format='PNG');g['images']=[{'bufferView':blob(s.getvalue()),'mimeType':'image/png'}]
 names={n:i for i,n in enumerate(m.groups)}
 for name,bone in m.groups.items():
  org=np.array(bone['origin']);parent=bone['parent'];po=np.array(m.groups[parent]['origin']) if parent else np.zeros(3)
  node={'name':name,'translation':((org-po)/16).tolist(),'rotation':quat(bone['rotation']).tolist()}
  children=[names[n] for n,b in m.groups.items() if b['parent']==name]
  if children:node['children']=children
  if not parent:g['scenes'][0]['nodes'].append(names[name])
  vp=[];vn=[];vt=[];idx=[]
  for el in m.elements:
   if el['parent']!=name:continue
   for ps,uv in element_faces(el):
    ps=(ps-org)/16;normal=np.cross(ps[1]-ps[0],ps[2]-ps[0]);normal/=np.linalg.norm(normal);j=len(vp)
    vp.extend(ps);vn.extend([normal]*len(ps));vt.extend(uv/256)
    for k in range(1,len(ps)-1):idx.extend([j,j+k,j+k+1])
  if vp:
   node['mesh']=len(g['meshes']);g['meshes'].append({'name':name,'primitives':[{'attributes':{'POSITION':acc(vp,'VEC3'),'NORMAL':acc(vn,'VEC3'),'TEXCOORD_0':acc(vt,'VEC2')},'indices':acc(idx,'SCALAR',True),'material':0}]})
  g['nodes'].append(node)
 if m.clips:g['animations']=[]
 for c in m.clips:
  anim={'name':c['name'],'samplers':[],'channels':[],'extras':{'loop':c['loop']}}
  for ident,stream in c['animators'].items():
   bone=stream['name'];org=np.array(m.groups[bone]['origin']);parent=m.groups[bone]['parent'];po=np.array(m.groups[parent]['origin']) if parent else np.zeros(3)
   for ch in ['rotation','position']:
    ks=[k for k in stream['keyframes'] if k['channel']==ch];ts=[k['time'] for k in ks];vals=[np.array([k['data_points'][0][a] for a in 'xyz']) for k in ks]
    if ch=='rotation':vals=[quat(v+np.array(m.groups[bone]['rotation'])) for v in vals];typ='VEC4';target='rotation'
    else:vals=[(org-po+v)/16 for v in vals];typ='VEC3';target='translation'
    si=len(anim['samplers']);anim['samplers'].append({'input':acc(ts,'SCALAR'),'output':acc(vals,typ),'interpolation':'LINEAR'});anim['channels'].append({'sampler':si,'target':{'node':names[bone],'path':target}})
  g['animations'].append(anim)
 g['buffers']=[{'byteLength':len(binary)}];js=json.dumps(g,separators=(',',':')).encode();js+=b' '*(-len(js)%4);binary.extend(b'\0'*(-len(binary)%4));raw=struct.pack('<III',0x46546c67,2,28+len(js)+len(binary))+struct.pack('<II',len(js),0x4e4f534a)+js+struct.pack('<II',len(binary),0x004e4942)+binary;(OUT/(m.name+'.glb')).write_bytes(raw)

def export_item(m):
 if any(e['type']=='mesh' for e in m.elements):
  write(OUT/(m.name+'.item.json'),{'parent':'builtin/entity','textures':{'particle':'radaraddon:item/'+m.name},'gui_light':'side','display':{'gui':{'rotation':[0,90,0],'scale':[.65,.65,.65]},'thirdperson_righthand':{'rotation':[0,0,0],'translation':[0,1,-2],'scale':[1,1,1]}}})
  return
 # Weapon muzzle -Z; display transforms are candidates, not an in-game test.
 es=[]
 for el in m.elements:
  es.append({'name':el['name'],'from':(np.array(el['from'])+[8,8,8]).tolist(),'to':(np.array(el['to'])+[8,8,8]).tolist(),'faces':{f:{'uv':(np.array(q['uv'])/16).tolist(),'texture':'#0'} for f,q in el['faces'].items()}})
 d={'credit':'Original radaraddon soldier art','texture_size':[256,256],'textures':{'0':'radaraddon:item/'+m.name,'particle':'radaraddon:item/'+m.name},'elements':es,'display':{
 'gui':{'rotation':[25,140,0],'translation':[0,-1,0],'scale':[.75,.75,.75]},
 'ground':{'rotation':[0,0,90],'translation':[0,2,0],'scale':[.45,.45,.45]},
 'fixed':{'rotation':[0,90,0],'translation':[0,0,0],'scale':[.8,.8,.8]},
 'thirdperson_righthand':{'rotation':[0,0,0],'translation':[0,1,-2],'scale':[1,1,1]},
 'thirdperson_lefthand':{'rotation':[0,0,0],'translation':[0,1,-2],'scale':[1,1,1]},
 'firstperson_righthand':{'rotation':[0,-10,0],'translation':[2,-1,-3],'scale':[.8,.8,.8]},
 'firstperson_lefthand':{'rotation':[0,10,0],'translation':[2,-1,-3],'scale':[.8,.8,.8]}}}
 write(OUT/(m.name+'.item.json'),d)

def export_sam(m):
 """Ready-to-copy art resources for the repository's SamNode/SamModels loader.

 Each pose clip has an asset ID so no shared renderer changes are necessary.
 Registry, entity state and animation blending remain the integrator's work.
 """
 dest=OUT/'game_resources/assets/radaraddon';(dest/'sam_models').mkdir(parents=True,exist_ok=True);(dest/'textures/sam').mkdir(parents=True,exist_ok=True)
 result=[]
 for clip in (m.clips or [None]):
  ident=m.name+('_'+clip['name'] if clip else '')
  def node(name):
   b=m.groups[name];track={'p':[],'r':[],'s':[]}
   if clip:
    stream=clip['animators'].get(b['uuid'],{}).get('keyframes',[])
    for ch,key in [('position','p'),('rotation','r')]:
     for k in stream:
      if k['channel']==ch:
       v=[k['data_points'][0][a]/(16 if ch=='position' else 1) for a in 'xyz'];track[key].append([k['time']]+v)
   qs=[]
   for el in m.elements:
    if el['parent']!=name:continue
    for ps,uv in element_faces(el):
     ps=ps/16;uv=uv/256;n=np.cross(ps[1]-ps[0],ps[2]-ps[0]);n/=np.linalg.norm(n)
     if len(ps)==3:ps=np.vstack([ps,ps[-1]]);uv=np.vstack([uv,uv[-1]])
     qs.append([float(a) for i in range(4) for a in [*ps[i],*uv[i],*n]])
   return {'name':name,'cell':0,'p':(np.array(b['origin'])/16).tolist(),'r':b['rotation'],'ready':{'p':[],'r':[],'s':[]},'launch':track,'q':qs,'children':[node(n) for n,c in m.groups.items() if c['parent']==name]}
  write(dest/'sam_models'/f'{ident}.json',{'nodes':[node(n) for n,b in m.groups.items() if b['parent'] is None]});m.atlas.im.save(dest/'textures/sam'/f'{ident}.png');result.append(ident)
 if m.name in ['field_rifle','squad_lmg','marksman_svd','verba_launcher']:
  (dest/'models/item').mkdir(parents=True,exist_ok=True);(dest/'textures/item').mkdir(parents=True,exist_ok=True)
  (dest/'models/item'/f'{m.name}.json').write_bytes((OUT/f'{m.name}.item.json').read_bytes());m.atlas.im.save(dest/'textures/item'/f'{m.name}.png')
 return result

def main():
 models=[]
 for name,kind in [('soldier_rifle','rifle'),('soldier_lmg','lmg'),('soldier_sniper','svd'),('soldier_verba','verba'),('soldier_unarmed',None),('field_rifle','rifle'),('squad_lmg','lmg'),('marksman_svd','svd'),('verba_launcher','verba'),('verba_missile',None),('pillager_reference',None)]:
  m=Model(name);m.kind=kind
  if name.startswith('soldier') or name=='pillager_reference':soldier(m,name=='pillager_reference')
  else:m.group('root')
  if name.startswith('soldier_') and kind:articulate(m)
  if kind=='verba':verba.launcher(m)
  elif kind:weapon(m,kind)
  if name=='verba_missile':verba.missile(m)
  if name.startswith('soldier_') and kind:scale_held(m);rest_pose(m);animate(m)
  d=m.data();write(OUT/(name+'.bbmodel'),d);m.atlas.im.save(OUT/(name+'.png'));export_glb(m)
  if name in ['field_rifle','squad_lmg','marksman_svd','verba_launcher']:export_item(m)
  runtime_ids=export_sam(m) if name!='pillager_reference' else []
  write(OUT/(name+'.uv.json'),m.atlas.tiles)
  models.append({'id':name,'weapon_kind':kind,'held_scale':SCALES[kind] if m.clips else 1,'cuboids':sum(e['type']=='cube' for e in m.elements),'mesh_parts':sum(e['type']=='mesh' for e in m.elements),'triangles':sum(len(ps)-2 for e in m.elements for ps,uv in element_faces(e)),'bones':list(m.groups),'clips':list(clips_for(kind)) if m.clips else [],'bbmodel':name+'.bbmodel','glb':name+'.glb','texture':name+'.png','sam_model_ids':runtime_ids})
 contract={'version':3,'units_per_block':16,'coordinates':{'up':'+Y','forward':'-Z','origin':'feet center'},'vanilla_parts':{'head':[0,24,0],'body':[0,24,0],'right_arm':[-5,22,0],'left_arm':[5,22,0],'right_leg':[-2,12,0],'left_leg':[2,12,0],'nose':[0,26,0],'hat':[0,24,0]},'java_modelpart_conversion':{'point':'(x, 24-y, z) for root pivots; (dx,-dy,dz) for child offsets','rotation':'R_java = S * R_art * S; S=diag(1,-1,1); use matrices or quaternions, not guessed Euler signs','cube':'from=(x0,24-y1,z0), size=(x1-x0,y1-y0,z1-z0) before subtracting part pivot','texture':'per-face UV in BB; cannot replace with texOffs without repacking atlas','weapon':'preview weapon track is a root child; when attaching to hand compute inverse(handWorld)*weaponWorld; do not apply both transforms'},'hands_local':{'right':HANDS[0].tolist(),'left':HANDS[1].tolist()},'weapon_anchors':{'trigger_grip':[0,0,0],'support_grip':[0,.5,-3.5],'rifle_muzzle':[0,1.5,-14.28],'lmg_muzzle':[0,1.6,-21.025],'svd_muzzle':[0,1.48,-23.08],'magazine_grab':[0,-1.7,-1.9]},'animation_seconds':LENGTHS,'reload_markers':{'reach_magazine':.55,'start_removal':.6,'magazine_out':1.15,'start_insertion':1.85,'magazine_seated':2.5,'ready':3.2},'boundaries':['art only; not registered entities','No projectile, ammunition, AI, damage, sound or inventory logic','Item display transforms require Minecraft validation']}
 contract['weapon_identity']={'field_rifle':'AK-47','squad_lmg':'PKM','marksman_svd':'SVD'}
 contract['item_renderer']={'type':'custom BEWLR using SamModels','implemented':False,'warning':'builtin/entity item JSON is only an integration declaration; register a custom item renderer before use or it will be invisible','geometry':'mixed BB cube + mesh; SamNode triangle faces repeat their last vertex to form a zero-area fourth corner'}
 contract['reload_presentation']='Stylized reusable magazine/PKM ammunition-box motion only. No cover/belt/loading procedure or gameplay event simulation.'
 contract['sniper_pose']='Articulated elbow/torso stance with stock near shoulder. Third-person visual pose; first-person eye alignment is not tested.'
 contract['hands_local']={'right_forearm':[0,-5,0],'left_forearm':[0,-5,0]}
 contract['articulated_rig']={'torso_pivot':[0,14,0],'right_forearm_pivot':[-6,18,0],'left_forearm_pivot':[6,18,0],'arm_mesh_split_y':18,'key_fps':120,'notes':'Vanilla shoulder pivots and original sleeve pixels retained. Upper/lower arm joints replace the rigid arm track in armed variants only.'}
 contract['weapon_anchors']['right_palm_by_kind_unscaled']=RIGHT_GRIP
 contract['weapon_anchors']['lmg_carry_support_unscaled']=LMG_CARRY_SUPPORT
 contract['weapon_anchors']['lmg_support_transition']='Carry below front receiver; standing aim uses upper handle; hand takes a lateral arc while raising. See baked tracks.'
 contract['held_scales']=SCALES;contract['weapon_anchors']['support_by_kind_unscaled']=SUPPORT
 contract['weapon_anchors'].pop('support_grip',None)
 contract['weapon_identity']['verba_launcher']='Verba-inspired shoulder launcher'
 contract['verba']={'models':['verba_launcher','verba_missile','soldier_verba'],'clips':clips_for('verba'),'shoulder_pad_anchor_unscaled':[0,.35,6.5],'missile_pose':'exterior fins extended; static art only','firing_or_guidance_implemented':False}

 write(OUT/'rig_contract.json',contract);write(OUT/'manifest.json',{'models':models,'geometry_basis':'Vanilla Illager proportions, original equipment and weapons','texture_provenance':'Vanilla 1.20.1 pillager face/nose pixels preserved; original uniform, helmet, backpack and weapons. pillager_reference uses vanilla texture for comparison.','game_integrated':False,'baseline':'integrate-20261014@0ed15eb6'})
 print('Built',', '.join(x['id'] for x in models))
if __name__=='__main__':main()
