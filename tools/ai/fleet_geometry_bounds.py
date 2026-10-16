"""Read exported Java cuboids and report their transformed bounds (no game launch)."""
from pathlib import Path
import re, math, json

ROOT=Path(__file__).resolve().parents[2]
MODELS=ROOT/'src/main/java/com/yourname/radaraddon/fleet/client/model'

def rotate(p,r):
 x,y,z=p
 for axis in (0,1,2):
  c,s=math.cos(r[axis]),math.sin(r[axis])
  if axis==0:y,z=y*c-z*s,y*s+z*c
  elif axis==1:x,z=x*c+z*s,-x*s+z*c
  else:x,y=x*c-y*s,x*s+y*c
 return x,y,z

def geometry(name):
 text=(MODELS/(name+'.java')).read_text(encoding='utf8')
 scale=re.search(r'pose.scale\(([-\d.]+)F',text)
 scale=float(scale[1]) if scale else 1
 nodes={};boxes=[]
 for stmt in text.split(';'):
  m=re.search(r'(?:PartDefinition\s+(\w+)=)?(\w+)\.addOrReplaceChild\("([^"]+)"',stmt)
  if not m:continue
  var,parent,label=m.groups();var=var or f'{parent}/{label}'
  pose=re.search(r'PartPose.offsetAndRotation\(([^)]+)\)',stmt)
  vals=[float(v.strip().rstrip('Ff')) for v in pose[1].split(',')] if pose else [0]*6
  nodes[var]=(parent,vals,label)
  for box in re.finditer(r'\.addBox\(([^)]+)',stmt):
   nums=box[1].split(',')[:6]
   try:coords=[float(v.strip().rstrip('Ff')) for v in nums]
   except ValueError:continue
   vertices=[]
   for a,b,c in ((0,0,0),(1,0,0),(1,1,0),(0,1,0),(0,0,1),(1,0,1),(1,1,1),(0,1,1)):
    p=tuple(coords[i]+coords[i+3]*v for i,v in enumerate((a,b,c)));key=var
    while key in nodes:
     key,t,_=nodes[key];p=rotate(p,t[3:]);p=tuple(p[i]+t[i] for i in range(3))
    vertices.append(tuple(v*scale/16 for v in p))
   boxes.append((label,vertices))
 return boxes

def bounds(boxes):
 pts=[p for _,ps in boxes for p in ps]
 return [[round(fn(p[i] for p in pts),6) for i in range(3)] for fn in (min,max)]

if __name__=='__main__':
 names=['ModelMk41Eight','Model3S14Closed','ModelP800TwinLauncher','ModelSpikeNlosTwinRack','ModelP15LauncherClosed',
        'ModelKh31p','ModelKh58','ModelLd10','ModelAim54c','ModelAim260a','ModelR37m','ModelKh38mt','ModelRgm84Harpoon']
 print(json.dumps({n:bounds(geometry(n)) for n in names},indent=2))
