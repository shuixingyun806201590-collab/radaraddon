from PIL import Image, ImageDraw
from pathlib import Path
import random
P=Path(__file__).resolve().parent
palette=[(67,73,52),(34,33,29),(100,99,90),(117,119,112),(90,52,32),(19,23,22),(141,105,67),(72,76,70),(52,59,45),(46,41,34),(140,135,117),(62,69,65),(78,86,62),(26,29,27),(89,91,85),(126,119,99)]
r=random.Random(651021);im=Image.new('RGBA',(256,256));d=ImageDraw.Draw(im)
for i,c in enumerate(palette):
 x=i%4*64;y=i//4*64;d.rectangle((x,y,x+63,y+63),fill=c+(255,))
 for j in range(270):
  xx=x+r.randrange(64);yy=y+r.randrange(64);delta=r.choice([-15,-9,-4,3,8,13]);co=tuple(max(0,min(255,a+delta)) for a in c)
  d.rectangle((xx,yy,min(x+63,xx+r.randrange(1,5)),min(y+63,yy+r.randrange(1,4))),fill=co+(255,))
 for j in range(6):
  xx=x+r.randrange(48);yy=y+r.randrange(50);d.line((xx,yy,xx+r.randrange(6,15),yy+r.randrange(-2,4)),fill=tuple(max(0,a-22) for a in c)+(255,),width=1)
im.save(P/'wreck_atlas.png')
