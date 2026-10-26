"""Original boarding-ladder geometry and directional pixel materials, 16 px/block."""
from pathlib import Path
import math, json, copy
import numpy as np
from PIL import Image, ImageDraw
from exporter import export


ROOT=Path(__file__).resolve().parent
PALETTES={
 'green':['#586958','#35473e','#83917a','#a7af92'],
 'gray':['#778789','#4b5c61','#a0b1b0','#869695'],
 'dark':['#292f32','#1d2529','#414e51','#333e42'],
 'yellow':['#ab8d4d','#79613b','#cfb77a','#b89c5f'],
 'metal':['#66797d','#3e535b','#a0b2b3','#7e9598'],
 'olive':['#7b8070','#696f60','#929786','#818777'],
 'blue':['#487b91','#416d81','#6792a3','#58869a'],
 'pale':['#a2a69d','#898e85','#b4b8af','#a9ada3'],
}

class Builder:
 def __init__(self,name,label):
  self.name=name;self.label=label;self.parts=[];self.image=Image.new('RGBA',(512,512),(0,0,0,0));self.draw=ImageDraw.Draw(self.image)
  self.x=2;self.y=2;self.row=0;self.regions={}
 def tile(self,style,w,h):
  w=max(2,int(math.ceil(w*16)));h=max(2,int(math.ceil(h*16)));key=(style,w,h)
  if key in self.regions:return self.regions[key]
  if self.x+w+2>512:self.x=2;self.y+=self.row+3;self.row=0
  assert self.y+h+2<512
  x,y=self.x,self.y;self.x+=w+3;self.row=max(h,self.row)
  material=style.split(':')[0];c=PALETTES[material]
  patch=Image.new('RGBA',(w,h),c[0]);d=ImageDraw.Draw(patch)
  if ':panel' in style:
   # Quiet inset centre; four roles, not six bright outlined faces on every rod.
   if min(w,h)>=5:
    d.rectangle((0,0,w-1,h-1),outline=c[1])
    d.line((1,1,w-2,1),fill=c[2]);d.line((1,1,1,h-2),fill=c[2])
    d.line((1,h-2,w-2,h-2),fill=c[1])
    if min(w,h)>=8:
     for px,py in [(2,2),(w-3,h-3)]:d.point((px,py),fill=c[3])
   else:
    d.line((0,h-1,w-1,h-1),fill=c[1])
  if ':rail' in style:
   # A long strip receives one restrained edge; the cap stays plain.
   if max(w,h)>=6 and min(w,h)>=4:
    edge='#6e806c' if material=='green' else c[3]
    if h>w:d.line((w-1,1,w-1,h-2),fill=edge)
    else:d.line((1,0,w-2,0),fill=edge)
  if ':tread' in style:
   # Thin steel perimeter around a dark, directional non-slip insert.
   d.rectangle((0,0,w-1,h-1),fill='#56676b')
   if min(w,h)>=4:
    d.rectangle((1,1,w-2,h-2),fill='#303c40')
    for yy in range(2,h-1,3):d.line((2,yy,w-3,yy),fill='#435256')
    d.line((1,0,w-2,0),fill='#859795')
  if ':badge' in style and w>=8 and h>=4:
   d.rectangle((1,1,w-2,h-2),fill=c[1])
   d.line((2,1,4,1),fill='#b59b60')
   if w>=12:d.line((w-5,h-2,w-3,h-2),fill=c[2])
  if ':tire' in style:
   d.rectangle((0,0,w-1,h-1),outline=c[1])
   for xx in range(1,w,3):d.line((xx,0,xx,min(1,h-1)),fill=c[2])
  if ':body' in style:
   for xx in [2,w-3]:
    d.line((xx,1,xx,h-2),fill=c[1]);d.point((min(xx+1,w-1),1),fill=c[3])
   # Deliberately placed paint chips, not uniform procedural noise.
   if w>22 and h>4:
    d.rectangle((w//3,1,w//3+2,1),fill=c[3]);d.rectangle((w-10,h-2,w-8,h-2),fill=c[2])
  if ':label' in style:
   glyphs={'F':['111','100','110','100','100'],'A':['010','101','111','101','101'],'B':['110','101','110','101','110'],'M':['101','111','111','101','101'],'O':['111','101','101','101','111'],'3':['110','001','010','001','110'],'9':['111','101','111','001','111'],'0':['111','101','101','101','111'],'-':['000','000','111','000','000']}
   glyphs.update({'G':['111','100','101','101','111'],'U':['101','101','101','101','111'],'5':['111','100','110','001','110'],'7':['111','001','010','010','010']})
   text='GBU-57' if self.name=='gbu57' else ('3000' if self.name=='fab3000' else '9000')
   xx=max(3,(w-len(text)*4)//2);yy=max(0,(h-5)//2)
   for char in text:
    for j,line in enumerate(glyphs[char]):
     for i,v in enumerate(line):
      if v=='1' and xx+i<w-2 and yy+j<h:d.point((xx+i,yy+j),fill='#d0cfad')
    xx+=4
  self.image.paste(patch,(x,y));self.image.paste(patch.resize((w+2,h+2),Image.Resampling.NEAREST),(x-1,y-1));self.image.paste(patch,(x,y))
  self.regions[key]=(x,y,w,h);return x,y,w,h
 def face(self,points,style='green',group='body',normals=None):
  v=np.array(points,float);normal=np.cross(v[1]-v[0],v[2]-v[0]);assert np.linalg.norm(normal)>1e-10
  # Local planar axes, true physical pixel density rather than global palette projection.
  axis=v[1]-v[0];axis/=np.linalg.norm(axis);normal/=np.linalg.norm(normal);up=np.cross(normal,axis)
  uv=np.stack(((v-v[0])@axis,(v-v[0])@up),axis=1);lo=uv.min(0);span=uv.max(0)-lo
  x,y,w,h=self.tile(style,*span);uv=(uv-lo)/np.maximum(span,1e-10)
  uv[:,1]=1-uv[:,1]
  if ':label' in style and normal[2]<0:uv[:,0]=1-uv[:,0]
  uv=uv*[w,h]+[x,y]
  f=np.array([[0,i,i+1] for i in range(1,len(v)-1)])
  vertex_normals=np.array(normals,float) if normals is not None else np.repeat(normal[None,:],len(v),axis=0)
  vertex_normals/=np.linalg.norm(vertex_normals,axis=1)[:,None]
  self.parts.append(dict(group=group,tile=0,vertices=v,faces=f,uv=uv[f],normals=vertex_normals,original=1))
 def box(self,c,s,style='green',group='body'):
  v=np.array([[-1,-1,-1],[1,-1,-1],[1,1,-1],[-1,1,-1],[-1,-1,1],[1,-1,1],[1,1,1],[-1,1,1]])*np.array(s)/2+c
  for i,f in enumerate([[0,3,2,1],[4,5,6,7],[0,1,5,4],[3,7,6,2],[0,4,7,3],[1,2,6,5]]):
   st=style
   if ':tread' in style and i!=3:st='gray:rail'
   self.face(v[f],st,group)
