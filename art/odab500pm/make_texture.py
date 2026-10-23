"""Original exterior paint/fabric atlas; no reference image pixels used."""
from pathlib import Path
from PIL import Image,ImageDraw,ImageFont
import random
P=Path(__file__).resolve().parent;r=random.Random(500)
im=Image.new('RGBA',(512,512));d=ImageDraw.Draw(im)
colors=[(163,171,169),(112,123,122),(49,57,57),(183,188,180),(137,143,130),(110,117,100),(199,194,166),(110,53,44)]
for k,c in enumerate(colors):
 x=k%4*128;y=k//4*128
 for v in range(128):
  for u in range(128):
   n=r.choice([-2,-1,0,0,1,2]);n+=1 if k in [4,5,6] and (u%4==0 or v%4==0) else 0
   d.point((x+u,y+v),fill=tuple(max(0,min(255,z+n)) for z in c)+(255,))
font=ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf',33)
small=ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf',17)
d.rectangle((0,300,511,427),fill=colors[0]+(255,));d.text((23,320),'ОДАБ-500ПМ',font=font,fill=(48,56,55));d.text((25,370),'АВИАЦИОННАЯ БОМБА',font=small,fill=(70,77,74))
im.save(P/'odab_atlas.png')
