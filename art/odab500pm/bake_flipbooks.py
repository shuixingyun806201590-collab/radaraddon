"""Bake shader volumes and make portable atlases + Minecraft-format vertical strips."""
from pathlib import Path
from PIL import Image,ImageDraw
from playwright.sync_api import sync_playwright
import json,base64,io,math
P=Path(__file__).resolve().parent;D=P/'textures';D.mkdir(exist_ok=True);metadata={}
with sync_playwright() as p:
 b=p.chromium.launch(executable_path='/usr/bin/chromium',headless=True,args=['--no-sandbox','--use-gl=angle','--use-angle=swiftshader','--enable-unsafe-swiftshader'])
 page=b.new_page(viewport={'width':640,'height':480});page.goto('http://localhost:8791/preview.html?record');page.wait_for_function('window.odabReady===true',timeout=60000)
 page.evaluate("async()=>{const {createBaker}=await import('./bake_flipbooks.js');window.baker=await createBaker(window.odab.resources,window.reviewConfig(),192)}")
 for name in ['mist','fire','smoke']:
  frames=[]
  for k in range(32):
   data=page.evaluate('([n,u])=>window.baker.frame(n,u)',[name,k/31]);frames.append(Image.open(io.BytesIO(base64.b64decode(data.split(',')[1]))).convert('RGBA'))
  atlas=Image.new('RGBA',(192*8,192*4));strip=Image.new('RGBA',(192,192*32))
  for k,f in enumerate(frames):atlas.paste(f,((k%8)*192,(k//8)*192));strip.paste(f,(0,k*192))
  atlas.save(D/(name+'_atlas.png'));strip.save(D/(name+'_vertical.png'))
  (D/(name+'_vertical.png.mcmeta')).write_text(json.dumps({'animation':{'width':192,'height':192,'frametime':2,'interpolate':True}}))
  metadata[name]={'atlas':name+'_atlas.png','vertical':name+'_vertical.png','columns':8,'rows':4,'frames':32,'frame_size':192,'order':'left to right, then top to bottom','rgba':'straight alpha','blend':'alpha; fire may optionally use additive emission','loop':False,'frame_time':'normalized age from preset; mcmeta is only a preview cadence'}
  print('BAKED',name,flush=True)
 page.evaluate('window.baker.dispose()');b.close()
# Repack the original mod 12-frame dust strip; V4 shockwave is a refraction shader, never an old ring sprite.
name='dust';count=24;n=128;atlas=Image.new('RGBA',(n*6,n*4));strip=Image.new('RGBA',(n,n*count));source=Image.open(P/'mod_resources/dust.png').convert('RGBA')
for k in range(count):
 u=k/(count-1);frame=min(11,int(u*11));im=source.crop((0,frame*16,16,(frame+1)*16)).resize((n,n),Image.Resampling.NEAREST);im.putalpha(im.getchannel('A').point(lambda a:round(a*math.sin(math.pi*u)**.7)));atlas.paste(im,((k%6)*n,(k//6)*n));strip.paste(im,(0,k*n))
atlas.save(D/'dust_atlas.png');strip.save(D/'dust_vertical.png');(D/'dust_vertical.png.mcmeta').write_text(json.dumps({'animation':{'width':128,'height':128,'frametime':1,'interpolate':True}}))
metadata['dust']={'atlas':'dust_atlas.png','vertical':'dust_vertical.png','columns':6,'rows':4,'frames':24,'frame_size':128,'rgba':'straight alpha','loop':False,'source':'original mod dust; repack and fade only'}
metadata['shockwave']={'renderer':'../fx/shockwave_v4.js','type':'scene-color refraction, NOT a sprite atlas','source':'current project ConventionalShockwaveMesh and shockwave_refraction.fsh','old_ring_texture_used':False}
# Normal/flow texture for a renderer that supports scene-color refraction.
im=Image.new('RGBA',(128,128));pix=im.load()
for y in range(128):
 for x in range(128):
  u=x/128*2*math.pi;v=y/128*2*math.pi;dx=.45*math.sin(u*4+v*3)+.2*math.sin(u*9-v*5);dy=.45*math.cos(v*5+u*3)+.2*math.sin(v*9-u*7);pix[x,y]=(round(127.5+dx*127.5),round(127.5+dy*127.5),240,255)
im.save(D/'heat_flow.png');metadata['heat_flow']={'file':'heat_flow.png','encoding':'RG signed XY displacement (0.5 neutral), repeat UV; requires independent scene color copy'}
(D/'flipbooks.json').write_text(json.dumps(metadata,indent=2));print('FLIPBOOKS_DONE',flush=True)
