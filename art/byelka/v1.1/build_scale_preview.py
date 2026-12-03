"""Preview-only Minecraft block; never added to the exported radar model."""
from pathlib import Path
from zipfile import ZipFile
from io import BytesIO
import json,base64,hashlib,math,ast,argparse,os
import numpy as np
from PIL import Image,ImageDraw,ImageFont
from preview_fonts import preview_font

P=Path(__file__).resolve().parent
parser=argparse.ArgumentParser(description='Add a preview-only vanilla Minecraft grass block.')
parser.add_argument('--minecraft-jar',default=os.environ.get('MINECRAFT_CLIENT_JAR'))
args=parser.parse_args()
if not args.minecraft_jar:parser.error('Supply --minecraft-jar or MINECRAFT_CLIENT_JAR')
source=Path(args.minecraft_jar)
protected=['N036-Byelka.bbmodel','N036-Byelka.glb','byelka-atlas.png','model-data.json']
before={n:hashlib.sha256((P/n).read_bytes()).hexdigest() for n in protected}
D=json.loads((P/'model-data.json').read_text());tex=Image.open(P/'byelka-atlas.png').convert('RGBA')
dimensions=np.ptp(np.array([p for m in D['meshes'] for p in m['v']]),axis=0)/16
dimension_label=f'宽 {dimensions[0]:.2f} × 高 {dimensions[1]:.2f} × 长 {dimensions[2]:.2f} 格'
with ZipFile(source) as z:
 def read(name):return Image.open(BytesIO(z.read('assets/minecraft/textures/block/'+name+'.png'))).convert('RGBA')
 top=read('grass_block_top');side=read('grass_block_side');overlay=read('grass_block_side_overlay');bottom=read('dirt')
 # A fixed grass tint for this scale reference; shape/texels come from the local client.
 def tint(im):
  a=np.asarray(im).copy();a[:,:,:3]=(a[:,:,:3].astype(float)*np.array([145,189,89])/255).astype(np.uint8);return Image.fromarray(a)
 top=tint(top);side=Image.alpha_composite(side,tint(overlay))
for x,t in [(0,side),(16,top),(32,bottom)]:tex.paste(t,(x,224))
tile=Image.new('RGBA',(16,16),(218,225,214,255));td=ImageDraw.Draw(tile);td.line([(0,15),(0,0),(15,0)],fill=(202,214,198,255));tex.paste(tile,(48,224))
tex.save(P/'scale-preview-atlas.png');encoded='data:image/png;base64,'+base64.b64encode((P/'scale-preview-atlas.png').read_bytes()).decode()

floor=min(v[1] for m in D['meshes'] for v in m['v'])
lo=[18,floor,-8];hi=[34,floor+16,8];x,y,z=lo;X,Y,Z=hi
vs=[[x,y,z],[X,y,z],[X,Y,z],[x,Y,z],[x,y,Z],[X,y,Z],[X,Y,Z],[x,Y,Z]]
faceix=[[1,0,3,2],[4,5,6,7],[0,4,7,3],[5,1,2,6],[3,7,6,2],[0,1,5,4]]
fs=[]
for i,ix in enumerate(faceix):
 u=16 if i==4 else 32 if i==5 else 0
 # Side faces start at their lower corners, texture starts with grass at the top.
 uv=[[u,240],[u+16,240],[u+16,224],[u,224]]
 fs.append({'v':ix,'uv':uv})
reference=[{'n':'Minecraft_1_block_reference','g':'reference','v':vs,'f':fs}]
for x in range(-16,48,16):
 for z in range(-16,32,16):
  reference.append({'n':f'ground_{x}_{z}','g':'ground','v':[[x,floor-.01,z],[x,floor-.01,z+16],[x+16,floor-.01,z+16],[x+16,floor-.01,z]],'f':[{'v':[0,1,2,3],'uv':[[48,224],[48,240],[64,240],[64,224]]}]})
D['reference']=reference;D['atlas']=encoded
(P/'scale-scene.json').write_text(json.dumps(D,separators=(',',':')),encoding='utf-8')

html=(P/'viewer-template.html').read_text(encoding='utf-8')
def replace(a,b):
 global html
 assert a in html,a[:120]
 html=html.replace(a,b)
replace('<title>N036-Byelka · 模型预览</title>','<title>N036-Byelka · MC 方块尺度参照</title>')
replace('id="scale">显示 1 格尺度参照','id="scale" checked>显示原版草方块与格线')
replace('let az=2.40,el=.31','let az=2.65,el=.34')
replace('drag=null,scale=false','drag=null,scale=true')
replace('w/(scale?85:36),h/27','w/(scale?68:36),h/(scale?38:27)')
replace('function pr(x,y,z){y-=8;z-=0;','function pr(x,y,z){x-=scale?10:0;y-=scale?9.5:8;z-=0;')
replace('for(const mesh of D.meshes){','for(const mesh of (scale?[...D.reference,...D.meshes]:D.meshes)){')
old=next(line for line in html.splitlines() if line.startswith('if(scale){cx.save();'))
replace(old,"if(scale){cx.save();const p=pr(26,21,0);cx.fillStyle='#466247';cx.font=`${13*ratio}px sans-serif`;cx.textAlign='center';cx.fillText('原版草方块 · 1 × 1 × 1 格',p[0],p[1]);cx.restore()}")
replace("['iso',2.40,.31]","['iso',2.65,.34]")
replace('Byelka 机鼻 AESA 外观；按游戏美术简化。<br>长 1.50 格，宽高约 1 格。',f'草方块：1 × 1 × 1 格。<br>雷达：{dimension_label}。<br>二者底面齐平；地面每格为 1 格。')
replace('V1.1 · 长 1.50 格 / 宽高约 1 格','V1.1 · 原版草方块尺度参照 / 雷达长 1.50 格')
html=html.replace('__MODEL_DATA__',json.dumps(D,separators=(',',':')))
(P/'N036-Byelka方块尺度参照.html').write_text(html,encoding='utf-8')

# Reuse the approved rasterizer's function only, with preview camera framing.
# This is a model render, not a browser or OS automation fallback.
src=(P/'render_model.py').read_text(encoding='utf-8');tree=ast.parse(src)
fun=next(n for n in tree.body if isinstance(n,ast.FunctionDef) and n.name=='render')
code=ast.get_source_segment(src,fun)
code=code.replace('w/36,h/27','w/68,h/38').replace('np.array([0,8,0])','np.array([10,9.5,0])')
context={'D':{'meshes':reference+D['meshes']},'T':np.asarray(tex.convert('RGB')),'np':np,'math':math,'Image':Image}
exec(compile(code,'scale-rasterizer','exec'),context)
font=preview_font(27);small=preview_font(22)
for name,a,e in [('scale-reference',2.65,.34),('scale-reference-front',math.pi,0),('scale-reference-top',math.pi,1.56)]:
 im=context['render'](a,e,w=1500,h=1000);dr=ImageDraw.Draw(im)
 dr.text((38,28),'N036-Byelka × MC 原版草方块',font=font,fill=(52,75,58))
 dr.text((38,932),f'草方块 1 × 1 × 1 格     雷达 {dimension_label}',font=small,fill=(62,82,67))
 dr.text((38,962),'同一比例 · 底面齐平 · 实际模型离线渲染，非游戏截图',font=small,fill=(100,118,101))
 im.save(P/(name+'.png'))

assert np.allclose(np.array(vs).max(axis=0)-np.array(vs).min(axis=0),[16,16,16])
assert lo[1]==min(v[1] for m in D['meshes'] for v in m['v'])
assert before=={n:hashlib.sha256((P/n).read_bytes()).hexdigest() for n in protected}
(P/'scale-preview-validation.json').write_text(json.dumps({'cube_model_units':[16,16,16],'model_units_per_block':16,'shared_floor_y':floor,'model_assets_unchanged_sha256':before,'texture_source':'Local Minecraft client: grass_block_top, grass_block_side, grass_block_side_overlay, dirt','scope':'Preview-only; reference cube and floor are not in BBMODEL or GLB','browser_interaction':'Not run: local file navigation previously blocked'},ensure_ascii=False,indent=2),encoding='utf-8')
print('Created three scale renders and standalone interactive preview; 16-unit cube, aligned floor, original model hashes unchanged.')
