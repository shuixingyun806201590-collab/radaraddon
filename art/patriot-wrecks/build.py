"""Derived game-art wrecks from the repository's original Blockbench projects.
Blender 4.3+: blender -b -t 6 -P build.py. No gameplay or damage simulation.
"""
import bpy, math, json, uuid, base64, hashlib, re, random
from pathlib import Path
from mathutils import Vector, Matrix, Euler
P=Path(__file__).resolve().parent
import sys
sys.path.insert(0,str(P))
from prepare_sources import restore
restore()
IDS=['patriot_launcher_pac2','patriot_launcher_pac3_mse','patriot_radar']
C=Matrix(((1,0,0,0),(0,0,-1,0),(0,1,0,0),(0,0,0,1)))
FACE={'north':[1,0,3,2],'south':[4,5,6,7],'west':[0,4,7,3],'east':[5,1,2,6],'up':[3,7,6,2],'down':[0,1,5,4]}
REPORT={};CONTRACT={}
def rot(deg):return Euler([math.radians(a) for a in deg],'XYZ').to_matrix().to_4x4()
def xf(p=(0,0,0),r=(0,0,0),offset=(0,0,0)):
 return Matrix.Translation(Vector(p)+Vector(offset))@rot(r)@Matrix.Translation(-Vector(p))
def value(name):return int(hashlib.sha1(name.encode()).hexdigest()[:8],16)/0xffffffff
def cube(lo,hi):
 x,y,z=lo;X,Y,Z=hi
 return [(x,y,z),(X,y,z),(X,Y,z),(x,Y,z),(x,y,Z),(X,y,Z),(X,Y,Z),(x,Y,Z)]
def tileuv(tile):
 x=(tile%4)*64+3;y=(tile//4)*64+3
 return [(x/256,1-(y+58)/256),((x+58)/256,1-(y+58)/256),((x+58)/256,1-y/256),(x/256,1-y/256)]
def record(name,points,faces,uv,mat,group,source=None):
 return {'name':name,'pts':[tuple(v) for v in points],'faces':faces,'uv':uv,'mat':mat,'group':group,'source':source}
def boxrec(name,lo,hi,tile,group,m=Matrix.Identity(4)):
 pts=[C@m@Vector(v) for v in cube(lo,hi)];fs=list(FACE.values());return record(name,pts,fs,[tileuv(tile)]*6,1,group)
def source_records(d,stem,wreck=False):
 es={e['uuid']:e for e in d['elements']};out=[];removed=[];isradar=stem=='patriot_radar';mse='mse' in stem
 def emit(e,parent,path):
  name=e['name'];lo=Vector(e['from'])/16;hi=Vector(e['to'])/16;center=(lo+hi)/2;pathstr='/'.join(path);h=value(name+pathstr);group=path[0] if path else 'loose';m=parent
  if 'flame' in pathstr:return
  if wreck and ((name.startswith('tyre') and ('wheel0_1' in pathstr or 'wheel(1.43, 0.65)' in pathstr)) or name.startswith('tread(1.43, 0.65,')):
   removed.append(e['uuid']);return
  if wreck:
   if any(p.startswith('missile_') for p in path):removed.append(e['uuid']);return
   if any(p.startswith(('cover_','rear_cover_')) for p in path):removed.append(e['uuid']);return
   if isradar:
    if name in ['equipment_cabin','roof_seal','roof_plate','roof_hatch','roof_hatch_handle','head_housing','head_rear_cover'] or name.startswith(('exhaust','lift_','roof_rim','roof_end')):removed.append(e['uuid']);return
    # One opened, ripped service bay; remove its small fittings with its panel.
    if re.search(r'(door|hinge|latch|lower_access).*_1_[12](?:_|$)',name):removed.append(e['uuid']);return
    if name.startswith('head_main_array'):
     j=int(name[len('head_main_array'):]);group='broken_array'
     if j>39:removed.append(e['uuid']);return
     if 13<=j<=32:
      # Jagged opening in the main circular face; retain both outer arcs.
      oldlo,oldhi=lo.copy(),hi.copy();cutL=-.42-.10*math.sin(j*1.9);cutR=.48+.12*math.sin(j*2.2)
      for side in [0,1]:
       a,b=oldlo.copy(),oldhi.copy()
       if side==0:b.x=min(b.x,cutL)
       else:a.x=max(a.x,cutR)
       if b.x>a.x+.02:make(e,a,b,m,pathstr,group,h,str(side))
      return
    if name.startswith('head_') and center.y>3.18 and not name.startswith('head_main_array'):
     removed.append(e['uuid']);return
    if name.startswith('door_') and 'trim' not in name and 'vertical' not in name and 'split' not in name:
     m=m@xf(center,(0,(-15 if center.x<0 else 32),0));group='scarred_cabin'
    if name.startswith('mudguard') and center.x>0:m=m@xf(center,(0,0,18))
   else:
    t=next((int(p.split('_')[1]) for p in path if re.fullmatch(r'tube_\d+',p)),None)
    if t:
     group=f'broken_canister_{t:02}'
     # Each shortened tube retains its original cross section and seam details.
     limit=(6.1+(t%4)*.62) if (t%4!=0 or mse) else 8.8
     if 'walls_' in name:limit+=.18*math.sin(t*2.1+['left','right','front','back'].index(name.rsplit('_',1)[1])*2.2)
     if lo.y>limit:removed.append(e['uuid']);return
     hi.y=min(hi.y,limit)
     if hi.y<=lo.y+.002:removed.append(e['uuid']);return
     if 'walls_' in name and not name.endswith('_back') and (t+['left','right','front'].index(name.rsplit('_',1)[1]))%3!=0:
      length=hi.y-lo.y;cutA=lo.y+length*(.32+.07*math.sin(h*13));cutB=lo.y+length*(.64+.07*math.cos(h*17))
      lower_hi=hi.copy();lower_hi.y=cutA;make(e,lo,lower_hi,m,pathstr,group,h,'_torn_lower')
      upper_lo=lo.copy();upper_lo.y=cutB;anchor=(upper_lo+hi)/2;anchor.y=cutB
      bend=xf(anchor,((t%2*2-1)*9,0,(t%2*2-1)*16))
      make(e,upper_lo,hi,m@bend,pathstr,group,h,'_peeled_upper')
      return
    if name.startswith('pivot_cap') and center.x>0:removed.append(e['uuid']);return
    if name in ['handrail_top','handrail3.8'] or (name.startswith('vent') and int(name[4:])%2==0):removed.append(e['uuid']);return
    if name in ['control_cabinet','generator_cabinet']:
     # Flatten and open up the rear cabinets as crushed shells.
     hi.y=lo.y+(hi.y-lo.y)*.52;m=m@xf(lo,(8,0,-9));group='crushed_cabinets'
   if 'wheel' in pathstr:
    group='damaged_running_gear'
    if ('wheel0_1' in pathstr) or ('wheel(1.43, 0.65)' in pathstr):
     p=Vector((1.56,.62,-1.95)) if not isradar else Vector((1.43,.58,.65));m=xf(p,(7,0,-19),(0,-.13,0))@m
  make(e,lo,hi,m,pathstr,group,h)
 def make(e,lo,hi,m,pathstr,group,h,suffix=''):
  origin=Vector(e.get('origin',[0,0,0]))/16;me=xf(origin,e.get('rotation',[0,0,0]));pts=[C@m@me@Vector(v) for v in cube(lo,hi)]
  if wreck and 'walls_' in e['name']:
   # Bend only the last section of each surviving sheet; roots stay attached.
   for idx,v in enumerate(pts):
    if idx in [2,3,6,7]:pts[idx]=v+Vector((.08*math.sin(h*22),.05*math.cos(h*17),-.04))
  fs=[];uv=[];mat=0
  if wreck and (h<.40 or 'walls_' in e['name']):mat=1
  for side,inds in FACE.items():
   f=e.get('faces',{}).get(side)
   if not f or f.get('texture') is None:continue
   a,b,c=[pts[i] for i in inds[:3]]
   if (b-a).cross(c-a).length<1e-10:continue
   fs.append(inds)
   if mat==1:uv.append(tileuv((1 if h<.62 else 2 if h<.77 else 0) if 'walls_' in e['name'] else (1 if h<.23 else 7 if group=='broken_array' else 0)))
   else:
    u,v,U,V=f['uv'];w=d['resolution']['width'];hh=d['resolution']['height'];q=[(U/w,1-V/hh),(u/w,1-V/hh),(u/w,1-v/hh),(U/w,1-v/hh)];turn=int(f.get('rotation',0)//90)%4;uv.append(q[turn:]+q[:turn])
  if fs:out.append(record(e['name']+suffix,pts,fs,uv,mat,group,e['uuid']))
 def walk(gs,parent=Matrix.Identity(4),path=[]):
  for g in gs:
   if isinstance(g,str):emit(es[g],parent,path);continue
   name=g['name'];p=Vector(g.get('origin',[0,0,0]))/16;r=list(g.get('rotation',[0,0,0]));offset=Vector((0,0,0));extra=Matrix.Identity(4)
   if wreck:
    if name=='erector':r=[79 if not mse else 83,-3,11 if not mse else -9];offset=Vector((0,-.66,0))
    if name=='face':r=[-24,7,-17];offset=Vector((-.18,-.28,-.12))
    if name.startswith('lift_ram_'):r[0]+=18
    if re.fullmatch(r'tube_\d+',name):
     i=int(name.split('_')[1]);missile=next((q for q in d['outliner'][1]['children'] if isinstance(q,dict) and q['name']==f'missile_{i:02}'),None)
     if missile:
      anchor=Vector(missile['origin'])/16;extra=xf(anchor,((i%3-1)*3,(i%2*2-1)*2,(i%4-1.5)*10))
   walk(g.get('children',[]),parent@extra@xf(p,r,offset),path+[name])
 walk(d['outliner']);return out,removed

def additions(stem):
 out=[];rng=random.Random(65 if stem=='patriot_radar' else 2 if stem.endswith('pac2') else 3);radar=stem=='patriot_radar'
 def add(name,lo,hi,tile=1,group='fractures',m=Matrix.Identity(4)):out.append(boxrec(name,lo,hi,tile,group,m))
 if radar:
  # Hollow replacement cabin: the open starboard bay is real geometry, not a dark decal.
  add('cabin_floor',(-1.26,1.20,-1.03),(1.26,1.28,3.05),1,'scarred_cabin')
  add('port_wall',(-1.28,1.25,-1.03),(-1.20,3.24,3.05),0,'scarred_cabin')
  add('rear_wall',(-1.24,1.25,2.98),(1.24,3.14,3.06),0,'scarred_cabin')
  add('cabin_front',(-1.24,1.25,-1.05),(1.24,3.15,-.97),1,'scarred_cabin')
  add('side_wall_end',(1.20,1.25,2.10),(1.28,3.10,3.0),0,'scarred_cabin')
  add('side_wall_front',(1.20,1.25,-1.03),(1.28,3.15,-.42),0,'scarred_cabin')
  for z in [-.95,.55,2.95]:add('cabin_exposed_post'+str(z),(1.16,1.28,z),(1.25,3.2,z+.08),3,'scarred_cabin')
  for z in [-.45,.7,1.8]:
   add('burned_equipment_rack'+str(z),(-.78,1.30,z),(.45,2.4,z+.18),5,'exposed_interiors')
   for y in [1.55,1.85,2.15]:add('equipment_tray'+str((z,y)),(-.85,y,z-.15),(.53,y+.045,z+.35),3,'exposed_interiors')
  for i,(x,z,r) in enumerate([(-.72,.2,-12),(.4,1.8,21)]):
   add('peeled_roof_'+str(i),(x-.62,3.22,z-.75),(x+.62,3.29,z+.8),2,'torn_roof',xf((x,3.22,z),(r,7,r/2)))
  # Head frame transformed identically to the surviving original face strips.
  H=xf((0,1.15,-2.5),(-24,7,-17),(-.18,-.28,-.12))
  for x in [-1.34,1.27]:add('exposed_head_stile'+str(x),(x,1.15,-2.47),(x+.07,3.27,-2.31),3,'broken_array',H)
  for y in [1.18,1.85,2.65,3.22]:add('exposed_head_cross'+str(y),(-1.32,y,-2.44),(1.32,y+.065,-2.32),3,'broken_array',H)
  # Torn lower and side skins frame the opening, leaving the center transparent.
  add('lower_head_skin',(-1.32,1.17,-2.51),(1.32,2.06,-2.46),0,'broken_array',H)
  for x in [-1.32,1.18]:add('edge_head_skin'+str(x),(x,2.02,-2.51),(x+.14,3.23,-2.46),0,'broken_array',H)
  for i in range(9):
   x=-.50+i*.12;y=2.28+(.19 if i%2 else -.07)
   add('torn_array_tooth'+str(i),(x,y,-2.55),(x+.07,y+.24,-2.49),2,'broken_array',H@xf((x,y,-2.5),(i%3*7,0,(-1)**i*13)))
 else:
  for i,x in enumerate([-.65,.65]):
   add('snapped_ram'+str(i),(x-.05,1.35,2.0),(x+.05,1.43,3.28),3,'broken_supports',xf((x,1.35,2),(0,(-1)**i*14,(-1)**i*19)))
  # Dislodged canister side panels and the broken support stay on the ground.
  width=.95 if stem.endswith('pac2') else .50
  for i,(x,z) in enumerate([(-2.2,.8),(2.25,1.7)]):
   for side in [-1,1]:add('fallen_canister_wall'+str((i,side)),(x+side*width/2-.025,.04,z-.8),(x+side*width/2+.025,.40,z+.8),0 if i==0 else 2,'detached_canister_skins')
   add('fallen_canister_floor'+str(i),(x-width/2,.015,z-.8),(x+width/2,.06,z+.8),1,'detached_canister_skins')
 # Scattered curled plates, torn frame strips and bounded cables. Artistic wreck details.
 for i in range(17 if radar else 13):
  x=rng.choice([-1,1])*rng.uniform(1.45,3.05);z=rng.uniform(-3.7,3.8);y=.025
  width=rng.uniform(.15,.55);length=rng.uniform(.18,.65);m=xf((x,y,z),(rng.uniform(-8,8),rng.uniform(-90,90),rng.uniform(-8,8)))
  rec=boxrec('ground_fragment_'+str(i),(x-width/2,y,z-length/2),(x+width/2,y+.035,z+length/2),rng.choice([0,1,2,3,4]),'ground_debris',m)
  low=min(v[2] for v in rec['pts']);rec['pts']=[(a,b,c-low-.055) for a,b,c in rec['pts']];out.append(rec)
 for j in range(3):
  x=1.32+j*.09;z=(-.15 if radar else 3.5)+j*.14
  for k in range(7):
   # Short, sagging cable represented by small linked cuboids.
   yy=(2.4 if radar else 1.8)-k*.16;xx=x+.20*math.sin(k*.6)
   add('hanging_cable_'+str((j,k)),(xx,yy,z),(xx+.023,yy+.18,z+.023),5,'loose_cables')
 return out

def material(name,path,dark=False):
 im=bpy.data.images.load(str(path),check_existing=True);im.pack();m=bpy.data.materials.new(name);m.use_nodes=True;n=m.node_tree.nodes.new('ShaderNodeTexImage');n.image=im;n.interpolation='Closest';b=m.node_tree.nodes.get('Principled BSDF');b.inputs['Roughness'].default_value=.94 if dark else .75
 if dark:
  mix=m.node_tree.nodes.new('ShaderNodeMixRGB');mix.blend_type='MULTIPLY';mix.inputs[0].default_value=1;mix.inputs[2].default_value=(.55,.51,.47,1);m.node_tree.links.new(n.outputs['Color'],mix.inputs[1]);m.node_tree.links.new(mix.outputs[0],b.inputs['Base Color'])
 else:m.node_tree.links.new(n.outputs['Color'],b.inputs['Base Color'])
 return m

def make_objects(records,mats):
 buckets={}
 for r in records:buckets.setdefault(r['group'],[]).append(r)
 obs=[]
 for name,rs in buckets.items():
  vs=[];fs=[];uvs=[];mis=[]
  for r in rs:
   start=len(vs);vs.extend(r['pts']);fs.extend([[start+i for i in f] for f in r['faces']]);uvs.extend(r['uv']);mis.extend([r['mat']]*len(r['faces']))
  me=bpy.data.meshes.new(name);me.from_pydata(vs,[],fs);me.update();ob=bpy.data.objects.new(name,me);bpy.context.collection.objects.link(ob)
  for m in mats:me.materials.append(m)
  uv=me.uv_layers.new()
  for poly,coords,idx in zip(me.polygons,uvs,mis):
   poly.material_index=idx
   for li,c in zip(poly.loop_indices,coords):uv.data[li].uv=c
  obs.append(ob)
 return obs

def save_bb(stem,records):
 textures=[]
 for i,(name,size) in enumerate([(stem+'.png',512),('wreck_atlas.png',256)]):
  path=P/'source'/name if i==0 else P/name
  textures.append({'name':name,'uuid':str(uuid.uuid5(uuid.NAMESPACE_DNS,'wreck/'+name)),'id':str(i),'width':size,'height':size,'uv_width':size,'uv_height':size,'mode':'bitmap','source':'data:image/png;base64,'+base64.b64encode(path.read_bytes()).decode()})
 es=[];groups={}
 for idx,r in enumerate(records):
  uid=str(uuid.uuid5(uuid.NAMESPACE_DNS,stem+'/wreck/'+str(idx)));groups.setdefault(r['group'],[]).append(uid);w=[512,256][r['mat']]
  verts={f'v{i}':[round(x*16,6),round(z*16,6),round(-y*16,6)] for i,(x,y,z) in enumerate(r['pts'])};faces={}
  for j,(f,uv) in enumerate(zip(r['faces'],r['uv'])):faces[str(j)]={'vertices':['v'+str(i) for i in f],'uv':{'v'+str(i):[round(u*w,5),round((1-v)*w,5)] for i,(u,v) in zip(f,uv)},'texture':r['mat']}
  es.append({'name':r['name'],'type':'mesh','uuid':uid,'origin':[0,0,0],'rotation':[0,0,0],'vertices':verts,'faces':faces,'visibility':True,'export':True})
 d={'meta':{'format_version':'4.10','model_format':'free','box_uv':False},'name':stem+'_destroyed','resolution':{'width':512,'height':512},'textures':textures,'elements':es,'outliner':[{'name':g,'uuid':str(uuid.uuid5(uuid.NAMESPACE_DNS,stem+'/'+g)),'origin':[0,0,0],'children':ids,'export':True} for g,ids in groups.items()]}
 (P/(stem+'_destroyed.bbmodel')).write_text(json.dumps(d,separators=(',',':')))

def export_glb(name,obs):
 bpy.ops.object.select_all(action='DESELECT')
 for ob in obs:ob.select_set(True)
 bpy.ops.export_scene.gltf(filepath=str(P/(name+'.glb')),export_format='GLB',use_selection=True,export_yup=True,export_animations=False)

def studio():
 scene=bpy.context.scene;scene.render.engine='CYCLES';scene.cycles.samples=28;scene.cycles.use_denoising=False;scene.render.resolution_x=1600;scene.render.resolution_y=1100;scene.render.resolution_percentage=100;scene.world.color=(.2,.2,.2);scene.view_settings.view_transform='AgX'
 fm=bpy.data.materials.new('studio_floor');fm.diffuse_color=(.045,.061,.065,1);bpy.ops.mesh.primitive_plane_add(size=200,location=(0,0,-.075));floor=bpy.context.object;floor.name='STUDIO_floor';floor.data.materials.append(fm)
 for name,pos,power,size,col in [('key',(1,4,12),2200,8,(1,.94,.84)),('fill',(-7,2,7),1700,7,(.78,.86,1)),('rim',(3,-7,9),2100,6,(1,.82,.65))]:
  bpy.ops.object.light_add(type='AREA',location=pos);o=bpy.context.object;o.name='STUDIO_'+name;o.data.energy=power;o.data.shape='DISK';o.data.size=size;o.data.color=col;o.rotation_euler=(Vector((0,0,1.7))-o.location).to_track_quat('-Z','Y').to_euler()
 bpy.ops.object.camera_add();cam=bpy.context.object;cam.name='STUDIO_camera';cam.data.type='ORTHO';scene.camera=cam
 return scene,cam

def render(scene,cam,name,radar,alt=False):
 cam.location=(10,11,8.5) if radar else (11,-13,9)
 if alt:cam.location=(-9,-11,7) if radar else (-12,10,8)
 target=Vector((0,-.1,2.0 if radar else 2.6));cam.rotation_euler=(target-cam.location).to_track_quat('-Z','Y').to_euler();cam.data.ortho_scale=10 if radar else 12.3;scene.render.filepath=str(P/'previews'/(name+'.png'));bpy.ops.render.render(write_still=True)

for stem in IDS:
 bpy.ops.object.select_all(action='SELECT');bpy.ops.object.delete(use_global=False)
 d=json.loads((P/'source'/(stem+'.bbmodel')).read_text());normal,_=source_records(d,stem);wreck,removed=source_records(d,stem,True);wreck+=additions(stem)
 # Archive the actual meshes before renderer aggregation; one editable element per piece.
 save_bb(stem,wreck)
 mats=[material(stem+'_source',P/'source'/(stem+'.png')),material('wreck_palette',P/'wreck_atlas.png')];intact=make_objects(normal,mats);export_glb(stem+'_intact',intact)
 scene,cam=studio();render(scene,cam,stem+'_intact',stem=='patriot_radar')
 for o in intact:bpy.data.objects.remove(o,do_unlink=True)
 mats=[material(stem+'_scorched',P/'source'/(stem+'.png'),True),material('wreck_palette_final',P/'wreck_atlas.png')];obs=make_objects(wreck,mats);export_glb(stem+'_destroyed',obs)
 bpy.ops.wm.obj_export(filepath=str(P/(stem+'_destroyed.obj')),export_selected_objects=True,export_materials=True,forward_axis='NEGATIVE_Z',up_axis='Y')
 render(scene,cam,stem+'_destroyed',stem=='patriot_radar');render(scene,cam,stem+'_destroyed_rear',stem=='patriot_radar',True)
 bpy.ops.wm.save_as_mainfile(filepath=str(P/(stem+'_destroyed.blend')),compress=True)
 points=[Vector(v) for r in wreck for v in r['pts']];bounds=[[min(v[a] for v in points) for a in range(3)],[max(v[a] for v in points) for a in range(3)]]
 checks={'finite_vertices':all(math.isfinite(x) for v in points for x in v),'uv_in_bounds':all(0<=x<=1 for r in wreck for uv in r['uv'] for pair in uv for x in pair),'positive_scale':all(x>0 for o in obs for x in o.scale),'nonzero_faces':all(p.area>1e-10 for o in obs for p in o.data.polygons),'no_live_missiles':not any(r['name'].startswith('missile') for r in wreck),'original_ground_anchor_retained':bounds[0][2]>-.20}
 assert all(checks.values()),(stem,checks,bounds)
 REPORT[stem]={'source_elements':len(d['elements']),'retained_source_elements':len(set(r['source'] for r in wreck if r['source'])),'removed_source_elements':len(set(removed)),'wreck_editable_meshes':len(wreck),'render_groups':len(obs),'triangles':sum(len(f)-2 for r in wreck for f in r['faces']),'bounds_blender':bounds,'checks':checks}
 CONTRACT[stem]={'intact':stem+'_intact.glb','wreck':stem+'_destroyed.glb','blockbench':stem+'_destroyed.bbmodel','source':str(Path('source')/(stem+'.bbmodel')),'coordinates':'same original BB origin and units; Blender (x,-z,y)/16; GLB and BB +Y up','game_registration':'NOT_IMPLEMENTED','texture_notes':'GLB source atlas is additionally darkened by a material multiply; BBModel retains the original source atlas plus the new burned palette','debris_included':True}
 print('WRECK_REPORT',stem,json.dumps(REPORT[stem]),flush=True)
(P/'validation.json').write_text(json.dumps(REPORT,indent=2));(P/'asset_contract.json').write_text(json.dumps(CONTRACT,indent=2))
# OBJ MTL cannot represent MixRGB; restore atlas plus equivalent Kd multiply.
import runpy
runpy.run_path(str(P/'fix_obj_materials.py'),run_name='__main__')
