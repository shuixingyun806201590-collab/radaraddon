"""Low-contrast game-art surfaces: painted olive, soot, ash and exposed metal."""
from PIL import Image,ImageDraw
from pathlib import Path
import random,math
P=Path(__file__).resolve().parent
palette=[(64,73,57),(21,25,27),(57,63,64),(104,112,110),(66,48,38),(14,18,20),(112,101,78),(40,47,47),(49,61,46),(31,37,36),(109,112,101),(48,57,56),(73,84,62),(18,23,25),(79,88,87),(83,87,75)]
r=random.Random(31021);im=Image.new('RGBA',(256,256));d=ImageDraw.Draw(im)
for i,c in enumerate(palette):
 x=i%4*64;y=i//4*64
 for yy in range(64):
  for xx in range(64):
   shade=2*math.sin(xx*.19)+math.sin(yy*.23)+r.choice([-1,0,0,0,1]);d.point((x+xx,y+yy),fill=tuple(max(0,min(255,round(v+shade))) for v in c)+(255,))
 # Sparse small chips, no tiled high-contrast camouflage/noise.
 for j in range(18 if i not in [1,5,13] else 7):
  xx=x+r.randrange(3,60);yy=y+r.randrange(3,60);delta=r.choice([-5,4,6]);col=tuple(max(0,min(255,v+delta)) for v in c)+(255,)
  d.line((xx,yy,min(xx+3,x+63),yy),fill=col,width=1)
im.save(P/'wreck_atlas.png')
