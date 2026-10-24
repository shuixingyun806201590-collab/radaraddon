"""Original pixel atlas. Reference photographs are not texture inputs."""
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont
import random
P=Path(__file__).resolve().parent
im=Image.new('RGBA',(512,512),(39,47,45,255));d=ImageDraw.Draw(im);r=random.Random(251023)
palette=[(103,117,105),(51,62,61),(29,36,37),(14,19,21),(132,140,134),(75,86,78),(151,148,119),(186,188,168),
         (78,93,84),(49,56,54),(116,124,113),(62,70,65),(122,133,119),(33,41,41),(98,107,98),(173,178,164)]
for i,c in enumerate(palette):
 x=i%8*64;y=i//8*64
 for v in range(64):
  for u in range(64):
   n=r.choice([-2,-1,0,0,0,1,2]);d.point((x+u,y+v),fill=tuple(max(0,min(255,a+n)) for a in c)+(255,))
 for j in range(14):
  u=x+r.randrange(5,58);v=y+r.randrange(5,58);d.line((u,v,u+r.randrange(1,4),v),fill=tuple(min(255,a+7) for a in c)+(255,))
# External square-grid casing appearance, baked color only.
d.rectangle((0,160,511,287),fill=(24,31,33,255))
for y in range(160,288,8):
 for x in range(0,512,8):
  q=r.choice([-2,0,1,2]);d.rectangle((x+1,y+1,x+6,y+6),fill=(52+q,63+q,64+q,255));d.line((x+1,y+1,x+6,y+1),fill=(68,78,78,255));d.line((x+1,y+1,x+1,y+5),fill=(61,72,72,255));d.line((x+2,y+6,x+6,y+6),fill=(34,43,45,255))
font=ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf',19)
small=ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf',10)
d.rectangle((0,320,255,383),fill=palette[0]+(255,));d.text((9,325),'С-25-О',font=font,fill=(215,214,190,255));d.text((10,352),'RADARADDON  /  025',font=small,fill=(196,198,177,255))
d.rectangle((256,320,511,383),fill=palette[8]+(255,));d.text((265,325),'О-25',font=font,fill=(212,213,191,255));d.text((266,352),'LAUNCH TUBE  /  01',font=small,fill=(187,194,177,255))
im.save(P/'s25o_atlas.png')
