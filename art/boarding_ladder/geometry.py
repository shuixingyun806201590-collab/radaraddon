"""Original bomb exterior props in metres, with the existing mod rack imported unchanged."""
from pathlib import Path
import math, json, copy
import numpy as np
from PIL import Image, ImageDraw
from exporter import export


ROOT=Path(__file__).resolve().parent
PALETTES={
 'green':['#576347','#394531','#73805b','#626f50'],
 'gray':['#858b80','#515d56','#b0b6a5','#939c8b'],
 'dark':['#3d443d','#303831','#515a4f','#464e43'],
 'yellow':['#b99e4e','#a08a45','#cbb66a','#baa557'],
 'metal':['#5b645e','#48534d','#79847b','#667269'],
 'olive':['#7b8070','#696f60','#929786','#818777'],
 'blue':['#487b91','#416d81','#6792a3','#58869a'],
 'pale':['#a2a69d','#898e85','#b4b8af','#a9ada3'],
}

class Builder:
 def __init__(self,name,label):
  self.name=name;self.label=label;self.parts=[];self.image=Image.new('RGBA',(512,512),(0,0,0,0));self.draw=ImageDraw.Draw(self.image)
  self.x=2;self.y=2;self.row=0;self.regions={}
 def tile(self,style,w,h):
  density=32 if style.split(':')[-1] in ('upright','grip','inset') else 16
  w=max(2,int(math.ceil(w*density)));h=max(2,int(math.ceil(h*density)));key=(style,w,h)
  if key in self.regions:return self.regions[key]
  if self.x+w+2>512:self.x=2;self.y+=self.row+3;self.row=0
  assert self.y+h+2<512
  x,y=self.x,self.y;self.x+=w+3;self.row=max(h,self.row)
  material=style.split(':')[0];c=PALETTES[material]
  patch=Image.new('RGBA',(w,h),c[0]);d=ImageDraw.Draw(patch)
  if ':upright' in style or ':grip' in style:
   # Four pixels across the rail: enough room for paint, edge and recess.
   # This replaces the old two-pixel panel outline that swallowed the base colour.
   if h>=w:
    d.line((0,0,0,h-1),fill=c[2]);d.line((w-1,0,w-1,h-1),fill=c[1])
    if h>8:
     d.line((1,1,w-2,1),fill=c[3]);d.line((1,h-3,w-2,h-3),fill=c[1])
   else:
    d.line((0,0,w-1,0),fill=c[2]);d.line((0,h-1,w-1,h-1),fill=c[1])
    if w>8:
     d.line((1,1,1,h-2),fill=c[3]);d.line((w-3,1,w-3,h-2),fill=c[1])
   if ':grip' in style and w>=16 and h>=4:
    d.line((w//3,1,w//3+2,1),fill='#d1bd7d')
  if ':inset' in style:
   if min(w,h)>=6:
    d.rectangle((0,0,w-1,h-1),fill=c[1])
    d.rectangle((1,1,w-2,h-2),fill=c[0])
    d.line((1,1,w-2,1),fill=c[2]);d.line((1,1,1,h-2),fill=c[3])
    d.rectangle((3,3,w-4,h-4),fill='#4b583e')
    for px,py in [(2,2),(w-3,h-3)]:d.point((px,py),fill='#a0a382')
  if ':panel' in style:
   d.rectangle((0,0,w-1,h-1),outline=c[1])
   if w>3 and h>3:
    d.line((1,1,w-2,1),fill=c[2]);d.line((1,1,1,h-2),fill=c[3])
   if w>8 and h>5:
    for px in [2,w-3]:
     for py in [2,h-3]:d.point((px,py),fill='#a1a38b')
  if ':tread' in style:
   d.rectangle((0,0,w-1,h-1),outline=c[1])
   for yy in range(2,h-1,3):
    for xx in range(2,w-1,4):d.line((xx,yy,min(w-2,xx+1),yy),fill=c[2])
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
  for f in [[0,3,2,1],[4,5,6,7],[0,1,5,4],[3,7,6,2],[0,4,7,3],[1,2,6,5]]:self.face(v[f],style,group)
