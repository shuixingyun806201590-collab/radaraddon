"""Original Sapfir-23 inspired Minecraft prop. Run with Python + Pillow + numpy.
Visual model only: proportions are game art, not a technical reconstruction.
"""
from pathlib import Path
import json, math, uuid, base64, struct, hashlib
import numpy as np
from PIL import Image, ImageDraw

ROOT=Path(__file__).resolve().parent
AT=256
atlas=Image.new('RGBA',(AT,AT),(52,61,60,255))
draw=ImageDraw.Draw(atlas)
# Four functional tones, original colors. Sixteen pixels per block on broad faces.
pal={
 'sage':[(68,91,82),(100,128,110),(132,157,132),(161,182,152)],
 'canvas':[(109,115,100),(150,155,134),(181,186,161),(205,210,184)],
 'teal':[(40,69,64),(61,102,93),(82,133,119),(113,159,140)],
 'steel':[(62,72,76),(105,118,122),(149,163,165),(183,195,193)],
 'dark':[(31,40,40),(43,54,54),(60,72,70),(85,96,87)],
 'ochre':[(91,73,43),(138,113,62),(181,153,86),(207,184,112)],
 'cable':[(73,72,56),(106,106,80),(139,139,105),(168,165,127)],
 'blue':[(34,59,67),(47,80,90),(64,105,117),(93,133,141)],
 'red':[(88,55,46),(126,77,61),(156,99,79),(180,128,103)]}
tiles={}; nextslot=0
def tile(name,kind,mode='plain'):
 global nextslot
 x=(nextslot%8)*32;y=(nextslot//8)*32;nextslot+=1
 c=pal[kind]; draw.rectangle((x,y,x+31,y+31),fill=c[2])
 # Sparse squared paint and local shadow; deliberately no full-length black seams.
 for xx,yy,ww,hh,t in [(2,3,3,2,1),(23,21,4,3,1),(18,5,3,2,3),(6,25,2,3,1)]:
  col=tuple(round(c[2][k]*.70+c[t][k]*.30) for k in range(3))
  draw.rectangle((x+xx,y+yy,x+xx+ww,y+yy+hh),fill=col)
 if mode=='panel':
  draw.rectangle((x+1,y+1,x+12,y+1),fill=c[3])
  for xx,yy in [(2,2),(26,2),(2,26),(26,26)]:
   draw.rectangle((x+xx,y+yy,x+xx+1,y+yy+1),fill=c[0]);draw.point((x+xx,y+yy),fill=c[3])
  draw.rectangle((x+10,y+24,x+23,y+25),fill=c[1])
 if mode=='vent':
  for yy in [2,4,6]:
   draw.point((x+2,y+yy),fill=c[0]);draw.point((x+3,y+yy),fill=c[1])
  for yy in [6,11,16]:
   for xx in [5,10,15,20]:
    draw.rectangle((x+xx,y+yy,x+xx+1,y+yy+2),fill=c[0]);draw.point((x+xx,y+yy+3),fill=c[3])
 if mode=='canvas':
  for xx,yy in [(4,6),(12,22),(24,13)]:
   draw.rectangle((x+xx,y+yy,x+xx+3,y+yy+1),fill=tuple((c[1][k]+c[2][k]*2)//3 for k in range(3)))
 if mode=='front':
  # Own graphic ID, no attempt at copying unreadable Cyrillic maintenance instructions.
  rc=pal['red'][2]
  for yy,rows in [(9,[[2,3,6,7,10,11,14,15],[2,5,6,10,13,14],[2,3,5,6,7,10,11,13,14,15]])]:
   for dy,row in enumerate(rows):
    for xx in row:draw.point((x+7+xx,y+yy+dy),fill=rc)
  for off,glyph in [(0,['111','001','111','100','111']),(4,['111','001','111','001','111'])]:
   for gy,row in enumerate(glyph):
    for gx,cbit in enumerate(row):
     if cbit=='1':draw.point((x+13+off+gx,y+21+gy),fill=rc)
 tiles[name]=(x,y)
for key in pal:tile(key,key)
for key in ['sage','teal','steel','ochre','blue']:tile(key+'_panel',key,'panel')
tile('vent','steel','vent');tile('cloth','canvas','canvas');tile('face','sage','front')
atlas.save(ROOT/'sapfir23-atlas.png')
sample=Image.new('RGB',(960,260),(232,235,225));sd=ImageDraw.Draw(sample)
for i,key in enumerate(['face','cloth','teal_panel','steel_panel','vent','cable']):
 x,y=tiles[key];sample.paste(atlas.crop((x,y,x+32,y+32)).resize((128,128),Image.Resampling.NEAREST),(24+i*156,44));sd.text((24+i*156,186),key,fill=(45,61,56))
sample.save(ROOT/'material-swatches.png')

meshes=[]
def uid(s):return str(uuid.uuid5(uuid.NAMESPACE_URL,'sapfir23-art-v1/'+s))
def add(name,vs,faces,mat,group,uv=None):
 """Outward winding supplied by primitives. UV has uniform pixels/unit scale."""
 fs=[]
 for i,ix in enumerate(faces):
  p=np.array([vs[j] for j in ix],float)
  if uv is not None:coords=uv[i]
  else:
   e=p[1]-p[0];e/=np.linalg.norm(e);n=np.cross(p[1]-p[0],p[2]-p[0]);n/=np.linalg.norm(n);v=np.cross(n,e)
   coords=np.array([[np.dot(a-p[0],e),-np.dot(a-p[0],v)] for a in p]);coords-=coords.min(axis=0);coords+=1
  tx,ty=tiles[mat[i] if isinstance(mat,list) else mat]
  coords=[[round(float(a)+tx,5),round(float(b)+ty,5)] for a,b in coords]
  fs.append({'v':ix,'uv':coords})
 meshes.append({'n':name,'g':group,'v':[[round(float(a),6) for a in v] for v in vs],'f':fs})
def box(name,lo,hi,mat,group='equipment'):
 x,y,z=lo;X,Y,Z=hi
 vs=[[x,y,z],[X,y,z],[X,Y,z],[x,Y,z],[x,y,Z],[X,y,Z],[X,Y,Z],[x,Y,Z]]
 add(name,vs,[[1,0,3,2],[4,5,6,7],[0,4,7,3],[5,1,2,6],[3,7,6,2],[0,1,5,4]],mat,group)
def ring(name,r1,r2,z1,z2,mat,group='frame',cy=14,n=12):
 vs=[]
 for z,r in [(z1,r2),(z2,r2),(z1,r1),(z2,r1)]:
  for i in range(n):a=2*math.pi*(i+.5)/n;vs.append([math.cos(a)*r,cy+math.sin(a)*r,z])
 fs=[]
 for i in range(n):
  j=(i+1)%n;fs += [[i,j,n+j,n+i],[2*n+j,2*n+i,3*n+i,3*n+j],[j,i,2*n+i,2*n+j],[n+i,n+j,3*n+j,3*n+i]]
 add(name,vs,fs,mat,group)
def drum(name,rings,mat,group='equipment',cx=0,cy=14,n=12,front=None):
 vs=[]
 for z,r in rings:
  for i in range(n):a=2*math.pi*(i+.5)/n;vs.append([cx+math.cos(a)*r,cy+math.sin(a)*r,z])
 fs=[];mats=[];uvs=[]
 for k in range(len(rings)-1):
  for i in range(n):
   j=(i+1)%n;ix=[k*n+i,k*n+j,(k+1)*n+j,(k+1)*n+i];fs.append(ix);mats.append(mat)
   w=np.linalg.norm(np.array(vs[ix[1]])-vs[ix[0]]);h=abs(rings[k+1][0]-rings[k][0]);uvs.append([[1,1],[1+w,1],[1+w,1+h],[1,1+h]])
 for k,reverse in [(0,True),(len(rings)-1,False)]:
  ci=len(vs);vs.append([cx,cy,rings[k][0]])
  for i in range(n):
   j=(i+1)%n;ix=[ci,k*n+j,k*n+i] if reverse else [ci,k*n+i,k*n+j];fs.append(ix);mats.append(front if reverse and front else mat)
   uvs.append([[16+(-1 if reverse else 1)*(vs[q][0]-cx),16-(vs[q][1]-cy)] for q in ix])
 add(name,vs,fs,mats,group,uvs)
def beam(name,a,b,width,mat,group='cables'):
 a=np.array(a,float);b=np.array(b,float);v=b-a;v/=np.linalg.norm(v);up=np.array([0,1.,0]) if abs(v[1])<.9 else np.array([1.,0,0]);u=np.cross(v,up);u/=np.linalg.norm(u);w=np.cross(u,v)
 vs=[(c+width/2*(su*u+sw*w)).tolist() for c in [a,b] for su,sw in [(-1,-1),(1,-1),(1,1),(-1,1)]]
 # Correct generic winding by convex-centroid check.
 fs=[[0,1,2,3],[7,6,5,4],[0,4,5,1],[1,5,6,2],[2,6,7,3],[3,7,4,0]];center=(a+b)/2
 for f in fs:
  p=np.array([vs[j] for j in f]);normal=np.cross(p[1]-p[0],p[2]-p[0])
  if np.dot(normal,p.mean(axis=0)-center)<0:f.reverse()
 add(name,vs,fs,mat,group)
def cable(name,path,width=.65,mat='cable'):
 for i in range(len(path)-1):beam(name+'_'+str(i),path[i],path[i+1],width*(.96 if mat=='blue' and i else 1),mat)

# Front sealed antenna module, distinct from the aircraft's nose radome.
drum('front_membrane',[(-19.2,11.3),(-18.65,11.9)],'sage','antenna',front='face')
ring('front_beaded_rim',11.3,12.0,-19.18,-18.61,'canvas','antenna')
drum('faceted_protective_sleeve',[(-18.64,11.9),(-17.9,12.2),(-8,12.2),(-7.1,11.7)],'cloth','antenna')
ring('rear_sleeve_binding',11.65,12.3,-7.1,-6.5,'canvas','antenna')
ring('mounting_ring',10.55,13.15,-5.9,-4.5,'teal','frame')
ring('inner_mount_shadow',9.85,10.6,-5.75,-4.6,'dark','frame')
# Localized blocks fastening the front module to the rear frame.
for i in range(8):
 a=math.pi*(i+.5)/4;x,y=12.35*math.cos(a),14+12.35*math.sin(a)
 box('ring_fastener_'+str(i),(x-.4,y-.4,-6.06),(x+.4,y+.4,-5.84),'steel','frame')
for side in [-1,1]:
 x=side*10.65
 box('side_hinge_'+str(side),(x-1,10,-6.6),(x+1,16.6,-3.4),'steel_panel','frame')
 box('hinge_pin_'+str(side),(x-.6,12.5,-6.76),(x+.6,14,-6.4),'dark','frame')

# Mounting cradle: two short runners and visibly connected cross-members.
for side in [-1,1]:
 x=side*8.8
 box('runner_'+str(side),(x-1.0,2.7,-3.8),(x+1.0,4.0,22.1),'teal','frame')
 box('runner_flange_'+str(side),(x-1.7,2.0,-3.8),(x+1.7,2.7,22.1),'steel','frame')
 for z in [-2.5,18]:
  box('mount_foot_'+str(side)+'_'+str(z),(x-1.8,.8,z),(x+1.8,2,z+3),'dark','frame')
for z in [-3.5,10,20.5]:box('crossmember_'+str(z),(-8.9,3.0,z),(8.9,3.9,z+1.4),'teal','frame')
box('equipment_tray',(-9.2,5,-3.4),(9.2,6.3,21),'steel','frame')
for side in [-1,1]:
 x=side*8.3
 for i,z in enumerate([-2,2,6,10,14,18]):
  box('isolation_pad_'+str(side)+'_'+str(i),(x-.65,4,z),(x+.65,5,z+1.5),'ochre','frame')
 # Short blue bent retaining member, same family as the museum assembly.
 cable('blue_retainer_'+str(side),[(side*10,6.5,0),(side*10,6.5,16),(side*10,9.8,19)],.8,'blue')

# Octagonal exposed equipment shell: no internal radar engineering is modeled.
drum('silver_central_shell',[(-3.8,9.7),(-2.7,10.0),(5.6,9.4),(7.1,8.1)],'steel','equipment',cy=14,n=8)
box('lower_chassis',(-7.5,6.3,-2),(7.5,9.0,19.2),'steel','equipment')
box('rear_cabinet',(-5.6,9.0,7.2),(5.6,19.4,14.7),'steel_panel','equipment')
box('rear_cabinet_top',(-5.9,19.4,7.1),(5.9,20.0,14.8),'steel','equipment')
for side in [-1,1]:
 x=side*7.65
 box('green_side_module_'+str(side),(x-1.5,9.1,9),(x+1.5,17.6,14.8),'teal_panel')
 box('small_connector_box_'+str(side),(x-1.9,11.1,15.1),(x+1.9,15.1,18.4),'steel_panel')
 box('front_vent_'+str(side),(side*7.4-1.8,20.5,-2.5),(side*7.4+1.8,23.2,3.8),'vent')
 # Three readable sockets per side, not a cloud of thin wires.
 for i in range(3):
  z=10+i*2.2
  box('socket_'+str(side)+'_'+str(i),(x-.75,17.6,z),(x+.75,18.35,z+1.2),'dark')
  box('socket_cap_'+str(side)+'_'+str(i),(x-.55,18.35,z+.1),(x+.55,19.05,z+1.1),'steel')
 cable('top_harness_'+str(side),[(side*7.65,18.9,11),(side*7.65,21.0,10),(side*5.8,22,5),(side*5.8,22,-1)],.72,'cable')
 cable('side_harness_'+str(side),[(side*8,10,-3),(side*10.5,9,1),(side*10.5,8.1,10),(side*8,9.4,17)],.82,'cable')
 box('rear_equipment_bracket_'+str(side),(side*6.8-1,6.29,17.8),(side*6.8+1,11.5,20.2),'steel','frame')
box('rear_ochre_module',(-2.7,10,15.2),(2.7,14,19.4),'ochre_panel')
box('rear_service_plate',(-4.0,7.6,20.1),(4.0,11.6,21.0),'steel_panel')
for x in [-2.5,0,2.5]:box('service_socket_'+str(x),(x-.6,8.6,21),(x+.6,9.8,21.5),'dark')
box('equipment_identity',(-2.5,15.5,14.72),(2.5,17.5,14.87),'dark')
for i in range(3):box('id_mark_'+str(i),(-1.9+i*1.3,16,14.88),(-1.2+i*1.3,16.65,14.99),'steel')

# User-approved shape; V1.1 changes only the highlighted mounting base's texture.
from shade_base import apply_base_shadows
apply_base_shadows(ROOT,meshes,atlas)

# Validate primitives: each independent part closed, outward; pairs intentionally join at mounts.
errors=[];triangles=0;bounds=np.array([p for m in meshes for p in m['v']])
for m in meshes:
 edges={};vol=0
 for f in m['f']:
  ix=f['v'];ps=np.array([m['v'][i] for i in ix]);uv=np.array(f['uv'])
  if not np.isfinite(ps).all() or not np.isfinite(uv).all():errors.append(m['n']+':nonfinite')
  if np.any(uv<0) or np.any(uv>AT):errors.append(m['n']+':uv bounds')
  for i,j in zip(ix,ix[1:]+ix[:1]):
   e=tuple(sorted([i,j]));edges[e]=edges.get(e,0)+1
  for i in range(1,len(ix)-1):
   a,b,c=ps[0],ps[i],ps[i+1];triangles+=1
   if np.linalg.norm(np.cross(b-a,c-a))<1e-7:errors.append(m['n']+':degenerate')
   vol+=np.dot(a,np.cross(b,c))/6
 if any(v!=2 for v in edges.values()):errors.append(m['n']+':open edges')
 if vol<=0:errors.append(m['n']+':inverted volume')
assert not errors,errors

encoded='data:image/png;base64,'+base64.b64encode((ROOT/'sapfir23-atlas.png').read_bytes()).decode()
groups=['frame','antenna','equipment','cables']
elements=[]
for m in meshes:
 elements.append({'name':m['n'],'uuid':uid(m['n']),'type':'mesh','origin':[0,0,0],'vertices':{str(i):p for i,p in enumerate(m['v'])},'faces':{str(i):{'vertices':[str(j) for j in f['v']],'uv':{str(j):uv for j,uv in zip(f['v'],f['uv'])},'texture':0} for i,f in enumerate(m['f'])},'visibility':True})
bb={'meta':{'format_version':'4.10','model_format':'free','box_uv':False},'name':'Sapfir-23 / 蓝宝石-23 · V1.1','resolution':{'width':AT,'height':AT},'elements':elements,'outliner':[{'name':g,'uuid':uid('group/'+g),'origin':[0,14,-5.5] if g=='antenna' else [0,0,0],'rotation':[0,0,0],'children':[uid(m['n']) for m in meshes if m['g']==g]} for g in groups],'textures':[{'name':'sapfir23-atlas.png','id':'0','uuid':uid('atlas'),'internal':True,'mode':'bitmap','width':AT,'height':AT,'source':encoded}]}
(ROOT/'Sapfir-23.bbmodel').write_text(json.dumps(bb,ensure_ascii=False,indent=2),encoding='utf-8')

# GLB with one node per editable semantic group, same vertices/UV and embedded PNG.
blob=bytearray();views=[];access=[]
def chunk(b,target=None):
 while len(blob)%4:blob.append(0)
 start=len(blob);blob.extend(b);v={'buffer':0,'byteOffset':start,'byteLength':len(b)}
 if target:v['target']=target
 views.append(v);return len(views)-1
def accessor(a,typ):
 a=np.array(a,dtype='<f4');view=chunk(a.tobytes(),34962);x={'bufferView':view,'componentType':5126,'count':len(a),'type':typ}
 if typ=='VEC3':x.update(min=a.min(axis=0).tolist(),max=a.max(axis=0).tolist())
 access.append(x);return len(access)-1
gm=[];nodes=[]
for g in groups:
 pos=[];norm=[];uv=[]
 for m in meshes:
  if m['g']!=g:continue
  for f in m['f']:
   ps=np.array([m['v'][i] for i in f['v']]);n=np.cross(ps[1]-ps[0],ps[2]-ps[0]);n/=np.linalg.norm(n)
   for j in range(1,len(ps)-1):
    for k in [0,j,j+1]:pos.append(ps[k]/16);norm.append(n);uv.append(np.array(f['uv'][k])/AT)
 gm.append({'name':g,'primitives':[{'attributes':{'POSITION':accessor(pos,'VEC3'),'NORMAL':accessor(norm,'VEC3'),'TEXCOORD_0':accessor(uv,'VEC2')},'material':0}]});nodes.append({'name':g,'mesh':len(gm)-1})
iv=chunk((ROOT/'sapfir23-atlas.png').read_bytes())
gltf={'asset':{'version':'2.0','generator':'Sapfir23 original prop generator'},'scene':0,'scenes':[{'nodes':list(range(len(groups)))}],'nodes':nodes,'meshes':gm,'buffers':[{'byteLength':len(blob)}],'bufferViews':views,'accessors':access,'images':[{'bufferView':iv,'mimeType':'image/png'}],'samplers':[{'magFilter':9728,'minFilter':9728,'wrapS':33071,'wrapT':33071}],'textures':[{'sampler':0,'source':0}],'materials':[{'name':'Original pixel paint','pbrMetallicRoughness':{'baseColorTexture':{'index':0},'metallicFactor':0,'roughnessFactor':1},'doubleSided':False}]}
jb=json.dumps(gltf,separators=(',',':')).encode();jb+=b' '*((-len(jb))%4);blob+=b'\0'*((-len(blob))%4)
(ROOT/'Sapfir-23.glb').write_bytes(struct.pack('<III',0x46546c67,2,12+8+len(jb)+8+len(blob))+struct.pack('<II',len(jb),0x4e4f534a)+jb+struct.pack('<II',len(blob),0x004e4942)+blob)
data={'meshes':meshes,'atlas':encoded,'groups':groups}
(ROOT/'model-data.json').write_text(json.dumps(data,separators=(',',':')),encoding='utf-8')
template=(ROOT/'viewer-template.html').read_text(encoding='utf-8')
(ROOT/'蓝宝石23模型预览.html').write_text(template.replace('__MODEL_DATA__',json.dumps(data,separators=(',',':'))),encoding='utf-8')
report={'parts':len(meshes),'triangles':triangles,'atlas':[AT,AT],'bounds_model_units':[bounds.min(axis=0).tolist(),bounds.max(axis=0).tolist()],'block_dimensions':((bounds.max(axis=0)-bounds.min(axis=0))/16).round(3).tolist(),'offline_checks':{'finite_coordinates':True,'nondegenerate_triangles':True,'closed_individual_meshes':True,'positive_signed_volumes':True,'uv_in_bounds':True},'pending':['Blockbench roundtrip','in-game rendering','user visual approval'],'note':'Intentional mechanical joins exist; geometric checks do not prove absence of all intersections. Display stand and radar internals are not replicated.'}
(ROOT/'validation.json').write_text(json.dumps(report,ensure_ascii=False,indent=2),encoding='utf-8')
from resize_model import resize_assets
report=resize_assets(ROOT)
print(json.dumps(report,ensure_ascii=False))
