from pathlib import Path
import sys,json,math
import numpy as np
from PIL import Image
ROOT=Path(__file__).resolve().parents[2]
sys.path.insert(0,str(ROOT/'art/cbc_light_lance_20261106'))
import build_lance as b
s=b.s;p=b.parts
OUT=ROOT/'docs/ai/assets/jet_engine_20261122';OUT.mkdir(parents=True,exist_ok=True)
original_paint=b.paint
def engine_paint(style,w,h,palette):
 if style=='intake_clean':
  from PIL import ImageDraw
  im=Image.new('RGBA',(w,h),'#8997a1');dr=ImageDraw.Draw(im)
  # Quiet panel fill, authored one-pixel trim matching the adjacent casing.
  dr.line((0,0,w-1,0),fill='#a9b6bf')
  dr.line((0,0,0,h-1),fill='#99a8b2')
  dr.line((0,h-1,w-1,h-1),fill='#6c7d88')
  dr.line((w-1,0,w-1,h-1),fill='#74848e')
  return im
 if style not in ('duct','blade'):return original_paint(style,w,h,palette)
 from PIL import ImageDraw
 im=Image.new('RGBA',(w,h),'#34434c' if style=='duct' else '#71848c');dr=ImageDraw.Draw(im)
 dr.line((0,0,w-1,0),fill='#8598a0' if style=='blade' else '#52636b')
 dr.line((0,h-1,w-1,h-1),fill='#202e37')
 if style=='blade' and w>3:dr.line((1,1,1,h-2),fill='#b1bfc2')
 if style=='duct' and h>5:dr.line((0,h-3,w-1,h-3),fill='#26343c')
 return im
s.paint=engine_paint
m=s.Model();m.atlas=b.Atlas();g=m.group('engine_housing')
def ring(name,z0,z1,r0,r1,inner0,inner1,style):
 for k in range(8):
  a=math.pi/8+k*math.pi/4;c=a+math.pi/4
  verts=[]
  for z,r,ri in [(z0,r0,inner0),(z1,r1,inner1)]:
   for rad,ang in [(r,a),(r,c),(ri,c),(ri,a)]:verts.append((rad*math.cos(ang),rad*math.sin(ang),z))
  e=p.mesh(m,name+str(k),verts,[[0,3,2,1],[4,5,6,7],[0,1,5,4],[1,2,6,5],[2,3,7,6],[3,0,4,7]],g,style)
  if style=='intake_clean':
   for f in e['faces'].values():
    keys=f['vertices'];pts=np.array([e['vertices'][key] for key in keys])
    w=max(2,round(np.linalg.norm(pts[1]-pts[0])));h=max(2,round(np.linalg.norm(pts[2]-pts[1])))
    u,v,U,V=m.atlas.tile('intake_clean',w,h)
    f['uv']={key:uv for key,uv in zip(keys,[[u,v],[U,v],[U,V],[u,V]])}
  if name.startswith(('intake','compressor')):
   f=e['faces']['4'];u,v,U,V=m.atlas.tile('duct',12,max(2,round((z1-z0)*16)))
   f['uv']={key:uv for key,uv in zip(f['vertices'],[[u,v],[U,v],[U,V],[u,V]])}
ring('intake_lip_',-1.85,-1.65,.84,.86,.69,.69,'intake_clean')
ring('inner_lip_bevel_',-1.85,-1.74,.69,.69,.64,.66,'intake_clean')
ring('intake_duct_',-1.65,-1.12,.86,.80,.69,.63,'armor')
ring('compressor_casing_',-1.12,.40,.80,.74,.63,.58,'armor')
ring('rear_casing_',.40,1.13,.74,.65,.58,.49,'iron')
ring('nozzle_root_',1.13,1.28,.67,.67,.49,.49,'steel')
ring('exhaust_petals_',1.28,1.85,.67,.51,.49,.40,'dark')
ring('nozzle_edge_',1.80,1.88,.52,.51,.40,.40,'steel')
for z in [-1.10,.35]:ring('seam_'+str(z),z,z+.08,.82 if z<0 else .76,.82 if z<0 else .76,.77 if z<0 else .70,.77 if z<0 else .70,'iron')
rot=m.group('compressor_rotor',g,origin=(0,0,-1.18))
p.octagon(m,'hub_base',(0,0,-1.25),.20,.16,'z',rot,'iron')
p.octagon(m,'hub_nose',(0,0,-1.40),.13,.16,'z',rot,'steel')
p.octagon(m,'hub_tip',(0,0,-1.50),.075,.06,'z',rot,'iron')
for i in range(12):
 a=math.radians(i*30)
 polygon=[(.16,-.05),(.31,-.08),(.57,.04),(.59,.13),(.43,.11),(.19,.035)]
 polygon=[(x*math.cos(a)-y*math.sin(a),x*math.sin(a)+y*math.cos(a)) for x,y in polygon]
 p.prism(m,'swept_blade_'+str(i),polygon,[-1.29,-1.23],2,rot,'blade')
ring('rotor_surround_',-1.33,-1.17,.65,.65,.60,.60,'iron')
p.octagon(m,'rear_dark_core',(0,0,.98),.47,.06,'z',g,'dark')
p.octagon(m,'exhaust_center',(0,0,1.06),.18,.18,'z',g,'iron')
for i,z in enumerate([-.85,.65]):
 m.box('mount_saddle_'+str(i),(-.33,.65,z-.23),(.33,.84,z+.23),g,'iron')
 m.box('mount_neck_'+str(i),(-.20,.82,z-.17),(.20,1.03,z+.17),g,'iron')
 m.box('mount_flange_'+str(i),(-.43,1.00,z-.26),(.43,1.12,z+.26),g,'armor')
for side in [-1,1]:
 x=side*.73
 m.box('service_cover_'+str(side),(x-.065,-.22,-.72),(x+.065,.22,.14),g,'frame')
 m.box('cooling_slot_'+str(side),(x-.07,-.13,.45),(x+.07,.13,.88),g,'vent')
m.box('underbody_conduit',(-.13,-.79,-.85),(.13,-.68,.65),g,'dark')
d=m.data('jet_engine');s.rig.clip(d,'rotor_idle',2,{'compressor_rotor':{'rotation':[(0,[0,0,0]),(2,[0,0,360])]}})['loop']='loop'
b.OUT=OUT;b.save(m,d,'jet_engine');b.obj(d,'jet_engine')
views=[([1,.65,-1.2],'喷气引擎 · 进气侧'),([-1,.45,1.3],'喷气引擎 · 尾喷口'),([1,.001,0],'侧视图'),([0,.001,-1],'进气口正视图')]
sheet=Image.new('RGB',(1440,1040))
for i,(v,title) in enumerate(views):
 im=b.prior.caption(s.render(d,m.atlas.image,v,(1000,650)),title,'MC 棱面 / 像素材质 / 双安装座 / 独立叶轮')
 if i==0:im.save(OUT/'preview.png')
 sheet.paste(im.resize((720,520)),((i%2)*720,(i//2)*520))
sheet.save(OUT/'multiview.png')
clip=d['animations'][0];frames=[s.render(d,m.atlas.image,[.45,.3,-1.5],(640,480),clip,i/12) for i in range(24)]
frames[0].save(OUT/'rotor.gif',save_all=True,append_images=frames[1:],duration=83,loop=0)
pts=np.concatenate([e['_points'] for e in s.scene(d)])/16
assert all(np.isfinite(e['_points']).all() for e in s.scene(d))
assert all(np.allclose(a['_points'],c['_points']) for a,c in zip(s.scene(d,clip,0),s.scene(d,clip,2)))
(OUT/'validation.json').write_text(json.dumps({'elements':len(d['elements']),'size_blocks':(pts.max(0)-pts.min(0)).tolist(),'rotor_loop_endpoints':True,'GUI_and_game':'NOT_RUN'},indent=2))
print(OUT)
