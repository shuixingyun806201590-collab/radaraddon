"""Original per-face pixel painting: one model unit maps to one texel.
Design language follows the local Bread asset study, not copied textures.
"""
import math
import numpy as np
from PIL import Image, ImageDraw
from geometry import parts, box

COLORS=['#596247','#414c36','#26322b','#737d5d','#536058','#99a797',
        '#c2c7ac','#aa9f72','#697550','#b7a44e','#303c35','#7e8b7e',
        '#89936f','#c0c6b4','#db8035','#ffe1a0']

class PixelAtlas:
 def __init__(self):
  self.image=Image.new('RGBA',(128,128),(0,0,0,0));self.regions={}
  self.used=np.zeros((128,128),dtype=bool);self.used[:4,:]=True;self.swatches={}
  d=ImageDraw.Draw(self.image)
  for i,c in enumerate(COLORS):
   d.rectangle((i*3,0,i*3+2,2),fill=c);self.swatches[i]=[i*3+1.5,1.5]

 def region(self,style,w,h):
  w=max(1,int(round(w)));h=max(1,int(round(h)));key=(style,w,h)
  if key in self.regions:return self.regions[key]
  slot=None
  for yy in range(5,128-h):
   for xx in range(1,128-w):
    if not self.used[yy-1:yy+h+1,xx-1:xx+w+1].any():slot=(xx,yy);break
   if slot:break
  assert slot is not None, f'Pixel atlas is full: {style} {w}x{h}'
  x,y=slot;self.used[y-1:y+h+1,x-1:x+w+1]=True
  patch=Image.new('RGBA',(w,h),COLORS[0]);d=ImageDraw.Draw(patch)
  def rect(a,c):d.rectangle(a,fill=COLORS[c])
  def pix(x,y,c):
   if 0<=x<w and 0<=y<h:d.point((x,y),fill=COLORS[c])
  def frame(base=0):
   rect((0,0,w-1,h-1),base)
   if w>=3 and h>=3:
    d.line([(0,h-1),(0,0),(w-1,0)],fill=COLORS[3]);d.line([(w-1,1),(w-1,h-1),(1,h-1)],fill=COLORS[1])
  if style=='side':
   frame();d.line([(1,1),(w-2,1)],fill=COLORS[11]);d.line([(1,h-2),(w-2,h-2)],fill=COLORS[2])
   for xx in (1,w-2):
    d.line([(xx,2),(xx,h-3)],fill=COLORS[4]);pix(xx,2,5);pix(xx,h-3,11)
   for xx in (7,w-8):
    if xx<w-3:d.line([(xx,3),(xx,h-3)],fill=COLORS[1]);pix(xx+1,3,3)
   if w>=20:
    rect((10,3,w-11,h-3),1);d.line([(10,3),(w-11,3)],fill=COLORS[3])
    rect((12,4,15,4),6);rect((12,5,14,5),4)
    for xx,yy in ((3,5),(4,6),(w-5,4),(w-4,4)):pix(xx,yy,3)
  elif style in ('front','rear'):
   frame()
   for xx in (2,w-3):
    rect((xx,0,xx+1,3),4);pix(xx,1,5);pix(xx+1,3,2)
   if style=='front' and w>=12 and h>=8:
    rect((4,4,w-5,h-3),1);d.line([(4,4),(w-5,4)],fill=COLORS[3]);rect((5,5,w-6,5),9);pix(5,6,1)
   elif style=='front':
    pix(w//2,h-3,9);pix(w//2,h-2,1)
   elif w>=9:
    for yy in (4,6):d.line([(4,yy),(w-5,yy)],fill=COLORS[2])
   pix(1,h-2,5);pix(w-2,h-2,11)
  elif style=='lid':
   frame()
   for xx in (1,w-2):d.line([(xx,1),(xx,h-2)],fill=COLORS[4])
   for xx in (2,w-3):d.line([(xx,3),(xx,h-4)],fill=COLORS[1])
   for yy in (2,h-3):d.line([(2,yy),(w-3,yy)],fill=COLORS[11])
   rect((4,10,w-5,21),1);rect((5,11,w-6,20),0)
   d.line([(5,11),(w-6,11)],fill=COLORS[3]);d.line([(5,20),(w-6,20)],fill=COLORS[2])
   rect((6,15,w-7,16),4);pix(6,15,11)
   for xx,yy in ((3,3),(w-4,3),(3,h-4),(w-4,h-4)):pix(xx,yy,5)
   d.line([(6,6),(8,4),(10,6)],fill=COLORS[9]);pix(8,7,9)
   for xx in (3,w-5):rect((xx,h-3,xx+1,h-1),4)
  elif style=='lip':
   frame();d.line([(0,h-1),(w-1,h-1)],fill=COLORS[2])
   for xx in (2,w-3):pix(xx,1,11)
  elif style=='inner':
   rect((0,0,w-1,h-1),1)
   if w>3 and h>3:
    d.line([(0,h-1),(0,0),(w-1,0)],fill=COLORS[2]);d.line([(w-1,1),(w-1,h-1)],fill=COLORS[0])
  elif style=='floor':
   rect((0,0,w-1,h-1),2)
   for xx in range(1,w,4):d.line([(xx,1),(xx,h-2)],fill=COLORS[1])
  elif style in ('steel','base','rail'):
   rect((0,0,w-1,h-1),4)
   d.line([(0,0),(w-1,0)],fill=COLORS[11]);d.line([(0,h-1),(w-1,h-1)],fill=COLORS[2])
   if style=='base' and w>7:
    for xx in (2,w-3):pix(xx,0,5)
  elif style=='tube':
   rect((0,0,w-1,h-1),0)
   d.line([(0,0),(0,h-1)],fill=COLORS[3]);d.line([(w-1,0),(w-1,h-1)],fill=COLORS[1])
   for yy in (1,h-2):d.line([(0,yy),(w-1,yy)],fill=COLORS[4])
  elif style=='round':
   rect((0,0,w-1,h-1),8)
   if w>2:d.line([(0,0),(0,h-1)],fill=COLORS[12])
  elif style=='controls':
   frame(1)
   if w>8 and h>5:
    rect((2,2,w-3,4),2);pix(3,3,9);pix(5,3,12);pix(7,3,12)
    for xx in (2,w-4):rect((xx,h-3,xx+1,h-2),4)
  elif style=='cable':
   rect((0,0,w-1,h-1),7)
   for yy in range(2,h,5):d.line([(0,yy),(w-1,yy)],fill=COLORS[1])
  elif style=='line_band':
   rect((0,0,w-1,h-1),7);d.line([(0,h//2),(w-1,h//2)],fill=COLORS[1])
  elif style=='rocket':
   rect((0,0,w-1,h-1),8)
   for xx in (1,w//2):d.line([(xx,0),(xx,h-1)],fill=COLORS[3])
   for yy in (4,h-5):d.line([(0,yy),(w-1,yy)],fill=COLORS[9])
   d.line([(0,h-2),(w-1,h-2)],fill=COLORS[4])
  else:frame()
  self.image.paste(patch,(x,y))
  self.image.paste(patch.crop((0,0,w,1)),(x,y-1));self.image.paste(patch.crop((0,h-1,w,h)),(x,y+h))
  self.image.paste(patch.crop((0,0,1,h)),(x-1,y));self.image.paste(patch.crop((w-1,0,w,h)),(x+w,y))
  self.regions[key]=(x,y,w,h);return self.regions[key]

 def finish(self,geometry):
  for p in geometry:
   if 'uv' not in p:p['uv']=np.tile(self.swatches[p['tile']],(len(p['faces']),3,1))
  return self.image

atlas=PixelAtlas()

def cube(group,lo,hi,styles='steel',tile=0):
 """MC model-unit cube with per-face UV; no group-bounds texture stretching."""
 lo=np.array(lo,float);hi=np.array(hi,float);box(group,tile,(lo+hi)/32,(hi-lo)/16)
 p=parts[-1];v=p['vertices']*16;uv=np.zeros((12,3,2))
 faces=[('north',0,(0,1),True),('south',2,(0,1),False),('down',4,(0,2),False),('up',6,(0,2),False),('west',8,(2,1),False),('east',10,(2,1),True)]
 for name,idx,(ax,ay),flip in faces:
  style=styles.get(name,styles.get('all','steel'))if isinstance(styles,dict)else styles
  w,h=hi[ax]-lo[ax],hi[ay]-lo[ay];x,y,tw,th=atlas.region(style,w,h)
  q=v[p['faces'][idx:idx+2]];u=(q[:,:,ax]-lo[ax])/max(w,1e-9);vv=(q[:,:,ay]-lo[ay])/max(h,1e-9)
  if flip:u=1-u
  if ay==1:vv=1-vv
  uv[idx:idx+2,:,0]=x+u*tw;uv[idx:idx+2,:,1]=y+vv*th
 p['uv']=uv

def rocket_uv(p):
 v=p['vertices'];f=p['faces'];x,y,w,h=atlas.region('rocket',8,24)
 uv=np.zeros((len(f),3,2));low=v[:,2].min();extent=np.ptp(v[:,2]);cy=(v[:,1].min()+v[:,1].max())/2
 for i,face in enumerate(f):
  q=v[face];angles=np.mod(np.arctan2(q[:,1]-cy,q[:,0]),2*math.pi)/(2*math.pi)
  if np.ptp(angles)>.5:angles=np.where(angles<.5,angles+1,angles)
  uv[i,:,0]=x+np.minimum(angles,1)*w;uv[i,:,1]=y+(q[:,2]-low)/extent*h
 p['uv']=uv

def line_uv(p,index):
 # Segment length changes in the animation; avoid squeezing 16 rows into each
 # short segment. Most segments stay plain; a sparse broad band marks the line.
 uv=np.tile(atlas.swatches[7],(len(p['faces']),3,1))
 if index%3==0:
  x,y,w,h=atlas.region('line_band',1,4)
  for i,face in enumerate(p['faces']):
   q=p['vertices'][face]
   if np.ptp(q[:,1])>.1:
    uv[i,:,0]=x+.5;uv[i,:,1]=y+(q[:,1]+.5)*h
 p['uv']=uv
