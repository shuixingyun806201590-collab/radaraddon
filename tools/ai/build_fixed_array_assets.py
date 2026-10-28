"""Original cuboid radar art and game meshes from one editable scene. Exterior references only."""
from pathlib import Path
import sys, math, json, copy, hashlib, zipfile, subprocess
import numpy as np
from PIL import Image, ImageDraw
sys.path.insert(0,str(Path(__file__).resolve().parent/'pbk_support'))
import build_s400_assets as common
import zfight_lib  # ZF-1：模型写出前错开同平面、同朝向、露在外面的重叠面（tools/ai/zfight_lib.py）
import build_oniks_launch_animations as anim

ROOT=Path(__file__).resolve().parents[2]
OUT=ROOT/'docs/ai/assets/fixed_array'
RES=ROOT/'src/main/resources/assets/radaraddon'
COLORS={'face':'#c1c1ad','face_edge':'#b3b4a2','naval':'#75858a','rim':'#52696f','metal':'#a2afb0',
 'dark':'#28322d','green':'#505c4c','panel':'#596450','frame':'#354235','rubber':'#262b25',
 'array':'#777f79','antenna':'#7d8473','ink':'#46503e','label':'#ccc7a7','red':'#8e4b37','yellow':'#b6a374'}

def dump(p,d):
 if isinstance(d,dict) and ('elements' in d or 'minecraft:geometry' in d):zfight_lib.fix_data(d)
 p.parent.mkdir(parents=True,exist_ok=True);p.write_text(json.dumps(d,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')

class Model(common.Model):
 def __init__(self,key):
  super().__init__(key);self.im=Image.new('RGBA',(512,512));dr=ImageDraw.Draw(self.im);self.tiles={}
  for i,(k,c) in enumerate(COLORS.items()):
   x=i%8*64;y=i//8*128;rgb=tuple(bytes.fromhex(c[1:]));dr.rectangle((x,y,x+63,y+127),fill=rgb+(255,))
   dr.line((x+2,y+2,x+2,y+125),fill=tuple(min(255,v+6) for v in rgb)+(255,))
   if k=='array':
    for yy in range(y+3,y+125,4):
     for xx in range(x+3,x+61,4):dr.rectangle((xx,yy,xx+1,yy+1),fill='#545f55')
   self.tiles[k]=[x+1,y+1,x+62,y+126]
  dr.rectangle((0,256,255,511),fill=COLORS['array'])
  for v in range(258,511,3):
   dr.line((1,v,254,v),fill='#647068');dr.line((v-256,257,v-256,510),fill='#647068')
  self.tiles['array']=[1,257,254,510]

def tile(m,kind,parent=None,offset=(0,0,0),roll=0):
 x,y,z=offset;g=m.group(kind+str(offset)+str(roll),parent,offset,(0,0,roll))
 def box(n,lo,hi,mat,rot=(0,0,0),origin=(0,0,0)):
  m.box(g+n,tuple(np.array(lo)+offset),tuple(np.array(hi)+offset),mat,g,rot,tuple(np.array(origin)+offset))
 if kind=='naval_corner':
  box('lower',(-.5,-.5,-.055),(.5,0,.055),'face')
  for j in range(16):
   lo=j/32;hi=(j+1)/32
   box('step'+str(j),(-.5,lo,-.055),(.5-hi,hi,.055),'face')
  box('diagonal',(-.11,.22,-.071),(.61,.28,.07),'rim',(0,0,-45),(.25,.25,0))
  box('top',(-.5,.45,-.071),(0,.5,.07),'rim')
  box('right',(.45,-.5,-.071),(.5,0,.07),'rim')
  for v in [.08,.26,.43]:box('bolt'+str(v),(.5-v-.015,v-.015,-.081),(.5-v+.015,v+.015,-.071),'metal')
 else:
  box('back',(-.5,-.5,-.035),(.5,.5,.075),'naval')
  box('face',(-.5,-.5,-.055),(.5,.5,-.035),'face')
  # Hairline tile joints; perimeter frame is a separate shape.
  box('joint_h',(-.5,-.5,-.056),(.5,-.496,-.055),'face_edge')
  box('joint_v',(-.5,-.5,-.056),(-.496,.5,-.055),'face_edge')
  if kind=='naval_edge':
   box('rim',(-.5,.43,-.072),(.5,.5,.09),'rim')
   box('lip',(-.5,.475,-.082),(.5,.5,.10),'naval')
   for j in range(4):
    u=-.39+j*.26;box('bolt'+str(j),(u-.014,.451,-.082),(u+.014,.479,-.072),'metal')
 if kind=='naval_core':
  box('tr_box',(-.3,-.3,.075),(.3,.3,.27),'naval')
  for i in range(5):box('cooling'+str(i),(-.24,-.23+i*.10,.27),(.24,-.20+i*.10,.30),'rim')
  box('connector',(-.09,-.38,.1),(.09,-.3,.21),'dark')
  box('label',(.1,-.24,.302),(.24,-.17,.305),'label')
 return g

def patriot(m):
 from radar_patriot_geometry import build
 return build(m)

def save(m,d):
 folder=OUT/m.key;folder.mkdir(parents=True,exist_ok=True)
 dump(folder/(m.key+'.bbmodel'),d);m.im.save(folder/(m.key+'.png'));common.export_obj(d,{},folder/(m.key+'.obj'))

def export_game(d,key,scale=1):
 elements=[]
 for b in common.visible_scene(d,{},0):
  pts=b['_points']/scale;center=pts.mean(0);found=False
  for axis in range(3):
   for angle in [0,-45,-22.5,22.5,45]:
    local=(pts-center)@anim.rot([angle if i==axis else 0 for i in range(3)])+center
    if all(np.count_nonzero(abs(e)>1e-6)==1 for e in [local[1]-local[0],local[3]-local[0],local[4]-local[0]]):found=True;break
   if found:break
  assert found,('unsupported baked rotation',key,b['name'])
  lo=local.min(0)+8;hi=local.max(0)+8
  assert lo.min()>=-16.001 and hi.max()<=32.001,(key,b['name'],lo,hi)
  e={'from':lo.round(6).tolist(),'to':hi.round(6).tolist(),'faces':{f:{'uv':[v/32 for v in uv],'texture':'#0'} for f,uv in b['faces'].items()}}
  if angle:e['rotation']={'angle':angle,'axis':'xyz'[axis],'origin':(center+8).round(6).tolist()}
  elements.append(e)
 dump(RES/'models/custom/fixed_array'/f'{key}.json',{'ambientocclusion':False,'textures':{'0':'radaraddon:fixed_array/atlas','particle':'radaraddon:fixed_array/atlas'},'elements':elements})

def part(d,name,origin):
 n=copy.deepcopy(next(g for g in anim.groups(d['outliner']) if g['name']==name));ids=set()
 if name in ('turntable','carriage'):n['children']=[v for v in n['children'] if isinstance(v,str)]
 def visit(g):
  for ch in g['children']:
   if isinstance(ch,str):ids.add(ch)
   else:visit(ch)
 visit(n);r=copy.deepcopy(d);r['outliner']=[copy.deepcopy(n)];r['outliner'][0]['rotation']=[0,0,0];r['elements']=[e for e in r['elements'] if e['uuid'] in ids];r['animations']=[]
 for e in r['elements']:
  for k in ['from','to','origin']:e[k]=(np.array(e[k])-np.array(origin)*16).tolist()
 for g in anim.groups(r['outliner']):g['origin']=(np.array(g['origin'])-np.array(origin)*16).tolist()
 return r

def resources():
 names={'naval_panel':'舰载相控阵 · 面板','naval_edge':'舰载相控阵 · 直边','naval_corner':'舰载相控阵 · 切角','naval_core':'舰载相控阵 · 雷达核心','patriot_radar':'爱国者 AN/MPQ-65 雷达'}
 for key in names:
  parent='patriot_base' if key=='patriot_radar' else key
  dump(RES/'blockstates'/f'{key}.json',{'variants':{'':{'model':'radaraddon:block/'+key}}})
  dump(RES/'models/block'/f'{key}.json',{'parent':'radaraddon:custom/fixed_array/'+parent})
  dump(RES/'models/item'/f'{key}.json',{'parent':'radaraddon:custom/fixed_array/'+('patriot_inventory' if key=='patriot_radar' else key),'display':{'gui':{'rotation':[20,140,0],'scale':[.7,.7,.7]},'thirdperson_righthand':{'scale':[.45,.45,.45]}}})
  data=ROOT/'src/main/resources/data/radaraddon'
  dump(data/'loot_tables/blocks'/f'{key}.json',{'type':'minecraft:block','pools':[{'rolls':1,'entries':[{'type':'minecraft:item','name':'radaraddon:'+key}],'conditions':[{'condition':'minecraft:survives_explosion'}]}]})
  pattern={'naval_panel':['II','II'],'naval_edge':['III'],'naval_corner':['II','I '],
   'naval_core':['III','ICI','III'],'patriot_radar':['III','ICI','IRI']}[key]
  ingredients={'I':{'item':'minecraft:iron_ingot'}}
  if key in ('naval_core','patriot_radar'):ingredients['C']={'item':'radaraddon:aesa_array'}
  if key=='patriot_radar':ingredients['R']={'item':'minecraft:redstone_block'}
  dump(data/'recipes'/f'{key}.json',{'type':'minecraft:crafting_shaped','pattern':pattern,'key':ingredients,'result':{'item':'radaraddon:'+key,'count':1 if key in ('naval_core','patriot_radar') else 4}})
 zh={'title':'阵面设置','yaw':'安装方位 °','pitch':'安装倾角 °','roll':'面内旋转 °','x':'左右微移','y':'上下微移','z':'前后微移','width':'面板宽度','height':'面板高度','head_yaw':'阵面转向 °','head_pitch':'阵面俯仰 °',
  'copy':'复制数值','paste':'粘贴数值','reset':'重置','deployed':'已展开','folded':'已收拢','enabled':'已启用','disabled':'已关闭',
  'copied':'已复制；可粘贴到其他组件。','invalid':'数值无效，请检查角度和尺寸。','limits':'角度 ±180° · 微移 ±2 格 · 宽高 0.25–2',
  'bind_hint':'核心：在机载雷达控制台的 ANT 中绑定。','edit_hint':'空手右键设置角度、微移与尺寸。','core_hint':'雷达核心：接入现有控制台的搜索与锁定。',
  'tile_hint':'相邻放置自动对齐；潜行放置不继承。','stagger':'请将下一排支撑方块前后错开一格；潜行可独立放置。'}
 en={'title':'Array settings','yaw':'Mount yaw','pitch':'Mount tilt','roll':'Roll (deg)','x':'Offset X','y':'Offset Y','z':'Offset Z','width':'Width','height':'Height','head_yaw':'Head yaw','head_pitch':'Head tilt',
  'copy':'Copy','paste':'Paste','reset':'Reset','deployed':'Deployed','folded':'Folded','enabled':'Enabled','disabled':'Disabled','copied':'Copied. Paste on another tile.',
  'invalid':'Invalid angle, offset or size.','limits':'Angles +/-180; offsets +/-2; size 0.25-2',
  'bind_hint':'Bind core in airborne radar console ANT.', 'edit_hint':'Empty-hand use: angles, offset and size.',
  'core_hint':'Antenna for existing radar search and lock.', 'tile_hint':'Adjacent placement snaps; sneak skips snap.', 'stagger':'Stagger the backing row by one block; sneak to place independently.'}
 for lang,text in [('zh_cn',zh),('en_us',en)]:
  p=RES/'lang'/f'{lang}.json';d=json.loads(p.read_text());d.update({'array.radaraddon.'+k:v for k,v in text.items()})
  d.update({'block.radaraddon.'+k:v if lang=='zh_cn' else k.replace('_',' ').title() for k,v in names.items()});dump(p,d)

def main():
 OUT.mkdir(parents=True,exist_ok=True);models={}
 for key in ['naval_panel','naval_edge','naval_corner','naval_core']:
  m=Model(key);tile(m,key);d=m.data();save(m,d);export_game(d,key);models[key]=d
 m=Model('patriot_radar');patriot(m);d=m.data()
 # Animation rotation is relative to the 15-degree rest pose; clip handles BB4 sign conversion.
 anim.clip(d,'deploy',2,{'face':{'rotation':[(0,[75,0,0]),(.8,[0,0,0]),(2,[0,0,0])]},'carriage':{'position':[(0,[0,44.8,0]),(.8,[0,44.8,0]),(2,[0,0,0])]},'legs':{'position':[(0,[0,10.4,0]),(2,[0,0,0])]}})
 anim.clip(d,'stow',2,{'face':{'rotation':[(0,[0,0,0]),(1.2,[0,0,0]),(2,[75,0,0])]},'carriage':{'position':[(0,[0,0,0]),(1.2,[0,44.8,0]),(2,[0,44.8,0])]},'legs':{'position':[(0,[0,0,0]),(2,[0,10.4,0])]}})
 anim.clip(d,'aim',4,{'turntable':{'rotation':[(0,[0,-20,0]),(2,[0,20,0]),(4,[0,-20,0])]},'face':{'rotation':[(0,[0,0,0]),(2,[-15,0,0]),(4,[0,0,0])]}})
 save(m,d);models['patriot_radar']=d
 common.draw_scene(d,{},0,(1400,1050),view=(1.35,.85,-1.7)).save(OUT/'patriot_detail.png')
 for name,origin in [('base',(0,0,0)),('face',(0,1.15,-2.5)),('turntable',(0,1.15,-2.5)),('carriage',(0,1.15,-2.5)),('legs',(0,0,0))]:export_game(part(d,name,origin),'patriot_'+name,4)
 # Inventory is baked folded at exact 90 degrees, using only Minecraft-supported rotations.
 inv=copy.deepcopy(d)
 for g in anim.groups(inv['outliner']):
  if g['name']=='face':g['rotation']=[90,0,0]
 carriage=next(g for g in anim.groups(inv['outliner']) if g['name']=='carriage');ids=set()
 for g in anim.groups([carriage]):
  g['origin'][1]+=44.8;ids.update(ch for ch in g['children'] if isinstance(ch,str))
 for e in inv['elements']:
  if e['uuid'] in ids:
   for k in ['from','to','origin']:e[k][1]+=44.8
 export_game(inv,'patriot_inventory',4)
 (RES/'textures/fixed_array').mkdir(parents=True,exist_ok=True);m.im.save(RES/'textures/fixed_array/atlas.png');resources()
 sheet=Image.new('RGB',(1500,950),'#121c25');draw=ImageDraw.Draw(sheet)
 sheet.paste(common.draw_scene(d,{},0,(1000,700),view=(1.35,.65,-1.7)),(0,50))
 draw.text((35,18),'PATRIOT  /  AN/MPQ-65',font=common.font(28),fill='#d8e0d3')
 for i,key in enumerate(['naval_panel','naval_edge','naval_corner','naval_core']):
  sheet.paste(common.draw_scene(models[key],{},0,(240,230),view=(.8,.4,-1.8)),(1000+(i%2)*245,120+(i//2)*280))
  draw.text((1010+(i%2)*245,100+(i//2)*280),['面板','直边','切角','雷达核心'][i],font=common.font(19),fill='#c5d2d0')
 draw.text((35,780),'独立组件 · 任意拼装轮廓 · 三轴角度 · 微移对齐',font=common.font(27),fill='#aabdc1')
 draw.text((35,828),'部署动画为离线模型预览；游戏与 VS 联机效果待实测',font=common.font(21),fill='#8fa5ae');sheet.save(OUT/'overview.png')
 # Continuous octagonal six-by-six face, with variations in artistic layout and angle.
 example=Model('naval_array_example');root=example.group('array',rotation=(15,0,0))
 for row in range(6):
  for col in range(6):
   x=col-2.5;y=row-2.5;kind='naval_panel';roll=0
   if col in (0,5) and row in (0,5):kind='naval_corner';roll={(5,5):0,(0,5):90,(0,0):180,(5,0):270}[col,row]
   elif row==5:kind='naval_edge'
   elif col==0:kind='naval_edge';roll=90
   elif row==0:kind='naval_edge';roll=180
   elif col==5:kind='naval_edge';roll=270
   elif col==2 and row==2:kind='naval_core'
   tile(example,kind,root,(x,y,0),roll)
 ed=example.data();save(example,ed);models['naval_array_example']=ed
 common.draw_scene(ed,{},0,(1100,900),view=(.9,.4,-2.4)).save(OUT/'naval_array.png')
 frames=[];bounds=common.bounds(-2.7,2.7,-.15,7.2,-4.7,4.3)
 for i in range(33):
  t=i/16
  im=common.draw_scene(d,d['animations'][0],t,(800,650),bounds,view=(1.35,.65,-1.7));ImageDraw.Draw(im).text((16,15),'AN/MPQ-65  展开 / DEPLOY',font=common.font(22),fill='#dce3d6');frames.append(im)
 frames[0].save(OUT/'deploy.gif',save_all=True,append_images=frames[1:],duration=63,loop=0)
 import imageio_ffmpeg
 writer=imageio_ffmpeg.write_frames(str(OUT/'deploy.mp4'),(800,650),fps=16,codec='libx264',quality=8);writer.send(None)
 for im in frames:writer.send(np.asarray(im.convert('RGB')))
 writer.close()
 aiming=[]
 for i in range(41):
  im=common.draw_scene(d,d['animations'][2],i/10,(1000,750),common.bounds(-2.7,2.7,-.15,5.0,-4.7,4.3),view=(1.35,.85,-1.7));ImageDraw.Draw(im).text((16,15),'独立转台与俯仰 / INDEPENDENT HEAD',font=common.font(22),fill='#dce3d6');aiming.append(im)
 aiming[0].save(OUT/'aim.gif',save_all=True,append_images=aiming[1:],duration=100,loop=0)
 writer=imageio_ffmpeg.write_frames(str(OUT/'aim.mp4'),(1000,750),fps=10,codec='libx264',quality=8);writer.send(None)
 for im in aiming:writer.send(np.asarray(im.convert('RGB')))
 writer.close()
 dump(OUT/'manifest.json',{'models':{k:len(v['elements']) for k,v in models.items()},'animations':3,'runtime_scale':{'patriot':4,'tiles':1},'game_validation':'NOT_RUN'})
 print('built',len(models),'editable models and runtime meshes')

if __name__=='__main__':main()
