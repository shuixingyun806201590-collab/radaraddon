"""Geometry-only render of the production cubes exported by test_fleet_stages.py."""
import json,math
from pathlib import Path
from PIL import Image,ImageDraw
ROOT=Path(__file__).resolve().parents[2]
boxes=json.loads((ROOT/'build/oniks-head-geometry.json').read_text())
im=Image.new('RGB',(1200,660),'#111920');draw=ImageDraw.Draw(im)
facesidx=[[0,1,3,2],[4,6,7,5],[0,4,5,1],[2,3,7,6],[0,2,6,4],[1,5,7,3]]
for centre,yaw in [(300,.6),(900,2.2)]:
 faces=[]
 for x,y,z,w,h,d,u,v,a in boxes:
  pts=[]
  for i in range(2):
   for j in range(2):
    for k in range(2):
     px=x+i*w;pz=z+k*d;py=-(y+j*h)
     angle=yaw+a;cx=px*math.cos(angle)+pz*math.sin(angle);cz=-px*math.sin(angle)+pz*math.cos(angle)
     pts.append((cx,-py*math.cos(.55)+cz*math.sin(.55),cz*math.cos(.55)+py*math.sin(.55)))
  for n,f in enumerate(facesidx):
   p=[pts[i] for i in f];light=.75+n*.04;rgb=[52,58,60] if u==129 else [182,198,195];color=tuple(min(255,int(i*light)) for i in rgb)
   faces.append((sum(q[2] for q in p)/4,[(centre+q[0]*48,350+q[1]*48) for q in p],color))
 for _,polygon,color in sorted(faces,key=lambda x:x[0]):draw.polygon(polygon,fill=color,outline='#55676b')
draw.text((35,25),'P-800 launch head / detachable shell and four side ports / geometry preview',fill='#e3ebf0')
im.save(ROOT/'build/oniks-launch-head-preview.png')
