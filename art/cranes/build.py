"""Original Java block art kit. No third-party meshes; opaque 16px textures."""
from pathlib import Path
import json, math, uuid, base64, copy
import numpy as np
from PIL import Image,ImageDraw
R=Path(__file__).resolve().parent
MODELS=R/'assets/radaraddon/models/block';TEX=R/'assets/radaraddon/textures/block';BB=R/'blockbench'
for p in [MODELS,TEX,BB,R/'preview']:p.mkdir(parents=True,exist_ok=True)
palette={'crane_yellow':('#d6a52d','#edbd40','#b78122'),'crane_steel':('#687278','#7b8588','#59666b'),'crane_dark':('#303c43','#4b5860','#212d32'),'crane_white':('#cbd2cb','#e5e8df','#a1b1b0'),'crane_glass':('#396879','#6b96a1','#244956'),'crane_concrete':('#919087','#b0afa5','#73766f'),'crane_wood':('#7d5c3f','#a37e50','#584631'),'cargo_blue':('#416778','#658594','#2d4c5b'),'cargo_red':('#984d3c','#b3674c','#6d3d36'),'crane_warning':('#d6a52d','#29363c','#a47d22'),'crane_cable':('#546066','#9ba5a1','#303b42')}
for name,cols in palette.items():
    im=Image.new('RGBA',(16,16),cols[0]);d=ImageDraw.Draw(im)
    if name=='crane_warning':
        for y in range(16):
            for x in range(16):d.point((x,y),fill=cols[1]if (x+y)%10<4 else cols[0])
    elif name=='crane_cable':
        for y in range(16):
            for x in range(16):d.point((x,y),fill=cols[1]if (x-y)%4==0 else cols[2]if (x-y)%4==2 else cols[0])
    elif name=='crane_glass':
        d.rectangle((1,1,14,2),fill=cols[1]);d.line((2,12,10,4),fill=cols[1],width=2);d.rectangle((0,14,15,15),fill=cols[2])
    else:
        d.line((0,0,15,0),fill=cols[1]);d.line((0,15,15,15),fill=cols[2])
        for i in range(6):
            x=(i*7+3)%15;y=(i*5+2)%14+1;d.rectangle((x,y,min(15,x+(5 if name=='crane_wood'else 1)),y),fill=cols[1 if i%3 else 2])
    im.save(TEX/(name+'.png'))

faces=('north','east','south','west','up','down');all_models={};contracts={}
def cube(a,b,texture='body',rotation=None,origin=(8,8,8),face_tex=None,name='part'):
    sx,sy,sz=[b[i]-a[i]for i in range(3)]
    uv_sizes={'north':(sx,sy),'south':(sx,sy),'east':(sz,sy),'west':(sz,sy),'up':(sx,sz),'down':(sx,sz)}
    e={'name':name,'from':list(a),'to':list(b),'faces':{f:{'uv':[0,0,min(16,uv_sizes[f][0]),min(16,uv_sizes[f][1])],'texture':'#'+(face_tex or {}).get(f,texture)}for f in faces}}
    if rotation:e['rotation']={'origin':list(origin),'axis':rotation[0],'angle':rotation[1],'rescale':False}
    return e
def C(es,a,b,t='body',**kw):es.append(cube(a,b,t,**kw))
def common(body='crane_yellow'):
    return {'body':body,'steel':'crane_steel','dark':'crane_dark','white':'crane_white','glass':'crane_glass','warning':'crane_warning','concrete':'crane_concrete','wood':'crane_wood','cable':'crane_cable'}
def save(name,es,body='crane_yellow',contract=None):
    # Separate coincident shell/detail planes by subpixel offsets to avoid z-fighting.
    es=copy.deepcopy(es)
    for i,e in enumerate(es):
        eps=.002+i*.00025
        e['from']=[round(v+eps,5) for v in e['from']]
        e['to']=[round(v-eps,5) for v in e['to']]
    # Every block owns a named body PNG; shared steel etc remain common kit assets.
    Image.open(TEX/(body+'.png')).save(TEX/(name+'.png'))
    tex=common(name);m={'credit':'Original radaraddon crane art','ambientocclusion':True,'textures':{k:'radaraddon:block/'+v for k,v in tex.items()},'elements':es,
      'display':{'gui':{'rotation':[30,225,0],'translation':[0,0,0],'scale':[.7,.7,.7]},'fixed':{'rotation':[0,0,0],'translation':[0,0,0],'scale':[.6,.6,.6]}}}
    (MODELS/(name+'.json')).write_text(json.dumps(m,indent=2),encoding='utf8');all_models[name]=m
    ids={k:i for i,k in enumerate(tex)}
    textures=[{'name':v+'.png','id':str(ids[k]),'uuid':str(uuid.uuid5(uuid.NAMESPACE_URL,name+'/'+k)),'width':16,'height':16,'uv_width':16,'uv_height':16,'source':'data:image/png;base64,'+base64.b64encode((TEX/(v+'.png')).read_bytes()).decode()}for k,v in tex.items()]
    elements=[]
    for i,e in enumerate(es):
        be=copy.deepcopy(e);be['uuid']=str(uuid.uuid5(uuid.NAMESPACE_URL,name+'/'+str(i)));be['type']='cube';be['box_uv']=False;be['autouv']=0
        rot=be.pop('rotation',None);be['origin']=rot['origin']if rot else[8,8,8];be['rotation']=[0,0,0]
        if rot:be['rotation']['xyz'.index(rot['axis'])]=rot['angle']
        for f in be['faces'].values():f['texture']=ids[f['texture'][1:]]
        elements.append(be)
    doc={'meta':{'format_version':'4.10','model_format':'java_block','box_uv':False},'name':name,'model_identifier':name,'resolution':{'width':16,'height':16},'elements':elements,'outliner':[e['uuid']for e in elements],'textures':textures}
    (BB/(name+'.bbmodel')).write_text(json.dumps(doc,separators=(',',':')),encoding='utf8')
    contracts[name]={'origin_px':[8,8,8],'block_bounds_px':[0,16],'native_orientation':contract or {},'geometry_bounds_px':[np.min([e['from']for e in es],axis=0).tolist(),np.max([e['to']for e in es],axis=0).tolist()]}

e=[]
# Drive: portal frame, track wheels, motor and DOWN attachment. North arrow.
for x in (1,13):
    C(e,(x,2,1),(x+2,14,15),'dark',name='side_frame')
    for z in (3,11):
        C(e,(x-.5,7,z-1.5),(x+2.5,11,z+1.5),'steel',name='track_roller')
        C(e,(x-.7,8,z-.6),(x+2.7,10,z+.6),'dark',name='roller_axle')
C(e,(2,3,2),(14,5,14),'body');C(e,(3,12,2),(13,14,14),'body')
C(e,(3,6,6),(10,11,12),'steel',name='motor');C(e,(2,7,7),(3.1,10,11),'dark')
for z in (7,8.5,10):C(e,(4,6.5,z),(9.5,11.5,z+.35),'dark')
C(e,(10,6,7),(13,11,12),'body',name='gearbox')
C(e,(5,0,5),(11,3,11),'steel',name='down_attachment');C(e,(6,0,6),(10,1,10),'dark',name='cable_exit')
C(e,(3,3.5,14.03),(13,4.5,14.15),'warning');C(e,(6.8,14.05,5),(9.2,14.3,11),'white')
for i in range(3):C(e,(5+i,14.05,3+i),(11-i,14.3,4+i),'white',name='north_arrow')
save('crane_trolley_drive',e,contract={'attachment':'DOWN','attachment_px':[8,0,8],'travel':'NORTH (-Z)','arrow':'top points -Z','allowed_state_rotations':{'x':[0,180],'y':[0,90,180,270]}})

e=[]
for x in (1,13):C(e,(x,3,1),(x+2,13,15),'body',name='drum_support')
C(e,(1,13,1),(15,16,15),'dark',name='mount_frame');C(e,(3,5,4),(13,12,12),'cable',name='wound_drum')
for x in (2.7,12.2):
    C(e,(x,4,3),(x+1.1,13,13),'steel',name='drum_flange')
    C(e,(x-.05,5,2.5),(x+1.15,12,13.5),'steel')
for x in (4,5.5,7,8.5,10,11.5):C(e,(x,4.85,3.85),(x+.28,12.15,12.15),'cable',name='wire_winding')
C(e,(3,6,12.4),(8,11,15),'dark',name='hoist_motor');C(e,(5,1,5),(11,4,11),'body',name='guide_block')
C(e,(6.5,0,6.5),(9.5,2,9.5),'steel',name='down_cable_exit');C(e,(3,13.2,15.02),(13,15.3,15.18),'warning')
save('crane_hoist',e,contract={'attachment':'DOWN','attachment_px':[8,0,8],'travel':'DOWN (-Y)','six_way_x_y_rotation_only':True})

e=[]
C(e,(3,8,4),(13,14,12),'body',name='pulley_housing');C(e,(3.04,8.04,3.8),(12.96,13.96,4.2),'warning');C(e,(3.04,8.04,11.8),(12.96,13.96,12.2),'warning')
for x in (5,10):
    C(e,(x,9,3.55),(x+1,13,3.75),'dark');C(e,(x,9,12.25),(x+1,13,12.45),'dark')
C(e,(7,14,7),(9,16,9),'steel',name='top_cable_attachment');C(e,(6,5,6),(10,8,10),'steel',name='swivel')
C(e,(6.6,-1,6.6),(9,5,9.4),'dark',name='hook_stem');C(e,(7,-3,6.6),(11.5,-.8,9.4),'steel',name='hook_bowl')
C(e,(10.8,-1.5,6.6),(13,1.7,9.4),'steel',name='hook_tip');C(e,(11.5,1.4,6.9),(12.8,2.5,9.1),'dark')
C(e,(9,2.5,7.6),(12,3.0,8.4),'steel',rotation=('z',-22.5),origin=(9,2.7,8),name='safety_latch')
save('crane_hook',e,contract={'hook_direction':'DOWN','cable_attachment_px':[8,16,8],'native_front':'NORTH (-Z)','horizontal_facing':True})

e=[]
for x in (1,13.5):
 for z in (1,13.5):C(e,(x,0,z),(x+1.5,16,z+1.5),'body',name='corner_chord')
for y in (0,14.8):
 for z in (1,13.6):C(e,(1,y,z),(15,y+1.2,z+1.4),'body')
 for x in (1,13.6):C(e,(x,y,1),(x+1.4,y+1.2,15),'body')
for z in (1.7,14.3):
 for angle in (-45,45):C(e,(7.55,-.3,z-.35),(8.45,16.3,z+.35),'body',rotation=('z',angle),origin=(8,8,z),name='diagonal_brace')
for x in (1.7,14.3):
 for angle in (-45,45):C(e,(x-.35,-.3,7.55),(x+.35,16.3,8.45),'body',rotation=('x',angle),origin=(x,8,8),name='diagonal_brace')
save('crane_lattice',e,contract={'axis':'Y','axis_variants':{'y':{'x':0,'y':0},'x':{'x':90,'y':90},'z':{'x':90,'y':0}}})

e=[]
for x in (2,13):C(e,(x,1,0),(x+1,3,16),'body')
for x in (2,13):C(e,(x,7,-.4),(x+1,8,16.4),'body',rotation=('x',22.5),origin=(8,7,8),name='taper_chord')
for z,h in ((1,11),(8,8),(14,5)):
 for x in (2,13):C(e,(x,2,z),(x+1,h,z+1),'body')
 C(e,(2,h-1,z),(14,h,z+1),'body')
C(e,(5,2,14),(11,6,16),'steel',name='tip_sheave');save('crane_lattice_tip',e,contract={'tip_direction':'SOUTH (+Z)','horizontal_facing':True})

e=[];C(e,(.3,0,.3),(15.7,15.5,15.7),'body');C(e,(0,1,0),(16,3,16),'warning');C(e,(0,13,0),(16,15,16),'steel')
for x in (3,11):C(e,(x,15.5,6),(x+2,16,10),'dark')
save('crane_counterweight',e,'crane_concrete',{'orientation':'none','stackable':True})

e=[];C(e,(0,0,0),(16,2,16),'dark');C(e,(0,2,0),(16,5,16),'body');C(e,(0,14,0),(16,16,16),'body')
for x in (0,14.5):
 for z in (0,14.5):C(e,(x,4,z),(x+1.5,14,z+1.5),'body')
C(e,(1.5,5,.25),(14.5,14,1),'glass',name='front_opaque_glass');C(e,(.25,5,1.5),(1,14,14.5),'glass');C(e,(15,5,1.5),(15.75,14,14.5),'glass')
C(e,(1.5,5,15),(14.5,14,15.75),'glass');C(e,(7.5,5,0),(8.5,14,1.2),'body');C(e,(14.7,4,8),(16,14,9),'body');C(e,(15.8,7.5,10),(16,9,12),'dark')
C(e,(3,6,.1),(3.4,11,.3),'dark',rotation=('z',22.5),origin=(3.2,6,.2),name='wiper');save('crane_cab',e,'crane_white',{'front':'NORTH (-Z)','horizontal_facing':True,'glass':'opaque'})

e=[];C(e,(0,4,1),(16,12,15),'body',name='box_web')
for y in (3,12):C(e,(0,y,0),(16,y+1,16),'body',name='flange')
for z in (.8,14.9):
 for x in (1,8,14):C(e,(x,4,z),(x+.55,12,z+.3),'steel',name='stiffener')
C(e,(0,4,15.22),(16,6,15.4),'warning');save('crane_girder',e,contract={'axis':'X','axis_variants':{'x':{'y':0},'z':{'y':90}}})

e=[];C(e,(3,0,3),(13,16,13),'body')
for x in (2,13):C(e,(x,0,2),(x+1,16,14),'steel')
for y in (1,14):C(e,(2,y,2),(14,y+1,14),'body')
C(e,(3,1,2.8),(13,5,3),'warning');save('crane_leg',e,contract={'axis':'Y'})

e=[]
for x in (2,10):C(e,(x,0,0),(x+3,1.2,16),'wood',name='sleeper')
C(e,(0,1.2,6),(16,1.7,10),'steel');C(e,(0,1.7,7.2),(16,2.8,8.8),'dark');C(e,(0,2.8,6.6),(16,3.6,9.4),'steel',name='rail_head')
for x in (2.6,10.6):
 for z in (5,10):C(e,(x,1.2,z),(x+1.1,2,z+1),'dark')
save('crane_rail',e,'crane_steel',{'axis':'X','height_px':3.6,'axis_variants':{'x':{'y':0},'z':{'y':90}}})

# Container modules are one-block panels. Outward face NORTH. No complete hidden cube.
for kind in ('side','door','corner','roof','floor'):
 e=[]
 if kind in ('side','door'):
  C(e,(0,0,14),(16,16,16),'body',name='panel_skin')
  for x in range(1,16,3):C(e,(x,1,13.4),(min(16,x+1.3),15,14.1),'body',name='corrugation')
  for y in (0,15):C(e,(0,y,13),(16,y+1,16),'steel',name='panel_frame')
  if kind=='door':
   C(e,(7.7,0,13.1),(8.3,16,14),'dark',name='door_seam')
   for x in (3.5,12):
    C(e,(x,1,12.7),(x+.45,15,13.2),'steel',name='locking_bar')
    for y in (2,8,13):C(e,(x-.3,y,12.5),(x+.75,y+.6,13.5),'dark')
    C(e,(x,6,12.3),(x+2,6.5,12.8),'steel',name='locking_handle')
 else:
  if kind=='corner':
   C(e,(0,0,13),(3,16,16),'steel');C(e,(0,0,0),(2,16,16),'body')
   for y in (0,13):
    C(e,(0,y,12),(4,y+3,16),'steel');C(e,(1,y+.8,11.9),(2.7,y+2.2,12.05),'dark',name='corner_socket')
  else:
   y=14 if kind=='roof'else 0;C(e,(0,y,0),(16,y+2,16),'body'if kind=='roof'else'wood')
   if kind=='roof':
    for x in range(1,16,3):C(e,(x,15.8,0),(x+1,16,16),'body')
 save('cargo_container_'+kind,e,'cargo_blue',{'outward_face':'NORTH (-Z)'if kind in ('side','door','corner')else'UP'if kind=='roof'else'DOWN','horizontal_facing':True,'module_size_blocks':[1,1,1],'panel_plane':'south edge; rotate around block center','door_note':'decorative panel, no hinge animation'})

(R/'mount_contract.json').write_text(json.dumps({'units':'16 model pixels = 1 block','rotation_origin_px':[8,8,8],'server_cable_start_note':'Current runtime uses block center [8,8,8]; the visual outlet is on DOWN boundary. Renderer may terminate within housing without changing movement semantics.','models':contracts},indent=2),encoding='utf8')
(R/'preview/models.json').write_text(json.dumps(all_models),encoding='utf8')
validation=[]
for name,m in all_models.items():
 errors=[];world=[]
 for i,e in enumerate(m['elements']):
  a=np.array(e['from']);b=np.array(e['to'])
  if not np.all(b>a):errors.append(f'{i}: nonpositive volume')
  if np.any(a< -16)or np.any(b>32):errors.append(f'{i}: coordinate bounds')
  if set(e['faces'])!=set(faces):errors.append(f'{i}: missing face')
  for f in e['faces'].values():
   if len(f['uv'])!=4 or min(f['uv'])<0 or max(f['uv'])>16:errors.append(f'{i}: uv')
   if f['texture'][1:]not in m['textures']:errors.append(f'{i}: missing texture')
  if 'rotation'in e and e['rotation']['angle']not in (-45,-22.5,0,22.5,45):errors.append(f'{i}: Java rotation')
 for tex in m['textures'].values():
  p=TEX/(tex.split('/')[-1]+'.png');im=Image.open(p)
  if im.size!=(16,16)or im.getextrema()[3]!=(255,255):errors.append('texture dimensions/alpha')
 validation.append({'id':name,'elements':len(m['elements']),'positive_volume':not errors,'six_faces':True,'opaque_16px':True,'errors':errors})
assert not any(v['errors']for v in validation),validation
(R/'validation.json').write_text(json.dumps(validation,indent=2),encoding='utf8')
print(json.dumps({'models':len(all_models),'elements':sum(len(m['elements'])for m in all_models.values()),'errors':0}))
