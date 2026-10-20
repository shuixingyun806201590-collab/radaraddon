from PIL import Image, ImageDraw, ImageFont
import random
from pathlib import Path
P=Path(__file__).resolve().parent
im=Image.new('RGBA',(256,256),(222,226,222,255));d=ImageDraw.Draw(im)
palette=[(228,231,228),(241,242,237),(48,57,63),(23,30,35),(124,138,141),(193,201,200),(204,171,70),(139,63,49)]
r=random.Random(32)
for i,col in enumerate(palette):
 x=(i%4)*64;y=(i//4)*64;d.rectangle((x,y,x+63,y+63),fill=col+(255,))
 for j in range(75):
  a=x+r.randrange(64);b=y+r.randrange(64);v=r.choice([-4,-2,2,3]);c=tuple(max(0,min(255,k+v)) for k in col)
  d.rectangle((a,b,a+1,b+1),fill=c+(255,))
d.rectangle((0,128,255,255),fill=(228,231,228,255))
f=ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSansCondensed.ttf',14)
d.text((5,133),'KH-32',font=f,fill=(48,57,63,255))
f2=ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSansCondensed.ttf',8)
d.text((5,155),'RADARADDON  /  ART 02',font=f2,fill=(65,76,79,255))
for y in [180,198,218]:
 d.rectangle((8,y,28,y+2),fill=(65,76,79));d.rectangle((8,y+5,20,y+6),fill=(65,76,79))
d.line((92,182,92,198),fill=(48,57,63),width=2)
for i in range(3):d.line((82+i*3,198+i*4,102-i*3,198+i*4),fill=(48,57,63),width=2)
im.save(P/'kh32_atlas.png')
