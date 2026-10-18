"""Offline CPU raster of production mesh output; not a Minecraft screenshot."""
from pathlib import Path
import json,numpy as np
from PIL import Image, ImageDraw, ImageFont
ROOT=Path(__file__).resolve().parents[2]; DATA=ROOT/'build/far-trail-test/meshes'
DEST=ROOT/'docs/ai/assets/far_trail';DEST.mkdir(parents=True,exist_ok=True)
texture=np.asarray(Image.open(ROOT/'src/main/resources/assets/radaraddon/textures/particle/newsmoke_4_28.png').convert('RGBA'),dtype=float)/255
W,H=720,280
fontpath='C:/Windows/Fonts/msyh.ttc'
font=ImageFont.truetype(fontpath,19);small=ImageFont.truetype(fontpath,15);title=ImageFont.truetype(fontpath,27)
def render(path):
 v=np.asarray(json.loads(path.read_text()),dtype=float).reshape(-1,3,9)
 bg=np.zeros((H,W,3),dtype=float);t=np.linspace(0,1,H)[:,None,None];bg[:]=np.array([.31,.42,.55])*(1-t)+np.array([.56,.65,.72])*t
 for tri in v:
  if np.min(tri[:,2])<=0:continue
  p=np.stack((W/2+tri[:,0]/tri[:,2]*490,H/2-tri[:,1]/tri[:,2]*400),axis=1)
  x0=max(0,int(np.floor(p[:,0].min())));x1=min(W,int(np.ceil(p[:,0].max()))+1)
  y0=max(0,int(np.floor(p[:,1].min())));y1=min(H,int(np.ceil(p[:,1].max()))+1)
  if x1<=x0 or y1<=y0:continue
  den=(p[1,1]-p[2,1])*(p[0,0]-p[2,0])+(p[2,0]-p[1,0])*(p[0,1]-p[2,1])
  if abs(den)<1e-9:continue
  yy,xx=np.mgrid[y0:y1,x0:x1];xx=xx+.5;yy=yy+.5
  a=((p[1,1]-p[2,1])*(xx-p[2,0])+(p[2,0]-p[1,0])*(yy-p[2,1]))/den
  b=((p[2,1]-p[0,1])*(xx-p[2,0])+(p[0,0]-p[2,0])*(yy-p[2,1]))/den;c=1-a-b
  mask=(a>=0)&(b>=0)&(c>=0)
  weights=np.stack([a,b,c],axis=-1);color=weights@tri[:,3:7]
  if tri[0,7]>=0:
   uv=weights@tri[:,7:9];tx=np.minimum(31,np.maximum(0,(uv[:,:,0]*32).astype(int)));ty=np.minimum(31,np.maximum(0,(uv[:,:,1]*32).astype(int)))
   color*=texture[ty,tx]
  alpha=np.clip(color[:,:,3]*mask,0,1)[:,:,None]
  region=bg[y0:y1,x0:x1];region[:]=region*(1-alpha)+color[:,:,:3]*alpha
 return Image.fromarray(np.uint8(np.clip(bg,0,1)*255))
canvas=Image.new('RGB',(W*2+48,H*3+210),'#151e29');d=ImageDraw.Draw(canvas)
d.text((24,15),'2000m 远距尾烟 · 外观对照',font=title,fill='white')
d.text((24,58),'左：原版纯色烟带 / 右：共享接缝 + 纹理烟团；离线生产网格预览，非游戏截图',font=small,fill='#b4c4d6')
for row,distance in enumerate([150,750,1750]):
 y=100+row*(H+26)
 for col,name in enumerate(['old','new']):canvas.paste(render(DATA/f'{name}-{distance}.json'),(16+col*(W+16),y))
 d.text((24,y+7),f'原版 · {distance} 格',font=font,fill='white');d.text((W+40,y+7),f'本次细化 · {distance} 格',font=font,fill='white')
d.text((24,canvas.height-27),'同一曲线路径与镜头；60秒保留 / 10秒淡出；亮度、地形遮挡与光影以实机为准',font=small,fill='#b4c4d6')
canvas.save(DEST/'comparison.png');print(DEST/'comparison.png')
