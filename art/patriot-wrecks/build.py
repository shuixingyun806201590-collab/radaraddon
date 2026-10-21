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
IDS=['patriot_launcher_pac2','patriot_launcher_pac3_mse','patriot_radar','p800_oniks_twin']
C=Matrix(((1,0,0,0),(0,0,-1,0),(0,1,0,0),(0,0,0,1)))
FACE={'north':[1,0,3,2],'south':[4,5,6,7],'west':[0,4,7,3],'east':[5,1,2,6],'up':[3,7,6,2],'down':[0,1,5,4]}
ONLY=sys.argv[sys.argv.index('--only')+1:] if '--only' in sys.argv else []
REPORT=json.loads((P/'validation.json').read_text()) if ONLY else {};CONTRACT=json.loads((P/'asset_contract.json').read_text()) if ONLY else {}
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
 es={e['uuid']:e for e in d['elements']};out=[];removed=[];radar=stem=='patriot_radar';oniks=stem=='p800_oniks_twin';mse='mse' in stem;debris=[];cut_edge=None
 def emit(e,parent,path):
  nonlocal cut_edge
  cut_edge=None
  name=e['name'];lo=Vector(e['from'])/16;hi=Vector(e['to'])/16;center=(lo+hi)/2;pathstr='/'.join(path);group=path[0] if path else 'body';m=parent
  if any('flame' in p for p in path):return
  if not wreck:make(e,lo,hi,m,group);return
  if any(p.startswith('missile_') for p in path):removed.append(e['uuid']);return
  if oniks:
   group='base' if 'BASE' in path else 'broken_cradle' if 'CRADLE' in path else 'left_tube_stump' if 'LEFT_TUBE' in path else 'fallen_right_tube'
   if 'LEFT_TUBE' in path:
    if lo.y>-2.6:removed.append(e['uuid']);return
    if 'wall_' in name and hi.y>-2.6:
     hi.y=-2.6+.11*math.sin(center.x*13+center.z*11)
    elif hi.y>-2.6:removed.append(e['uuid']);return
   if 'RIGHT_TUBE' in path:
    if 'front_cap' in pathstr:removed.append(e['uuid']);return
    if center.y>3.4:removed.append(e['uuid']);return
    hi.y=min(hi.y,3.15+.35*math.sin(center.x*9+center.z*12))
   if 'CRADLE' in path:
    if lo.y>-2.75:removed.append(e['uuid']);return
    hi.y=min(hi.y,-2.75)
   if hi.y<=lo.y:return
   # Long walls are segmented before the single coherent bend field.
   if 'wall_' in name:
    n=max(1,math.ceil((hi.y-lo.y)/.32))
    for j in range(n):
     a=lo.copy();b=hi.copy();a.y=lo.y+(hi.y-lo.y)*j/n;b.y=lo.y+(hi.y-lo.y)*(j+1)/n
     make(e,a,b,m,group,suffix=f'_strip{j}',tile=1 if b.y> -1.9 else None,deform='oniks_left' if 'LEFT_TUBE' in path else 'oniks_right')
    return
   make(e,lo,hi,m,group,tile=1 if center.y> -2.2 else None,deform='oniks_left' if 'LEFT_TUBE' in path else 'oniks_right' if 'RIGHT_TUBE' in path else None);return
  if radar:
   if 'face' in path:
    group='damaged_array'
    if name in ['head_housing','head_rear_cover'] or name.startswith('lift_'):removed.append(e['uuid']);return
    # Split crossing frame members too, so the detached section has no long legs.
    if hi.y>2.82:
     a=lo.copy();a.y=max(a.y,2.82)
     make(e,a,hi,m,'fallen_array_section',tile=1 if center.x>.25 else None)
    if lo.y<2.82:
     b=hi.copy();b.y=min(b.y,2.82)
     make(e,lo,b,m,group,tile=1 if center.y>2.55 else None,deform='array')
    return
   if name=='equipment_cabin' or name.startswith(('roof_','exhaust','lift_')):
    removed.append(e['uuid']);return
   # Remove only fittings situated in the opened upper front/starboard corner.
   if (center.x>1.1 and center.z<1.15 and center.y>2.04) or (-1.4<center.z<-.95 and center.x>.04 and center.y>1.97):
    removed.append(e['uuid']);return
   if name.startswith('tyre') and 'wheel(1.43, 0.65)' in pathstr or name.startswith('tread(1.43, 0.65,'):
    removed.append(e['uuid']);return
   make(e,lo,hi,m,group,tile=1 if center.x>.8 and center.z<1.2 and center.y>1.22 else None);return
  # Patriot: one hinged assembly, no per-canister rotations or random offsets.
  if any(p.startswith('lift_ram_') for p in path):removed.append(e['uuid']);return
  if any(p.startswith(('cover_','rear_cover_')) for p in path):
   if 'cover_01_' in pathstr:debris.append((e,lo,hi))
   removed.append(e['uuid']);return
  t=next((int(p.split('_')[1]) for p in path if re.fullmatch(r'tube_\d+',p)),None)
  if t:
   group=f'canister_{t:02}'
   # The concentrated torn area affects the same corner across the bundle.
   edge=([3.85,5.05,6.80,7.20] if not mse else [3.60,4.45,5.10,4.05,5.45,4.90,6.15,5.25,6.50,7.10,6.25,7.15])[t-1]
   if 'walls_' in name:edge+=.06*math.sin(center.x*17+center.z*11)
   cut_edge=edge
   if lo.y>=edge:removed.append(e['uuid']);return
   hi.y=min(hi.y,edge)
   if 'walls_' in name:
    # A supported breach in the exposed outer corner: border strips hold the
    # far panel, and the peeled centre remains hinged to the near panel.
    breach=(name.endswith('_right') and center.x>.8 and center.z>-2.55) or (name.endswith('_front') and center.x>.10 and center.z>-2.0)
    if breach and hi.y>6.75:
     axis=2 if name.endswith('_right') else 0
     u0=lo[axis]+.13;u1=hi[axis]-.13
     regions=[]
     a=lo.copy();b=hi.copy();b.y=5.20;regions.append((a,b))
     a=lo.copy();b=hi.copy();a.y=6.65;regions.append((a,b))
     for left in [True,False]:
      a=lo.copy();b=hi.copy();a.y=5.20;b.y=6.65
      if left:b[axis]=u0
      else:a[axis]=u1
      regions.append((a,b))
     for k,(a,b) in enumerate(regions):
      n=max(1,math.ceil((b.y-a.y)/.42))
      for j in range(n):
       aa=a.copy();bb=b.copy();aa.y=a.y+(b.y-a.y)*j/n;bb.y=a.y+(b.y-a.y)*(j+1)/n
       make(e,aa,bb,m,group,suffix=f'_breach{k}_{j}',tile=1 if bb.y>5.1 else None,deform='canister')
     a=lo.copy();b=hi.copy();a.y=5.20;b.y=6.35;a[axis]=u0;b[axis]=u1
     hinge=(a+b)/2;hinge.y=5.20
     peel=xf(hinge,(48,0,0) if axis==0 else (0,0,-48))
     make(e,a,b,m,group,suffix='_attached_peel',tile=1,fold=peel)
     return
    n=max(1,math.ceil((hi.y-lo.y)/.42))
    for j in range(n):
     a=lo.copy();b=hi.copy();a.y=lo.y+(hi.y-lo.y)*j/n;b.y=lo.y+(hi.y-lo.y)*(j+1)/n
     if j==n-1:
      axis=0 if name.endswith(('_front','_back')) else 2
      for k in range(4):
       aa=a.copy();bb=b.copy();aa[axis]=a[axis]+(b[axis]-a[axis])*k/4;bb[axis]=a[axis]+(b[axis]-a[axis])*(k+1)/4
       make(e,aa,bb,m,group,suffix=f'_fracture{k}',tile=1,deform='canister')
     else:make(e,a,b,m,group,suffix=f'_connected{j}',tile=1 if b.y>min(5.9,edge-.55) else None,deform='canister')
    return
   make(e,lo,hi,m,group,tile=1 if center.y>min(5.9,edge-.55) else None,deform='canister');return
  if name.startswith('tyre') and 'wheel0_1' in pathstr:removed.append(e['uuid']);return
  make(e,lo,hi,m,group,tile=1 if center.y>1.3 and center.z>1.4 else None)
 def make(e,lo,hi,m,group,suffix='',tile=None,deform=None,fold=None):
  me=xf(Vector(e.get('origin',[0,0,0]))/16,e.get('rotation',[0,0,0]));local=[me@Vector(v) for v in cube(lo,hi)]
  if deform:
   for v in local:
    if deform=='canister':
     if cut_edge is not None and abs(v.y-cut_edge)<1e-5:v.y+=.10*math.sin(v.x*19+v.z*13)+.045*math.sin(v.x*37-v.z*21)
     f=max(0,v.y-5.9);v.x+=.035*f*f*(.7 if v.x>=0 else -1);v.z+=.025*f*f*(-1 if v.z<-2.55 else 1)
    elif deform=='array':v.z+=.035*max(0,v.y-2.35)**2
    elif deform=='oniks_left':
     f=max(0,v.y+3.1);v.x+=.10*f*f*(1 if v.x>.43 else -1);v.z+=.07*f*f*(1 if v.z>0 else -1)
    elif deform=='oniks_right':
     f=max(0,v.y-.9);v.z+=.05*f*f
  if fold is not None:local=[fold@v if v.y>5.200001 else v for v in local]
  pts=[C@m@v for v in local];fs=[];uv=[];mat=1 if tile is not None else 0
  for side,inds in FACE.items():
   f=e.get('faces',{}).get(side)
   if not f or f.get('texture') is None:continue
   a,b,c=[pts[i] for i in inds[:3]]
   if (b-a).cross(c-a).length<1e-10:continue
   fs.append(inds)
   if mat:uv.append(tileuv(tile))
   else:
    u,v,U,V=f['uv'];w=d['resolution']['width'];h=d['resolution']['height'];q=[(U/w,1-V/h),(u/w,1-V/h),(u/w,1-v/h),(U/w,1-v/h)];turn=int(f.get('rotation',0)//90)%4;uv.append(q[turn:]+q[:turn])
  if fs:out.append(record(e['name']+suffix,pts,fs,uv,mat,group,e['uuid']))
 def walk(gs,parent=Matrix.Identity(4),path=[]):
  for g in gs:
   if isinstance(g,str):emit(es[g],parent,path);continue
   name=g['name'];p=Vector(g.get('origin',[0,0,0]))/16;r=list(g.get('rotation',[0,0,0]))
   if wreck and name=='erector':r=[90,0,0]
   if wreck and name=='face':r=[72,0,0]
   walk(g.get('children',[]),parent@xf(p,r),path+[name])
 walk(d['outliner'])
 if wreck and radar:
  fallen=[r for r in out if r['group']=='fallen_array_section']
  R=rot((18,0,-18));points=[R@Vector(v) for r in fallen for v in r['pts']]
  mn=Vector([min(v[a] for v in points) for a in range(3)]);mx=Vector([max(v[a] for v in points) for a in range(3)])
  delta=Vector((-3.45-(mn.x+mx.x)/2,.5-(mn.y+mx.y)/2,-mn.z))
  for r in fallen:r['pts']=[tuple(R@Vector(v)+delta) for v in r['pts']]
 if wreck and oniks:
  # Detached RIGHT_TUBE is moved as one rigid body, then settled on the ground.
  fallen=[r for r in out if r['group']=='fallen_right_tube'];R=rot((0,90,12));pts=[R@Vector(v) for r in fallen for v in r['pts']]
  mn=Vector([min(v[a] for v in pts) for a in range(3)]);mx=Vector([max(v[a] for v in pts) for a in range(3)])
  delta=Vector((.55-mn.x,-1.8-(mn.y+mx.y)/2,-4.9-mn.z))
  for r in fallen:r['pts']=[tuple(R@Vector(v)+delta) for v in r['pts']]
 if wreck and not radar and not oniks:
  # Real source end covers lie flat on the terrain instead of hovering at the mouth.
  for i,(e,a,b) in enumerate(debris[:4]):
   before=len(out);make(e,a,b,Matrix.Identity(4),'fallen_covers',tile=1)
   rec=out[-1];center=sum((Vector(v) for v in rec['pts']),Vector())/8;R=rot((0,0,.2+i*.29));rec['pts']=[tuple(R@(Vector(v)-center)+Vector((2.0+i*.19,-2.1+i*.42,0))) for v in rec['pts']];settle([rec],0)
 return out,removed

def settle(records,height):
 low=min(v[2] for r in records for v in r['pts'])
 for r in records:r['pts']=[(x,y,z-low+height) for x,y,z in r['pts']]

def additions(stem):
 out=[];radar=stem=='patriot_radar';oniks=stem=='p800_oniks_twin';ground=-4.9 if oniks else 0
 def add(name,lo,hi,tile=1,group='attached_structure',m=Matrix.Identity(4)):
  rec=boxrec(name,lo,hi,tile,group,m);out.append(rec);return rec
 def beam(name,a,b,width,tile=3,group='attached_structure'):
  a,b=Vector(a),Vector(b);d=b-a;R=d.to_track_quat('Y','Z').to_matrix().to_4x4();M=Matrix.Translation(a)@R
  return add(name,(-width/2,0,-width/2),(width/2,d.length,width/2),tile,group,M)
 def sheet(name,points,thick=.035,tile=1,group='torn_skin'):
  # Two joined triangle prisms, all visible surfaces <= four vertices for Blockbench.
  for i,tri in enumerate([(0,1,2),(0,2,3)]):
   a,b,c=[Vector(points[k]) for k in tri];n=(b-a).cross(c-a).normalized()*thick
   verts=[C@v for v in [a,b,c,a+n,b+n,c+n]];faces=[[2,1,0],[3,4,5],[0,1,4,3],[1,2,5,4],[2,0,3,5]]
   out.append(record(name+str(i),verts,faces,[tileuv(tile)[:len(f)] for f in faces],1,group))
 if radar:
  # Cabin remains a supported shell; one front/right corner opens, rear roof remains.
  add('cabin_floor',(-1.28,1.20,-1.05),(1.28,1.28,3.08),1,'cabin_shell')
  add('cabin_port',(-1.28,1.28,-1.05),(-1.21,3.32,3.08),0,'cabin_shell')
  add('cabin_rear',(-1.28,1.28,3.0),(1.28,3.32,3.08),0,'cabin_shell')
  add('cabin_right_rear',(1.21,1.28,1.12),(1.28,3.32,3.08),0,'cabin_shell')
  add('cabin_right_sill',(1.21,1.28,-1.05),(1.28,1.97,1.12),1,'cabin_shell')
  add('cabin_front_left',(-1.28,1.28,-1.05),(.05,3.32,-.98),0,'cabin_shell')
  add('cabin_front_sill',(.05,1.28,-1.05),(1.28,1.97,-.98),1,'cabin_shell')
  add('rear_roof',(-1.34,3.32,1.12),(1.34,3.40,3.14),0,'cabin_shell')
  # Hinge line at z=1.12 lies on both sidewalls; other edge droops into the cabin.
  sheet('collapsed_roof',[(-1.21,3.32,1.12),(1.21,3.32,1.12),(1.05,2.19,-.66),(-1.17,2.45,-.98)],.045,1,'folded_roof')
  for x in [-1.22,1.22]:beam('roof_attached_fold'+str(x),(x,3.32,1.12),(x*.93,2.34,-.8),.065,3,'folded_roof')
  # Jagged but attached edge petals start exactly at the surviving side sill.
  for i in range(4):
   z=-.95+i*.46
   sheet('side_torn_edge'+str(i),[(1.23,1.96,z),(1.23,1.96,z+.40),(1.50,2.10,z+.34),(1.37,2.34,z+.07)],.025,1,'cabin_shell')
  H=xf((0,1.15,-2.5),(72,0,0))
  add('array_lower_back',(-1.38,1.15,-2.43),(1.38,2.80,-2.31),1,'array_frame',H)
  for x in [-1.34,1.27]:add('array_lower_stile'+str(x),(x,1.15,-2.34),(x+.07,2.78,-2.19),3,'array_frame',H)
  add('array_fracture_cross',(-1.30,2.73,-2.34),(1.30,2.80,-2.18),3,'array_frame',H)
  # Fallen original-sized panel on the cabin floor, no intact display-rack interior.
  r=add('collapsed_inner_panel',(-.60,1.28,-.35),(.65,1.32,.86),1,'cabin_debris',xf((0,1.3,.3),(4,14,0)));settle([r],1.28)
 elif not oniks:
  # Both failed actuators remain at their original lower pin, with their tips on deck.
  for i,x in enumerate([-.7,.7]):
   beam('failed_ram_lower'+str(i),(x,1.40,2.30),(x,1.43,1.42),.12,1,'failed_actuators')
   beam('failed_ram_rod'+str(i),(x,1.43,1.42),(x*1.09,1.40,.74),.055,3,'failed_actuators')
  # The collapsed common cradle is supported by its surviving pivot and deck saddles.
  for x in [-1.24,1.24]:add('deck_contact_saddle'+str(x),(x-.08,1.31,.8),(x+.08,1.50,1.15),1,'cradle_support')
  # Torn sheet roots share the common fracture, not individually floating upper halves.
 else:
  # Cradle stumps connect to the original base; the other tube lies on terrain.
  for x in [-.85,.85]:
   beam('cradle_broken_brace'+str(x),(x,-4.55,-.48),(x,-2.85,-.48),.09,1,'cradle_stump')
 # Few broad fallen skins in a local fan, with exact contact at ground, not evenly scattered confetti.
 specs=[(2.0,-.9,.60,1.15,17),(2.5,.4,.42,.82,-22),(1.8,1.5,.35,.66,36),(-1.8,.9,.42,.75,-12)] if not oniks else [(-1.9,-.4,.60,1.1,12),(-2.1,1.3,.48,.90,-19),(1.9,1.7,.36,.60,22)]
 for i,(x,z,w,l,angle) in enumerate(specs):
  before=len(out)
  # Folded skin with a low ridge, open thickness and an unmistakable ground contact.
  sheet('fallen_skin_'+str(i),[(x-w/2,ground,z-l/2),(x+w/2,ground,z-l/2),(x+w*.45,ground+.10,z+l/2),(x-w*.35,ground+.045,z+l/2)],.025,1,'ground_skins')
  cluster=out[before:];R=C@xf((x,ground,z),(0,angle,0))@C.inverted()
  for r in cluster:r['pts']=[tuple(R@Vector(v)) for v in r['pts']]
  settle(cluster,ground)
 return out

def material(name,path,dark=False):
 im=bpy.data.images.load(str(path),check_existing=True);im.pack();m=bpy.data.materials.new(name);m.use_nodes=True;n=m.node_tree.nodes.new('ShaderNodeTexImage');n.image=im;n.interpolation='Closest';b=m.node_tree.nodes.get('Principled BSDF');b.inputs['Roughness'].default_value=.94 if dark else .75
 if dark:
  mix=m.node_tree.nodes.new('ShaderNodeMixRGB');mix.blend_type='MULTIPLY';mix.inputs[0].default_value=1;mix.inputs[2].default_value=(.68,.69,.67,1);m.node_tree.links.new(n.outputs['Color'],mix.inputs[1]);m.node_tree.links.new(mix.outputs[0],b.inputs['Base Color'])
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
 scene=bpy.context.scene;scene.render.engine='CYCLES';scene.cycles.samples=32;scene.cycles.use_denoising=False;scene.render.resolution_x=1600;scene.render.resolution_y=1100;scene.render.resolution_percentage=100;scene.world.color=(.2,.2,.2);scene.view_settings.view_transform='AgX'
 fm=bpy.data.materials.new('studio_floor');fm.diffuse_color=(.045,.061,.065,1);bpy.ops.mesh.primitive_plane_add(size=200,location=(0,0,GROUND-.01));floor=bpy.context.object;floor.name='STUDIO_floor';floor.data.materials.append(fm)
 for name,pos,power,size,col in [('key',(1,4,12),2200,8,(1,.94,.84)),('fill',(-7,2,7),1700,7,(.78,.86,1)),('rim',(3,-7,9),2100,6,(1,.82,.65))]:
  bpy.ops.object.light_add(type='AREA',location=pos);o=bpy.context.object;o.name='STUDIO_'+name;o.data.energy=power;o.data.shape='DISK';o.data.size=size;o.data.color=col;o.rotation_euler=(Vector((0,0,1.7))-o.location).to_track_quat('-Z','Y').to_euler()
 bpy.ops.object.camera_add();cam=bpy.context.object;cam.name='STUDIO_camera';cam.data.type='ORTHO';scene.camera=cam
 return scene,cam

def render(scene,cam,name,radar,alt=False):
 cam.location=(10,11,8.5) if radar else (11,-13,9)
 if alt:cam.location=(-9,-11,7) if radar else (-12,10,8)
 target=Vector((0,-.1,2.25 if radar else 2.9));
 if CURRENT=='p800_oniks_twin':target=Vector((2.8,-.4,-.1));cam.location=(-12,14,8) if alt else (13,-16,9)
 cam.rotation_euler=(target-cam.location).to_track_quat('-Z','Y').to_euler();cam.data.ortho_scale=11.7 if radar else 14.5
 if CURRENT=='p800_oniks_twin':cam.data.ortho_scale=21.0
 scene.render.filepath=str(P/'previews'/(name+'.png'));bpy.ops.render.render(write_still=True)

for stem in IDS:
 if ONLY and stem not in ONLY:continue
 CURRENT=stem;GROUND=-4.9 if stem=='p800_oniks_twin' else 0
 bpy.ops.object.select_all(action='SELECT');bpy.ops.object.delete(use_global=False)
 d=json.loads((P/'source'/(stem+'.bbmodel')).read_text());normal,_=source_records(d,stem);wreck,removed=source_records(d,stem,True);wreck+=additions(stem)
 # Archive the actual meshes before renderer aggregation; one editable element per piece.
 save_bb(stem,wreck)
 mats=[material(stem+'_source',P/'source'/(stem+'.png')),material('wreck_palette',P/'wreck_atlas.png')];intact=make_objects(normal,mats);export_glb(stem+'_intact',intact)
 scene,cam=studio()
 if not ONLY or not (P/'previews'/(stem+'_intact.png')).exists():render(scene,cam,stem+'_intact',stem=='patriot_radar')
 for o in intact:bpy.data.objects.remove(o,do_unlink=True)
 mats=[material(stem+'_scorched',P/'source'/(stem+'.png'),True),material('wreck_palette_final',P/'wreck_atlas.png')];obs=make_objects(wreck,mats);export_glb(stem+'_destroyed',obs)
 bpy.ops.wm.obj_export(filepath=str(P/(stem+'_destroyed.obj')),export_selected_objects=True,export_materials=True,forward_axis='NEGATIVE_Z',up_axis='Y')
 render(scene,cam,stem+'_destroyed',stem=='patriot_radar');render(scene,cam,stem+'_destroyed_rear',stem=='patriot_radar',True)
 bpy.ops.wm.save_as_mainfile(filepath=str(P/(stem+'_destroyed.blend')),compress=True)
 points=[Vector(v) for r in wreck for v in r['pts']];bounds=[[min(v[a] for v in points) for a in range(3)],[max(v[a] for v in points) for a in range(3)]]
 checks={'finite_vertices':all(math.isfinite(x) for v in points for x in v),'uv_in_bounds':all(0<=x<=1 for r in wreck for uv in r['uv'] for pair in uv for x in pair),'positive_scale':all(x>0 for o in obs for x in o.scale),'nonzero_faces':all(p.area>1e-10 for o in obs for p in o.data.polygons),'no_live_missiles':not any(r['name'].startswith('missile') for r in wreck),'original_ground_anchor_retained':bounds[0][2]>=GROUND-.09}
 assert all(checks.values()),(stem,checks,bounds)
 REPORT[stem]={'source_elements':len(d['elements']),'retained_source_elements':len(set(r['source'] for r in wreck if r['source'])),'removed_source_elements':len(set(removed)-{r['source'] for r in wreck if r['source']}),'wreck_editable_meshes':len(wreck),'render_groups':len(obs),'triangles':sum(len(f)-2 for r in wreck for f in r['faces']),'bounds_blender':bounds,'checks':checks}
 CONTRACT[stem]={'intact':stem+'_intact.glb','wreck':stem+'_destroyed.glb','blockbench':stem+'_destroyed.bbmodel','source':str(Path('source')/(stem+'.bbmodel')),'coordinates':'same original BB origin and units; Blender (x,-z,y)/16; GLB and BB +Y up','game_registration':'NOT_IMPLEMENTED','texture_notes':'GLB source atlas is additionally darkened by a material multiply; BBModel retains the original source atlas plus the new burned palette','debris_included':True,'ground_y':GROUND,'revision':4,'visual_style':'heavy destruction with large silhouette changes and restrained soot textures','damage_design':'collapsed shared cradle; stepped canister loss; broken radar upper half on ground; short coastal stump and grounded fallen tube; artistic static damage, not blast simulation'}
 print('WRECK_REPORT',stem,json.dumps(REPORT[stem]),flush=True)
(P/'validation.json').write_text(json.dumps(REPORT,indent=2));(P/'asset_contract.json').write_text(json.dumps(CONTRACT,indent=2))
# OBJ MTL cannot represent MixRGB; restore atlas plus equivalent Kd multiply.
import runpy
runpy.run_path(str(P/'fix_obj_materials.py'),run_name='__main__')
