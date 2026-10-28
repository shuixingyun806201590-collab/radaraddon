"""PBK-500U original cuboid game art, exported from the same scene used by previews.
The exhibition photograph and user drawings guide exterior silhouette only.
"""
from pathlib import Path
import sys, json, math, copy, base64, io, zipfile, hashlib, argparse, subprocess
import numpy as np
from PIL import Image, ImageDraw
sys.path.insert(0,str(Path(__file__).resolve().parent/'pbk_support'))
import build_s400_assets as common
import zfight_lib  # ZF-1：模型写出前错开同平面、同朝向、露在外面的重叠面（tools/ai/zfight_lib.py）
import build_oniks_launch_animations as anim

ROOT=Path(__file__).resolve().parents[2]
OUT=ROOT/'docs/ai/assets/pbk500'
RES=ROOT/'src/main/resources/assets/radaraddon'
JAR=Path("C:/Users/3k9s/Downloads/mianbao's modernwarfare-2.6.0-forge-1.20.1 (3).jar")
S=16
COLORS={'body':'#87938b','panel':'#909c93','shade':'#64766d','fin':'#77897f','edge':'#4e6358',
 'metal':'#b0b7a4','recess':'#2c3933','label':'#b8c0aa','ink':'#3b4941','red':'#a55344','sensor':'#3d5c61','inner':'#46594e'}

def dump(p,d):
 if isinstance(d,dict) and ('elements' in d or 'minecraft:geometry' in d):zfight_lib.fix_data(d)
 p.parent.mkdir(parents=True,exist_ok=True);p.write_text(json.dumps(d,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')

class Model(common.Model):
 def __init__(self,key):
  super().__init__(key);self.im=Image.new('RGBA',(512,512));dr=ImageDraw.Draw(self.im);self.tiles={}
  for i,(k,c) in enumerate(COLORS.items()):
   x=i%8*64;y=i//8*128;rgb=tuple(bytes.fromhex(c[1:]));dr.rectangle((x,y,x+63,y+127),fill=rgb+(255,))
   dr.line((x+2,y+2,x+2,y+125),fill=tuple(min(255,v+7) for v in rgb)+(255,))
   dr.line((x+61,y+2,x+61,y+125),fill=tuple(max(0,v-7) for v in rgb)+(255,))
   self.tiles[k]=[x+1,y+1,x+62,y+126]
  dr.rectangle((0,300,255,335),fill=COLORS['body']);dr.text((3,302),'ПБК-500У СПБЭ-К',font=common.font(21),fill=COLORS['ink'])
  self.tiles['stencil']=[1,300,254,335]

def mother(m,parent=None):
 root=m.group('bomb',parent,rotation=(90,0,0));core=m.group('core',root)
 # Tail at -1.5; nose tip at +1.5. Game units, sized to fit the existing pylon.
 m.solid('tail_ring',-1.5,-1.41,.208,'edge',core)
 m.solid('tail_casing',-1.41,-.91,.212,'body',core)
 m.solid('nose_seat',.91,1.00,.226,'edge',core)
 for j in range(8):
  a=j/8;b=(j+1)/8;r=.225*(1-a)**.72
  m.solid(f'nose_{j}',1+a*.43,1+b*.43,max(.035,r),'body',core)
 m.solid('nose_stub',1.43,1.49,.039,'metal',core)
 for y in [-1.38,-.96,.85,.94]:m.solid(f'joint{y}',y,y+.018,.228,'shade',core)
 # Four longitudinal shell sectors, independently animated during the artistic split.
 for k in range(4):
  g=m.group(f'panel_{k}',root,rotation=(0,k*90,0))
  m.box(f'panel{k}_flat',(-.092,-.95,.202),(.092,.91,.225),'body',g)
  for side in [-1,1]:
   x=side*.125
   m.box(f'panel{k}_bevel{side}',(x-.067,-.95,.125-.067),(x+.067,.91,.125+.067),'body',g,(0,45,0),(x,0,.125))
  m.box(f'seam{k}',(.088,-.93,.226),(.094,.89,.233),'shade',g)
  if k==0:m.box('designation',(-.105,.18,.229),(.105,.76,.235),'stencil',g)
 # Four swept long fins at X angles, each with distinct aft control surface and root hinge strip.
 for k in range(4):
  g=m.group(f'wing_{k}',root,rotation=(0,45+k*90,0));hinge=m.group(f'control_{k}',g,(.26,-1.25,0))
  for j in range(10):
   u=j/10;v=(j+1)/10
   m.box(f'long_wing{k}_{j}',(.215+u*.26,-1.14-.07*u,-.012),(.215+v*.26,.13-.33*u,.012),'fin',g)
  m.box(f'wing_rail{k}',(.211,-1.15,-.021),(.24,.13,.021),'edge',g)
  for y in [-1.08,-.86,-.64,-.42,-.20,.04]:m.box(f'hinge{k}_{y}',(.235,y,-.024),(.258,y+.035,.024),'metal',g)
  m.box(f'control_panel{k}',(.217,-1.47,-.015),(.465,-1.22,.015),'panel',hinge)
  m.box(f'control_gap{k}',(.211,-1.205,-.017),(.468,-1.19,.017),'recess',g)
 # Top-side fittings and two suspension eyes, aligned with the universal rack.
 for j,y in enumerate([.20,.67]):
  m.box(f'lug_base{j}',(-.065,y-.065,-.247),(.065,y+.065,-.218),'shade',core)
  m.box(f'lug_left{j}',(-.038,y-.034,-.313),(-.012,y+.034,-.245),'metal',core)
  m.box(f'lug_right{j}',(.012,y-.034,-.313),(.038,y+.034,-.245),'metal',core)
  m.box(f'lug_top{j}',(-.038,y-.034,-.327),(.038,y+.034,-.301),'metal',core)
 for j,y in enumerate([.99,.84]):
  m.box(f'port_seat{j}',(-.055,y-.045,-.241),(.055,y+.045,-.227),'metal',core)
  m.box(f'port_insert{j}',(-.032,y-.027,-.246),(.032,y+.027,-.241),'red' if j==1 else 'recess',core)
 m.box('inspection_panel',(-.09,.56,-.233),(.09,.83,-.228),'panel',core)
 return root

def child(m,name='submunition',parent=None,offset=(0,0,0)):
 g=m.group(name,parent,origin=offset)
 x,y,z=offset
 m.solid(name+'_body',y-.14,y+.13,.10,'shade',g,x,z)
 m.solid(name+'_lid',y+.12,y+.15,.105,'metal',g,x,z)
 m.solid(name+'_base',y-.16,y-.13,.105,'edge',g,x,z)
 m.box(name+'_sensor',(x+.086,y-.08,z-.055),(x+.132,y+.095,z+.055),'recess',g)
 m.box(name+'_sensor_glass',(x+.131,y-.055,z-.034),(x+.137,y+.065,z+.034),'sensor',g)
 m.box(name+'_band',(x-.11,y-.01,z-.035),(x+.11,y+.015,z+.035),'metal',g)
 return g

def save(m,d):
 folder=OUT/m.key;folder.mkdir(parents=True,exist_ok=True)
 dump(folder/(m.key+'.bbmodel'),d);m.im.save(folder/(m.key+'.png'))
 if m.key!='pbk500_rack':common.validate(d,[])
 # Stock rack UVs legitimately include mirrored faces and transparent padding.
 common.export_obj(d,d['animations'][0] if d['animations'] else {},folder/(m.key+'.obj'))
 return d

def game_model(d,name,filter_fn=lambda name:True,shift=(8,8,8)):
 # Runtime models use axis-aligned and 45-degree rotations, matching vanilla JSON limits.
 elements=[]
 for b in common.visible_scene(d,{},0):
  if not filter_fn(b['name']):continue
  pts=b['_points'];center=pts.mean(0);angle=0;rotation_axis=2
  for edge in [pts[1]-pts[0],pts[3]-pts[0],pts[4]-pts[0]]:
   active=np.flatnonzero(abs(edge)>1e-7)
   if len(active)==2:angle=45;rotation_axis=next(i for i in range(3) if i not in active);break
  angles=[45 if i==rotation_axis else 0 for i in range(3)]
  local=(pts-center)@anim.rot(angles)+center if angle else pts
  lo=local.min(0)+shift;hi=local.max(0)+shift
  e={'from':lo.round(6).tolist(),'to':hi.round(6).tolist(),
     'faces':{f:{'uv':[v/32 for v in uv],'texture':'#0'} for f,uv in b['faces'].items()}}
  if angle:e['rotation']={'angle':angle,'axis':'xyz'[rotation_axis],'origin':(center+shift).round(6).tolist()}
  assert np.min(lo)>=-16.001 and np.max(hi)<=32.001,(name,b['name'],lo,hi)
  elements.append(e)
 model={'ambientocclusion':False,'textures':{'0':'radaraddon:pbk/pbk_atlas','particle':'radaraddon:pbk/pbk_atlas'},'elements':elements}
 dump(RES/'models/custom'/f'{name}.json',model)
 return model

def game_resources(mother_data,child_data):
 game_model(mother_data,'pbk500');game_model(child_data,'spbe_k')
 for k in range(4):game_model(mother_data,'pbk_panel_'+str(k),lambda n,k=k:n.startswith((f'panel{k}_',f'seam{k}')) or k==0 and n=='designation')
 game_model(mother_data,'pbk_core',lambda n:not n.startswith(('panel','seam')) and n!='designation')
 texture=Image.open(OUT/'pbk500/pbk500.png');(RES/'textures/pbk').mkdir(parents=True,exist_ok=True);texture.save(RES/'textures/pbk/pbk_atlas.png')
 rack=json.loads((RES/'models/custom/gua_jia_.json').read_text())
 rack['textures']={'0':'radaraddon:block/gua_jia_','all':'radaraddon:block/gua_jia_','particle':'radaraddon:block/gua_jia_','pbk':'radaraddon:pbk/pbk_atlas'}
 # A common stock pylon, unchanged; PBK is lowered until its suspension eyes touch the jaws.
 body=game_model(mother_data,'pbk500_rack_body',shift=(8,4,8))
 for e in body['elements']:
  # The stock rack's north pose points -Z; entity meshes point +Z. Rotate only the payload.
  lo=np.array(e['from']);hi=np.array(e['to']);e['from']=[16-hi[0],lo[1],16-hi[2]];e['to']=[16-lo[0],hi[1],16-lo[2]]
  if 'rotation' in e:
   r=e['rotation'];r['origin']=[16-r['origin'][0],r['origin'][1],16-r['origin'][2]];r['angle']=-r['angle']
  for f in e['faces'].values():f['texture']='#pbk'
 rack['elements']+=body['elements'];dump(RES/'models/block/pbk500_rack.json',rack)
 dump(RES/'blockstates/pbk500_rack.json',{'variants':{f'facing={face}':{'model':'radaraddon:block/pbk500_rack','y':angle} for face,angle in [('north',0),('east',90),('south',180),('west',270)]}})
 for key in ['pbk500','spbe_k']:
  dump(RES/'models/item'/f'{key}.json',{'parent':f'radaraddon:custom/{key}','display':{'gui':{'rotation':[25,135,0],'scale':[.42,.42,.42]},'ground':{'scale':[.35,.35,.35]},'fixed':{'scale':[.5,.5,.5]},'thirdperson_righthand':{'rotation':[0,90,0],'scale':[.4,.4,.4]}}})
 dump(RES/'models/item/pbk500_rack.json',{'parent':'radaraddon:block/pbk500_rack','display':{'gui':{'rotation':[25,135,0],'scale':[.4,.4,.4]}}})
 for lang,entries in {'zh_cn':{'item.radaraddon.pbk500':'PBK-500U SPBE-K「钻头」','item.radaraddon.spbe_k':'SPBE-K 末敏子弹','block.radaraddon.pbk500_rack':'「钻头」挂架'},'en_us':{'item.radaraddon.pbk500':'PBK-500U SPBE-K Drel','item.radaraddon.spbe_k':'SPBE-K Submunition','block.radaraddon.pbk500_rack':'Drel Pylon'}}.items():
  p=RES/'lang'/f'{lang}.json';d=json.loads(p.read_text());d.update(entries);dump(p,d)
 data=ROOT/'src/main/resources/data/radaraddon'
 dump(data/'loot_tables/blocks/pbk500_rack.json',{'type':'minecraft:block','pools':[{'rolls':1,'entries':[{'type':'minecraft:item','name':'radaraddon:pbk500_rack'}],'conditions':[{'condition':'minecraft:survives_explosion'}]}]})
 dump(data/'recipes/pbk500.json',{'type':'minecraft:crafting_shaped','pattern':[' I ','IGI','ITI'],'key':{'I':{'item':'minecraft:iron_ingot'},'G':{'item':'minecraft:gunpowder'},'T':{'item':'minecraft:comparator'}},'result':{'item':'radaraddon:pbk500'}})

def extract_fx():
 manifest={};counts={}
 with zipfile.ZipFile(JAR) as jar:
  for kind,source in [('pbk_burst','explosionsmall'),('pbk_smoke','newsmoke_4')]:
   d=json.loads(jar.read(f'assets/mianbaos_modernwarfare/particles/{source}.json'));names=[]
   for i,s in enumerate(d['textures']):
    old='assets/mianbaos_modernwarfare/textures/particle/'+s.split(':')[-1]+'.png'
    name=f'pbk/{kind}_{i:03}';raw=jar.read(old);p=RES/'textures/particle'/f'{name}.png';p.parent.mkdir(parents=True,exist_ok=True);p.write_bytes(raw)
    names.append('radaraddon:'+name);manifest[old]=hashlib.sha256(raw).hexdigest()
   dump(RES/'particles'/f'{kind}.json',{'textures':names});counts[kind]=len(names)
 dump(OUT/'fx/source_manifest.json',{'source_jar_sha256':hashlib.sha256(JAR.read_bytes()).hexdigest(),'frames':counts,'sha256':manifest,'note':'User-provided Bread 2.6 texture bytes, unchanged. Namespaced copies; PBK particle timings differ.'})

def render(d,a=None,t=0,size=(1000,650),view=(1.6,.7,1.2),bounds=None):
 return common.draw_scene(d,a or {},t,size,bounds,view)

def models():
 m=Model('pbk500');mother(m);d=m.data();ch={}
 for k in range(4):
  # Positions are expressed before parent rotation, so local radial X/Z opens the shell.
  angle=math.radians(k*90);v=[math.sin(angle)*12,0,math.cos(angle)*12]
  ch[f'panel_{k}']={'position':[(0,[0,0,0]),(.6,[0,0,0]),(1.2,v)],'rotation':[(0,[0,0,0]),(.6,[0,0,0]),(1.2,[20,0,0])]}
 anim.clip(d,'airburst_open',1.2,ch)
 anim.clip(d,'release',1.6,{'bomb':{'position':[(0,[0,0,0]),(.3,[0,-1,0]),(1.6,[0,-24,8])],'rotation':[(0,[0,0,0]),(.3,[0,0,0]),(1.6,[12,0,0])]}})
 save(m,d)
 sub=Model('spbe_k');child(sub);sd=sub.data();anim.clip(sd,'fall_spin',2,{'submunition':{'rotation':[(0,[0,0,0]),(2,[0,360,0])]}});save(sub,sd)
 scene=Model('pbk500_sequence');mother(scene);timeline={}
 for key,v in ch.items():timeline[key]=copy.deepcopy(v)
 for k in range(15):
  angle=k*2.399963229728653;radius=1+1.3*math.sqrt((k+.5)/15)
  name=child(scene,f'sub_{k:02}',offset=(0,-.08,(k%5-2)*.22));dest=[math.cos(angle)*radius*16,-46,math.sin(angle)*radius*16]
  delay=.65;land=2.15+(k%5)*.10
  timeline[name]={'scale':[(0,[0,0,0]),(.62,[0,0,0]),(delay,[1,1,1]),(land,[1,1,1]),(land+.05,[0,0,0])],
    'position':[(0,[0,0,0]),(delay,[0,0,0]),(land,dest)],'rotation':[(delay,[0,0,0]),(land,[20,k*50,15])]}
 dd=scene.data();anim.clip(dd,'airburst_and_secondary',4,timeline);save(scene,dd)
 game_resources(d,sd)
 # Editable assembly uses the exact stock rack cubes/UVs, not an invented mounting bracket.
 rack=Model('pbk500_rack');mother(rack)
 # Bomb parent offset is world Y (root rotates its local long axis to Z).
 assembly=rack.group('rack')
 stock=json.loads((RES/'models/custom/gua_jia_.json').read_text())
 rack.im.paste(Image.open(RES/'textures/block/gua_jia_.png').convert('RGBA'),(256,320))
 # Keep the scene in block-model coordinates around (0,0,0), bomb center four pixels below center.
 for g in rack.roots:
  if g['name']=='bomb':g['origin']=[0,0,0];g['rotation']=[90,180,0]
 for i,e in enumerate(stock['elements']):
  e=copy.deepcopy(e);e['name']='stock_rack_'+str(i);e['uuid']=common.uid('pbk_stock_rack_'+str(i));e['type']='cube';e['box_uv']=False
  for k in ['from','to']:e[k]=(np.array(e[k])+[-8, -4, -8]).tolist()
  r=e.pop('rotation',{});e['origin']=(np.array(r.get('origin',[0,0,0]))+[-8,-4,-8]).tolist();e['rotation']=[r.get('angle',0) if axis==r.get('axis') else 0 for axis in 'xyz']
  for f in e['faces'].values():f['texture']=0;f['uv']=[f['uv'][0]*4+256,f['uv'][1]*4+320,f['uv'][2]*4+256,f['uv'][3]*4+320]
  rack.elements.append(e);rack.nodes[assembly]['children'].append(e['uuid'])
 rd=rack.data();anim.clip(rd,'release',1.6,{'bomb':{'position':[(0,[0,0,0]),(.3,[0,-1,0]),(1.6,[0,-24,8])]}});save(rack,rd)
 render(rd,{},0,size=(1000,680)).save(OUT/'rack_fit.png')
 return d,sd,dd

def fx_composite(pixels,depth,basis,center,scale,parts):
 for kind,pos,age,size in parts:
  resources=json.loads((RES/'particles'/f'{kind}.json').read_text())['textures'];life=1.25 if kind=='pbk_burst' else 2.4
  if age<0 or age>=life:continue
  frame=min(len(resources)-1,int(age/life*len(resources)));src=RES/'textures/particle'/f'{resources[frame].split(":")[1]}.png'
  tex=Image.open(src).convert('RGBA');p=np.array(pos)*16@basis.T;xy=(p[:2]-center[:2])*[scale,-scale]+[pixels.shape[1]/2,pixels.shape[0]/2]
  side=max(1,int(size*16*scale));left=int(xy[0]-side/2);top=int(xy[1]-side/2);x0=max(0,left);y0=max(0,top);x1=min(pixels.shape[1],left+side);y1=min(pixels.shape[0],top+side)
  if x0>=x1 or y0>=y1:continue
  ar=np.asarray(tex.resize((side,side),Image.Resampling.NEAREST))[y0-top:y1-top,x0-left:x1-left]
  alpha=ar[:,:,3:4]/255*np.clip((life-age)/.5,0,1);alpha*= (p[2]>depth[y0:y1,x0:x1,None])
  pixels[y0:y1,x0:x1]=(pixels[y0:y1,x0:x1]*(1-alpha)+ar[:,:,:3]*alpha).astype(np.uint8)
 return Image.fromarray(pixels)

def preview(d,sd,scene,animated=True):
 sheet=Image.new('RGB',(1500,1040),'#121c25');dr=ImageDraw.Draw(sheet)
 sheet.paste(render(d,size=(1500,650)),(0,40));dr.text((40,20),'PBK-500U SPBE-K  /  钻头',font=common.font(32),fill='#dce6dc')
 sheet.paste(render(sd,size=(380,310)),(25,695))
 for j,(label,v) in enumerate([('侧面',(1,0,0)),('尾部',(0,0,-1)),('俯视',(0,1,0))]):
  sheet.paste(render(d,size=(350,250),view=v),(410+j*355,725));dr.text((425+j*355,700),label,font=common.font(20),fill='#b9ceb9')
 dr.text((40,1000),'四片长翼 · 独立尾舵 · 双挂耳 · 舱段接缝 · SPBE-K 子弹',font=common.font(24),fill='#9db2a6');sheet.save(OUT/'overview.png')
 if not animated:return
 frames=[];env=common.renderer();env['compose_particles']=fx_composite;atlas=Image.open(OUT/'pbk500_sequence/pbk500_sequence.png').convert('RGBA');a=scene['animations'][0]
 env['CAMERA_POINTS']=common.bounds(-3,3,-3.5,.8,-3,3)
 for i in range(61):
  t=i/15;env['BOXES']=common.visible_scene(scene,a,t);parts=[]
  if t>=.6:parts+=[('pbk_burst',(0,0,0),t-.6,1.1),('pbk_smoke',(0,.3*(t-.6),0),t-.6,1.3+t*.2)]
  for k in range(15):
   angle=k*2.399963229728653;radius=1+1.3*math.sqrt((k+.5)/15);land=2.15+(k%5)*.1
   if t>=land:parts.append(('pbk_burst',(math.cos(angle)*radius,-2.95,math.sin(angle)*radius+(k%5-2)*.22),t-land,.8))
  env['PARTICLES']=parts;im=env['render_fixed'](atlas,(1.6,.6,1.2),1000,700);dr=ImageDraw.Draw(im)
  dr.text((25,15),'PBK-500U  /  空中开舱与二次爆炸',font=common.font(25),fill='#dce6dc')
  dr.text((25,657),f'{t:.2f}s · 离线美术预览，非游戏录像',font=common.font(18),fill='#91a99f');frames.append(im)
  if i%15==0:print('preview',i,'/60',flush=True)
 frames[0].save(OUT/'airburst.gif',save_all=True,append_images=frames[1:],duration=67,loop=0,optimize=False)
 import imageio_ffmpeg
 writer=imageio_ffmpeg.write_frames(str(OUT/'airburst.mp4'),(1000,700),fps=15,codec='libx264',pix_fmt_in='rgb24',pix_fmt_out='yuv420p');writer.send(None)
 for im in frames:writer.send(np.asarray(im).tobytes())
 writer.close();story=Image.new('RGB',(1500,700))
 for j,i in enumerate([0,11,20,31,39,47]):story.paste(frames[i].resize((500,350)),(j%3*500,j//3*350))
 story.save(OUT/'storyboard.png')

def main():
 global JAR
 ap=argparse.ArgumentParser();ap.add_argument('--static-only',action='store_true');ap.add_argument('--reference-jar',type=Path,default=JAR);args=ap.parse_args();JAR=args.reference_jar;OUT.mkdir(parents=True,exist_ok=True)
 extract_fx();d,sd,scene=models();preview(d,sd,scene,not args.static_only)
 print('assets complete',flush=True)
if __name__=='__main__':main()
