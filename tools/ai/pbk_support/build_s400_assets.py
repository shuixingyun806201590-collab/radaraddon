"""S-400 visual asset set. Original cuboid art; no game or real weapon logic.

All dimensions and animation times are artistic choices. Uses the project's
existing BB 4.10 animation convention and textured software renderer read-only.
"""
from pathlib import Path
import argparse
import base64
import copy
import hashlib
import inspect
import io
import json
import math
import subprocess
import uuid
import zipfile
from concurrent.futures import ProcessPoolExecutor

import numpy as np
from PIL import Image, ImageDraw, ImageFont
import build_rgm84_model as core
import build_oniks_launch_animations as animlib
import s400_particle_preview as particles

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT/'docs/ai/assets/s400'
SIZE = 512
S = 16.0
PALETTE = {
    'tube': '#78816a', 'tube_alt': '#727b65', 'ring': '#57634d',
    'cap': '#657155', 'frame': '#3f503e', 'frame_edge': '#58654f',
    'recess': '#202a25', 'metal': '#939d91', 'rubber': '#292e28',
    'label': '#c1c4ac', 'ink': '#404738', 'white': '#cdd5d0',
    'nose': '#7e9299', 'red': '#a34c38', 'blue': '#334f83',
    'fin': '#aab6b3', 'smoke': '#c9cebd', 'smoke_dark': '#939e93',
    'fire': '#f3a84c', 'fire_core': '#fff2bf',
}
SPEC = {
    '40n6': dict(length=7.80, radius=.26, nose=1.15, tail=(1.00,2.02,.46)),
    '48n6': dict(length=7.30, radius=.26, nose=.94, tail=(.12,1.04,.43)),
    '9m96e2': dict(length=5.30, radius=.12, nose=.62, tail=(.06,.55,.21)),
}
CENTRES = [(-.63,.63),(.63,.63),(-.63,-.63),(.63,-.63)]


def uid(name):
    return str(uuid.uuid5(uuid.NAMESPACE_URL, 'radaraddon:s400:v1:'+name))


def font(n):
    return ImageFont.truetype('C:/Windows/Fonts/msyh.ttc',n)


def atlas():
    im=Image.new('RGBA',(SIZE,SIZE),(0,0,0,0)); dr=ImageDraw.Draw(im)
    tiles={}
    for i,(name,color) in enumerate(PALETTE.items()):
        x=(i%8)*64; y=(i//8)*128
        rgb=tuple(bytes.fromhex(color[1:]));dr.rectangle((x,y,x+63,y+127),fill=rgb+(255,))
        if name in ('tube','tube_alt','frame','white'):
            dark=tuple(max(0,c-9) for c in rgb)+(255,)
            light=tuple(min(255,c+6) for c in rgb)+(255,)
            dr.line((x+3,y+3,x+3,y+124), fill=light)
            dr.line((x+60,y+3,x+60,y+124),fill=dark)
            for yy in [17,73,112]:
                dr.rectangle((x+12, y+yy, x+14,y+yy+1), fill=dark)
        tiles[name]=[x+1,y+1,x+62,y+126]
    return im,tiles


class Model:
    def __init__(self,key):
        self.key=key;self.nodes={};self.elements=[];self.roots=[]
        self.im,self.tiles=atlas()

    def group(self,name,parent=None,origin=(0,0,0),rotation=(0,0,0)):
        n=dict(name=name,uuid=uid(self.key+'/'+name),origin=[S*v for v in origin],
               rotation=list(rotation),export=True,visibility=True,isOpen=False,children=[])
        self.nodes[name]=n
        (self.nodes[parent]['children'] if parent else self.roots).append(n)
        return name

    def box(self,name,lo,hi,material,group,rotation=(0,0,0),origin=(0,0,0)):
        assert all(b>a for a,b in zip(lo,hi)),name
        uv=self.tiles[material]
        # Long faces have a coherent low-frequency pixel surface, no noise or PBR.
        e=dict(name=name,uuid=uid(self.key+'/cube/'+name),type='cube',
               **{'from':[S*v for v in lo],'to':[S*v for v in hi]},
               origin=[S*v for v in origin],rotation=list(rotation),box_uv=False,
               inflate=0,mirror_uv=False,visibility=True,export=True,
               faces={f:dict(uv=uv[:],texture=0) for f in core.FACES})
        self.elements.append(e);self.nodes[group]['children'].append(e['uuid'])

    def ring(self,name,y0,y1,r,thick,mat,group,cx=0,cz=0,n=16):
        half=r*math.tan(math.pi/n)+.001
        for i in range(n):
            self.box(f'{name}_{i}',(cx-half,y0,cz+r-thick),(cx+half,y1,cz+r),mat,group,
                     (0,i*360/n,0),(cx,0,cz))

    def solid(self,name,y0,y1,r,mat,group,cx=0,cz=0):
        a=r*(math.sqrt(2)-1); h=(r-a)/math.sqrt(2)
        self.box(name+'_x',(cx-r,y0,cz-a),(cx+r,y1,cz+a),mat,group)
        self.box(name+'_z',(cx-a,y0,cz-r),(cx+a,y1,cz+r),mat,group)
        for i,(sx,sz) in enumerate([(1,1),(1,-1),(-1,1),(-1,-1)]):
            x=cx+sx*a;z=cz+sz*a
            self.box(name+f'_bevel_{i}',(x-h,y0,z-h),(x+h,y1,z+h),mat,group,(0,45,0),(x,0,z))

    def data(self):
        buf=io.BytesIO();self.im.save(buf,format='PNG')
        return dict(meta=dict(format_version='4.10',model_format='free',box_uv=False),
            name=self.key,model_identifier=self.key,box_uv=False,
            resolution=dict(width=SIZE,height=SIZE),elements=self.elements,outliner=self.roots,
            textures=[dict(name=self.key+'.png',path=self.key+'.png',relative_path=self.key+'.png',
                uuid=uid(self.key+'/texture'),id='0',width=SIZE,height=SIZE,uv_width=SIZE,uv_height=SIZE,
                mode='bitmap',saved=True,source='data:image/png;base64,'+base64.b64encode(buf.getvalue()).decode())],
            animations=[],credit='Original Minecraft art. Public external visual references listed in README. Artistic scale and timing.')


def tube(m,idx,cx,cz,parent=None,small=False):
    root=m.group(f'tube_{idx:02}',parent)
    wall=m.group(f'tube_{idx:02}_shell',root)
    top=6.55 if small else 9.25;r=.24 if small else .49;bottom=.80
    m.ring(f't{idx}_wall',bottom,top,r,.035,'tube',wall,cx,cz)
    # Narrow, densely spaced external stiffening rings; major transport clamps separate.
    for j,y in enumerate(np.linspace(bottom+.17,top-.22,11 if not small else 9)):
        m.ring(f't{idx}_rib{j}',y,y+.045,r+.024,.032,'ring',wall,cx,cz)
    m.ring(f't{idx}_mouth',top-.12,top+.01,r+.026,.06,'frame_edge',wall,cx,cz)
    m.ring(f't{idx}_mouth_inner',top-.30,top-.09,r-.036,.018,'recess',wall,cx,cz)
    m.solid(f't{idx}_base',bottom-.04,bottom+.08,r+.015,'ring',wall,cx,cz)
    cap=m.group(f'cap_{idx:02}',root,(cx,top,cz))
    m.solid(f't{idx}_cap_seat',top+.01,top+.07,r+.025,'rubber',cap,cx,cz)
    for j in range(4):
        m.solid(f't{idx}_cap_dome{j}',top+.07+j*.018,top+.088+j*.018,
                r*(1-.11*j),'cap',cap,cx,cz)
    # A restrained cross of shallow pressed ribs on the removable closure.
    m.box(f't{idx}_cap_ribx',(cx-r*.7,top+.143,cz-.018),(cx+r*.7,top+.16,cz+.018),'ring',cap)
    m.box(f't{idx}_cap_ribz',(cx-.018,top+.143,cz-r*.7),(cx+.018,top+.16,cz+r*.7),'ring',cap)
    for j,y in enumerate([bottom+.4,top*.55]):
        m.box(f't{idx}_data_plate{j}',(cx-.075,y,cz+r+.003),(cx+.075,y+.12,cz+r+.014),'label',wall)
        for k in range(3):
            m.box(f't{idx}_data_line{j}_{k}',(cx-.057,y+.022+k*.027,cz+r+.015),
                  (cx+.045,y+.028+k*.027,cz+r+.017),'ink',wall)
    # Lifting ears are hollow U shapes, not floating filled cubes.
    for j,y in enumerate([bottom+.7,top-.8]):
        for sign in [-1,1]:
            x=cx+sign*(r+.035)
            for dz in [-.065,.045]:
                m.box(f't{idx}_ear{j}_{sign}_{dz}',(x-.025,y,cz+dz),(x+.025,y+.10,cz+dz+.02),'frame',wall)
            m.box(f't{idx}_ear_bridge{j}_{sign}',(x-.025,y+.08,cz-.065),(x+.025,y+.105,cz+.065),'frame',wall)
    return top,r


def rack(m,parent=None):
    base=m.group('mount_base',parent)
    m.box('base_lower',(-1.50,0,-1.55),(1.50,.16,1.42),'frame',base)
    for x in [-1.45,1.25]:
        m.box(f'base_rail{x}',(x,.16,-1.48),(x+.20,.46,1.35),'frame_edge',base)
    for x in [-1.72,1.43]:
        for z in [-1.65,1.36]:
            m.box(f'pad{x}_{z}',(x,0,z),(x+.29,.09,z+.29),'rubber',base)
            m.box(f'bolt{x}_{z}',(x+.10,.09,z+.10),(x+.19,.16,z+.19),'metal',base)
    cradle=m.group('erector_frame',parent,origin=(0,.65,-1.25))
    for x in [-1.28,1.16]:
        m.box(f'upright{x}',(x,.45,-1.33),(x+.12,6.25,-1.15),'frame',cradle)
        m.box(f'beam_flange{x}',(x-.035,.45,-1.37),(x+.155,6.25,-1.31),'frame_edge',cradle)
    for j,y in enumerate([.5,1.25,3.15,5.85]):
        m.box(f'crossmember{j}',(-1.3,y,-1.35),(1.3,y+.16,-1.12),'frame',cradle)
    for x in [-.19,.09]:
        m.box(f'central_spine{x}',(x,.65,-1.34),(x+.10,6.4,-1.14),'frame_edge',cradle)
    # Visible pivot cheeks and pin; mount is a standalone game adaptation.
    for x in [-1.5,1.32]:
        m.box(f'pivot_cheek{x}',(x,.25,-1.48),(x+.18,1.12,-.96),'frame',base)
        m.box(f'pivot_pin{x}',(x-.018,.53,-1.30),(x+.20,.76,-1.08),'metal',base)
    for i,(cx,cz) in enumerate(CENTRES,1):
        clamp=m.group(f'clamp_{i:02}',cradle)
        for j,y in enumerate([1.58,5.72]):
            m.ring(f'clamp_{i}_{j}',y,y+.145,.554,.052,'frame',clamp,cx,cz)
            m.box(f'clamp_lock_{i}_{j}',(cx-.09,y-.025,cz+.545),(cx+.09,y+.17,cz+.607),'frame_edge',clamp)
            for xx in [cx-.063,cx+.038]:
                m.box(f'clamp_bolt{i}_{j}_{xx}',(xx,y+.035,cz+.608),(xx+.026,y+.095,cz+.625),'metal',clamp)
        m.box(f'cradle_shoe{i}',(cx-.34,.43,cz-.34),(cx+.34,.77,cz+.34),'frame',cradle)
    # Side connection cabinet, conduit and junction boxes are simple external forms.
    m.box('control_cabinet',(-1.69,.54,-.56),(-1.34,1.65,.08),'frame',base)
    m.box('control_cabinet_door',(-1.705,.62,-.5),(-1.69,1.55,.02),'frame_edge',base)
    m.box('cabinet_handle',(-1.74,1.00,-.05),(-1.705,1.18,-.018),'metal',base)
    for y in [1.35,3.3,5.3]:
        m.box(f'junction{y}',(.32,y,-1.49),(.59,y+.25,-1.32),'frame',cradle)
    for x in [.35,.43]:
        m.box(f'conduit{x}',(x,1.32,-1.43),(x+.035,5.53,-1.38),'rubber',cradle)
    # External telescoping strut silhouettes. No hidden hydraulic mechanism is modeled.
    for i,x in enumerate([-.9,.9]):
        angle=math.degrees(math.atan2(.18,3.1))
        origin=(x,.46,-1.65)
        m.box(f'ram_barrel{i}',(x-.09,.46,-1.74),(x+.09,2.25,-1.56),'frame_edge',cradle,
              (angle,0,0),origin)
        m.box(f'ram_chrome{i}',(x-.04,2.25,-1.69),(x+.04,3.56,-1.61),'metal',cradle,
              (angle,0,0),origin)
        m.box(f'ram_top_eye{i}',(x-.09,3.50,-1.53),(x+.09,3.68,-1.35),'frame',cradle)


def missile(m,kind,root_name='missile',parent=None,cx=0,cz=0,base=0):
    spec=SPEC[kind];L=spec['length'];r=spec['radius']
    root=m.group(root_name,parent,(cx,base,cz));body=m.group(root_name+'_body',root)
    aft=.10; nose_start=L-spec['nose']
    m.solid(root_name+'_body',base+aft,base+nose_start,r,'white',body,cx,cz)
    # Dark bands and nose proportions follow the supplied silhouette diagram.
    for j,(y,h) in enumerate([(.18,.15),(max(.44,nose_start-.12),.075)]):
        m.solid(root_name+f'_band{j}',base+y,base+y+h,r+.002,'nose',body,cx,cz)
    if kind=='40n6':
        for j,y in enumerate([.75,1.02,1.16,2.08]):
            m.solid(root_name+f'_tail_band{j}',base+y,base+y+.06,r+.004,'nose',body,cx,cz)
    if kind=='9m96e2':
        m.solid(root_name+'_blue_band',base+2.8,base+2.89,r+.002,'blue',body,cx,cz)
    for j in range(22):
        t=(j+.5)/22; rad=max(.009,r*(1-t**1.65))
        y0=base+nose_start+spec['nose']*j/22;y1=base+nose_start+spec['nose']*(j+1)/22
        m.solid(root_name+f'_nose{j}',y0,y1,rad,'blue' if kind=='9m96e2' else 'nose',body,cx,cz)
    m.solid(root_name+'_aft',base,base+.1,r*.94,'metal',body,cx,cz)
    m.solid(root_name+'_nozzle',base-.018,base+.015,r*.65,'recess',body,cx,cz)
    fins=[]
    y0,y1,span=spec['tail']
    for k in range(4):
        # Radial scaling is a display-only folded state, not an engineering hinge reconstruction.
        orient=m.group(root_name+f'_tail_axis{k}',root,(cx,base+y0,cz),(0,90*k,0))
        g=m.group(root_name+f'_tail_fin{k}',orient,(cx+r*.93,base+y0,cz));fins.append(g)
        for j in range(12):
            a=j/12;b=(j+1)/12
            tip_top=y1-(y1-y0)*.45*a
            m.box(root_name+f'_fin{k}_{j}',(cx+r*.93+span*a,base+y0,cz-.018),
                  (cx+r*.93+span*b,base+tip_top,cz+.018),'red' if kind!='9m96e2' else 'fin',g)
        m.box(root_name+f'_hinge{k}',(cx+r*.90,base+y0,cz-.026),(cx+r*1.05,base+y1,cz+.026),'metal',g)
    if kind=='9m96e2':
        for k in range(4):
            orient=m.group(root_name+f'_canard_axis{k}',root,(cx,base+L-.96,cz),(0,k*90,0))
            g=m.group(root_name+f'_canard{k}',orient,(cx+r*.95,base+L-.96,cz));fins.append(g)
            for j in range(5):
                m.box(root_name+f'_canard{k}_{j}',(cx+r*.95+j*.027,base+L-.96,cz-.012),
                      (cx+r*.95+(j+1)*.027,base+L-.70-j*.025,cz+.012),'fin',g)
    return root,fins


def fx(m,idx,cx,cz,top,missile_root,base):
    # Empty emitter anchor only. Smoke/fire belong to the existing particle system,
    # never to solid model cubes. Offline previews load the mod's actual sprites.
    flame=m.group(f'flame_{idx:02}',missile_root,(cx,base,cz))
    return flame,[]


def pkeys(items):
    return [(t,[S*x for x in v]) for t,v in items]


def launch_channels(idx,cx,cz,top,root,fins,flame,cloud,delay=0,end=5.0):
    def times(v):return [(round(t+delay,5),x) for t,x in v]
    # Exaggerated spacing/time makes the cold-ejection/ignition order visible in game art.
    travel=[(0,[0,0,0]),(.6,[0,0,0]),(.9,[0,1.6,0]),(1.2,[0,5.0,0]),
            (1.6,[0,9.0,0]),(1.9,[.1,11.0,0]),(2.15,[.5,12.8,0]),
            (2.65,[2.2,19.0,0]),(3.25,[6.0,32.0,0]),(4.1,[14,56,0]),(end,[14,56,0])]
    cap_sign=-1 if cx<0 else 1
    ch={root:{'position':times(pkeys(travel)),
              'rotation':times([(0,[0,0,0]),(1.9,[0,0,0]),(2.65,[0,0,-12]),(3.25,[0,0,-18]),(end,[0,0,-18])])},
        f'cap_{idx:02}':{'position':times(pkeys([(0,[0,0,0]),(.55,[0,0,0]),(.72,[0,.45,0]),
                       (.9,[cap_sign*.9,1.5,.4]),(1.35,[cap_sign*2.8,2.2,1.1]),(2.3,[cap_sign*6,-2,2.5]),
                       (3.4,[cap_sign*9,-12,4]),(end,[cap_sign*9,-12,4])])),
                    'rotation':times([(0,[0,0,0]),(.72,[0,0,0]),(1.35,[55,10,90]),(3.4,[180,35,240]),(end,[180,35,240])])},
        flame:{'scale':times([(0,[0,0,0]),(1.94,[0,0,0]),(1.98,[.4,.4,.4]),(2.15,[1,1,1]),
                             (2.65,[.9,1.15,.9]),(3.25,[1,1.35,1]),(end,[1,1.35,1])])}}
    for name in fins:
        ch[name]={'scale':times([(0,[.08,1,1]),(1.62,[.08,1,1]),(1.85,[1,1,1]),(end,[1,1,1])])}
    for j,(name,x,y,z,a) in enumerate(cloud):
        ch[name]={'scale':times([(0,[0,0,0]),(.56,[0,0,0]),(.70,[.5]*3),(1.05,[2.5]*3),(1.65,[4]*3),(2.4,[0,0,0]),(end,[0,0,0])]),
                  'position':times(pkeys([(0,[0,0,0]),(.65,[0,0,0]),(1.3,[math.cos(a)*.5,.5,math.sin(a)*.5]),
                      (2.4,[math.cos(a)*1.1,1.2,math.sin(a)*1.1]),(end,[math.cos(a)*1.1,1.2,math.sin(a)*1.1])]))}
    if delay:
        for tracks in ch.values():
            for channel,keys in tracks.items():
                if keys[0][0]>0:keys.insert(0,(0,keys[0][1]))
    return ch


def launcher(kind,quad=False):
    key=f's400_{"quad" if quad else "single"}_{kind}'
    m=Model(key);assembly=m.group('launcher');small=kind=='9m96e2'
    if quad:rack(m,assembly)
    centres=CENTRES if quad else [(0,0)]
    if not quad:
        g=m.group('display_mount',assembly)
        half=.35 if small else .65
        m.box('single_mount',(-half,0,-half),(half,.16,half),'frame',g)
        for x in [-half,half-.09]:
            m.box(f'single_support{x}',(x,.16,-half),(x+.09,.78,half),'frame_edge',g)
    defs=[]; idle={}
    for idx,(cx,cz) in enumerate(centres,1):
        top,r=tube(m,idx,cx,cz,assembly,small)
        root,fins=missile(m,kind,f'missile_{idx:02}',assembly,cx,cz,1.0)
        flame,cloud=fx(m,idx,cx,cz,top,root,1.0)
        defs.append((idx,cx,cz,top,root,fins,flame,cloud))
        idle.update({g:{'scale':[(0,[.08,1,1])]} for g in fins})
        idle[flame]={'scale':[(0,[0,0,0])]}
        idle.update({g:{'scale':[(0,[0,0,0])]} for g,*_ in cloud})
    d=m.data();animlib.clip(d,'ready',.1,idle)
    for values in defs:
        ch=copy.deepcopy(idle);ch.update(launch_channels(*values))
        animlib.clip(d,f'launch_{values[0]:02}',5.0,ch)
    if quad:
        ch={}
        for i,values in enumerate(defs):ch.update(launch_channels(*values,delay=3.0*i))
        animlib.clip(d,'launch_sequence_4',14.0,ch)
    # Useful resting pose even before an animation is selected in Blockbench:
    # Fins are folded; scale keys compensate exactly. FX anchors have no geometry.
    shrink={}
    for _,_,_,_,_,fins,flame,cloud in defs:
        shrink.update({g:np.array([.08,1,1]) for g in fins})
    byid={e['uuid']:e for e in d['elements']}
    for name,factor in shrink.items():
        group=m.nodes[name];p=np.array(group['origin'])
        for ident in group['children']:
            assert isinstance(ident,str)
            e=byid[ident]
            for field in ['from','to','origin']:
                e[field]=(p+(np.array(e[field])-p)*factor).tolist()
        for a in d['animations']:
            for k in a['animators'].get(group['uuid'],{}).get('keyframes',[]):
                if k['channel']=='scale':
                    for j,axis in enumerate('xyz'):k['data_points'][0][axis]/=factor[j]
    return m,d,defs


def visible_scene(d,a,t):
    boxes=animlib.scene(d,a,t)
    return [b for b in boxes if np.prod(np.ptp(b['_points'],axis=0))>1e-10]


def empty_canister(small=False):
    m=Model('s400_empty_canister_'+('small' if small else 'large'))
    tube(m,1,0,0,small=small)
    d=m.data()
    for e in d['elements']:
        for field in ['from','to','origin']:e[field][1]-=.76*S
    for g in animlib.groups(d['outliner']):g['origin'][1]-=.76*S
    return m,d


def renderer():
    src=inspect.getsource(core.render).replace('def render(', 'def render_fixed(')
    src=src.replace('if abs(direction[1])<.95:right,up=up,-right','if False:right,up=up,-right')
    src=src.replace('pts=np.concatenate([world_points(b)@basis.T for b in active])','pts=CAMERA_POINTS@basis.T')
    src=src.replace('return Image.fromarray(pixels)',
                    'return compose_particles(pixels,depth,basis,center,scale,PARTICLES)')
    env=dict(core.__dict__);env['SIZE']=SIZE;env['world_points']=lambda b:b['_points']
    env['compose_particles']=particles.composite
    exec(src,env);return env


def draw_scene(d,a,t,size=(900,950),bounds=None,view=(1.1,.32,1.6)):
    scene=visible_scene(d,a,t);env=renderer();env['BOXES']=scene
    env['PARTICLES']=particles.at_time(d,a,t)
    env['CAMERA_POINTS']=np.array(bounds) if bounds is not None else np.concatenate([b['_points'] for b in scene])
    raw=base64.b64decode(d['textures'][0]['source'].split(',',1)[1]);im=Image.open(io.BytesIO(raw)).convert('RGBA')
    return env['render_fixed'](im,view,*size)


def bounds(x0,x1,y0,y1,z0,z1):
    return np.array([[x*S,y*S,z*S] for x in (x0,x1) for y in (y0,y1) for z in (z0,z1)])


def export_obj(d,a,path):
    boxes=visible_scene(d,a,0);lines=['# Original visual asset. Units: blocks/metres (art scale).',
                                     f'mtllib {path.stem}.mtl','usemtl s400']
    vi=1;ti=1
    for b in boxes:
        lines.append('g '+b['name'])
        lines+=['v '+' '.join(f'{v/S:.7f}' for v in p) for p in b['_points']]
        for face,ids in core.FACES.items():
            u0,v0,u1,v1=b['faces'][face]
            lines += [f'vt {u/SIZE:.8f} {1-v/SIZE:.8f}' for u,v in [(u0,v1),(u1,v1),(u1,v0),(u0,v0)]]
            lines.append('f '+' '.join(f'{vi+i}/{ti+j}' for j,i in enumerate(ids)));ti+=4
        vi+=8
    path.write_text('\n'.join(lines)+'\n',encoding='utf-8')
    path.with_suffix('.mtl').write_text(f'newmtl s400\nKd 1 1 1\nmap_Kd {path.stem}.png\n',encoding='utf-8')
    recovered=np.array([[float(x) for x in l.split()[1:]] for l in lines if l.startswith('v ')])
    assert np.allclose(recovered,np.concatenate([b['_points']/S for b in boxes]),atol=1e-6)


def validate(d,defs):
    ids=[e['uuid'] for e in d['elements']];groups={g['uuid']:g for g in animlib.groups(d['outliner'])}
    assert len(ids)==len(set(ids)) and not set(ids)&set(groups)
    def leaves(nodes):
        return [x for n in nodes for x in ([n] if isinstance(n,str) else leaves(n['children']))]
    assert sorted(leaves(d['outliner']))==sorted(ids)
    raw=base64.b64decode(d['textures'][0]['source'].split(',',1)[1]);im=np.array(Image.open(io.BytesIO(raw)))
    for e in d['elements']:
        assert np.isfinite(e['from']+e['to']+e['origin']+e['rotation']).all()
        assert all(b>a for a,b in zip(e['from'],e['to']))
        assert set(e['faces'])==set(core.FACES)
        for face in e['faces'].values():
            x0,y0,x1,y1=map(int,face['uv']);assert 0<=x0<x1<=SIZE and 0<=y0<y1<=SIZE
            assert np.all(im[y0:y1,x0:x1,3]==255)
    allkeys=[]
    for a in d['animations']:
        assert a['length']>0
        for ident,track in a['animators'].items():
            assert ident in groups
            for k in track['keyframes']:
                allkeys.append(k['uuid']);assert 0<=k['time']<=a['length']
                assert np.isfinite([float(k['data_points'][0][v]) for v in 'xyz']).all()
        # Sample moving tracks, validating finite transformations through every stage.
        for t in [0,.6,1.6,1.98,3.25,a['length']]:
            scene=visible_scene(d,a,min(t,a['length']))
            assert all(np.isfinite(b['_points']).all() for b in scene)
    assert len(allkeys)==len(set(allkeys))
    if defs:
        ready=d['animations'][0];gname={g['name']:g['uuid'] for g in groups.values()}
        base={b['name']:b['_points'] for b in visible_scene(d,ready,0)}
        for values in defs:
            idx,cx,cz,top,root,fins,flame,cloud=values
            a=next(a for a in d['animations'] if a['name']==f'launch_{idx:02}')
            # At ignition, every missile vertex is above the canister lip.
            scene=visible_scene(d,a,1.98)
            missile_pts=np.concatenate([b['_points'] for b in scene if b['name'].startswith(root+'_')])
            assert missile_pts[:,1].min()>top*S, (idx,'ignition clearance')
            assert np.all(animlib.sample(a,gname[flame],'scale',1.9)==0)
            assert np.any(animlib.sample(a,gname[flame],'scale',2.15)>0)
            # Unselected physical tubes and closures must remain exactly in the ready pose.
            scene2={b['name']:b['_points'] for b in visible_scene(d,a,1.35)}
            for other,*_ in defs:
                if other==idx:continue
                names=[n for n in base if n.startswith(f't{other}_')]
                assert all(np.allclose(base[n],scene2[n],atol=1e-9) for n in names)
            # Folded art silhouette fits inside the hollow tube's apothem.
            r=.24 if '9m96' in d['name'] else .49
            p=np.concatenate([b['_points'] for b in visible_scene(d,ready,0) if b['name'].startswith(root+'_')]) / S
            for angle in np.arange(16)*2*math.pi/16:
                projection=(p[:,0]-cx)*math.sin(angle)+(p[:,2]-cz)*math.cos(angle)
                assert projection.max()<r-.035,(d['name'],'folded fit')
            assert p[:,1].max()<top and p[:,1].min()>.80
        if len(defs)==4:
            sequence=next(a for a in d['animations'] if a['name']=='launch_sequence_4')
            for i,values in enumerate(defs):
                idx,cx,cz,top,root,fins,flame,cloud=values
                t=3*i+1.98
                scene=visible_scene(d,sequence,t)
                p=np.concatenate([b['_points'] for b in scene if b['name'].startswith(root+'_')])
                assert p[:,1].min()>top*S
                assert np.all(animlib.sample(sequence,gname[flame],'scale',3*i+1.9)==0)
                if i:
                    assert np.allclose(animlib.sample(sequence,gname[root],'position',3*i-.1),0)
    return dict(cuboids=len(ids),bones=len(groups),animations=[a['name'] for a in d['animations']],
                checks='PASS: positive cubes, IDs/hierarchy, opaque six-face UV, finite poses, OBJ consistency',
                animation_checks=('PASS: folded fit, ignition clearance; selected-cell isolation and four-shot sequence where applicable' if defs else 'NOT_APPLICABLE: static asset'))


def save_model(m,d,defs=None):
    folder=OUT/m.key;folder.mkdir(parents=True,exist_ok=True)
    (folder/(m.key+'.bbmodel')).write_text(json.dumps(d,ensure_ascii=False,separators=(',',':'))+'\n',encoding='utf-8')
    m.im.save(folder/(m.key+'.png'))
    # Round-trip parsing is required; previews consume the saved document.
    d=json.loads((folder/(m.key+'.bbmodel')).read_text(encoding='utf-8'))
    a=d['animations'][0] if d['animations'] else {}
    export_obj(d,a,folder/(m.key+'.obj'))
    record=validate(d,defs or [])
    pts=np.concatenate([b['_points'] for b in visible_scene(d,a,0)])
    record['art_dimensions_xyz_blocks']=(np.ptp(pts,axis=0)/S).tolist()
    record['pending']=['Blockbench GUI playback','Minecraft integration/render/performance','independent review']
    (folder/'validation.json').write_text(json.dumps(record,indent=2)+'\n',encoding='utf-8')
    print('validated',m.key,record['cuboids'],flush=True)
    return d,record


def frame_job(args):
    key,clipname,t,idx=args
    d=json.loads((OUT/key/(key+'.bbmodel')).read_text(encoding='utf-8'))
    a=next(a for a in d['animations'] if a['name']==clipname)
    h=6.5 if '9m96' in key else 9.5
    full=draw_scene(d,a,t,(600,770),bounds(-3.0,3.8,0,h+9,-2.0,2.0),(.9,.2,1.6))
    detail=draw_scene(d,a,t,(520,470),bounds(-2.0,2.3,h-1.3,h+3.3,-1.7,1.7),(.9,.8,1.6))
    canvas=Image.new('RGB',(1120,850),'#121c25');canvas.paste(full,(0,55));canvas.paste(detail,(600,100))
    dr=ImageDraw.Draw(canvas);kind=key.split('_')[-1].upper()
    dr.text((30,16),f'S-400  /  {kind}  /  '+('四联装' if 'quad' in key else '独立单筒'),font=font(27),fill='#e1e7dd')
    phase='待发' if t<.55 else ('筒盖脱离' if t<.8 else ('冷弹射 · 尚未点火' if t<1.94 else ('离筒点火' if t<2.65 else '爬升离场')))
    dr.text((630,600),phase,font=font(28),fill='#c3d2af')
    dr.text((630,654),f'{t:04.2f} s  ·  游戏展示时间轴',font=font(20),fill='#a4b6bb')
    dr.text((630,706),'筒口近景 / 其余发射筒保持关闭' if 'quad' in key else '空筒保持敞口，循环从新场景开始',font=font(18),fill='#a4b6bb')
    dr.text((30,816),'面包军火库原粒子贴图  ·  模型动画 + 离线粒子预览  ·  非游戏实测',font=font(18),fill='#819ba6')
    folder=OUT/key/'frames';folder.mkdir(exist_ok=True)
    canvas.save(folder/f'{idx:03}.png')
    return idx


def previews(models,animate=True):
    quad=models['s400_quad_40n6'];ready=quad['animations'][0]
    hero=Image.new('RGB',(1600,1100),'#121c25');dr=ImageDraw.Draw(hero)
    dr.text((48,25),'S-400  /  四联发射架与导弹组',font=font(37),fill='#e4e9df')
    hero.paste(draw_scene(quad,ready,0,(820,930)),(0,100))
    for j,kind in enumerate(SPEC):
        d=models['s400_missile_'+kind]
        hero.paste(draw_scene(d,{},0,(250,770),bounds(-.78,.78,-.02,8.15,-.75,.75),view=(.65,.12,1.7)),(825+j*250,220))
        dr.text((870+j*250,180),kind.upper(),font=font(23),fill='#b9cca5')
    dr.text((850,1030),'弹体同标尺展示  /  可编辑动画  /  512 像素图集',font=font(20),fill='#8faab4')
    hero.save(OUT/'overview.png')
    for key,d in models.items():
        a=d['animations'][0] if d['animations'] else {}
        draw_scene(d,a,0).save(OUT/key/'preview.png')
    sheet=Image.new('RGB',(1800,1500),'#121c25');dr=ImageDraw.Draw(sheet)
    for i,(title,v) in enumerate([('正面',(0,0,1)),('背面',(0,0,-1)),('左侧',(-1,0,0)),
                                  ('右侧',(1,0,0)),('顶部',(0,1,0)),('底部',(0,-1,0))]):
        x=i%3*600;y=i//3*750
        sheet.paste(draw_scene(quad,ready,0,(600,700),view=v),(x,y+40));dr.text((x+25,y+8),title,font=font(22),fill='#bbcca9')
    sheet.save(OUT/'quad_orthographic.png')
    if not animate:return
    clips=[('s400_quad_40n6','launch_01'),('s400_single_40n6','launch_01'),
           ('s400_single_48n6','launch_01'),('s400_single_9m96e2','launch_01')]
    jobs=[(k,c,float(t),i) for k,c in clips for i,t in enumerate(np.linspace(0,5,76))]
    with ProcessPoolExecutor(max_workers=4) as pool:
        for n,_ in enumerate(pool.map(frame_job,jobs)):
            if n%25==0:print('animation frames',n,'/',len(jobs),flush=True)
    for key,_ in clips:
        frames=[Image.open(p).convert('RGB') for p in sorted((OUT/key/'frames').glob('*.png'))]
        frames[0].save(OUT/key/'launch.gif',save_all=True,append_images=frames[1:],duration=67,loop=0,optimize=False)
        storyboard=Image.new('RGB',(1680,850),'#121c25')
        for j,i in enumerate([0,11,20,26,31,44]):
            storyboard.paste(frames[i].resize((560,425),Image.Resampling.LANCZOS),((j%3)*560,(j//3)*425))
        storyboard.save(OUT/key/'storyboard.png')
        try:
            import imageio_ffmpeg
            subprocess.run([imageio_ffmpeg.get_ffmpeg_exe(),'-hide_banner','-loglevel','error','-y','-framerate','15',
                '-i',str(OUT/key/'frames/%03d.png'),'-c:v','libx264','-pix_fmt','yuv420p','-movflags','+faststart',
                str(OUT/key/'launch.mp4')],check=True)
        except ImportError:pass
        print('preview complete',key,flush=True)


def package():
    files=[p for p in OUT.rglob('*') if p.is_file() and not any(x in p.parts for x in ['reference','frames'])
           and p.suffix not in ['.zip'] and p.name not in ['manifest.json','package.sha256']]
    manifest={str(p.relative_to(OUT)).replace('\\','/'):hashlib.sha256(p.read_bytes()).hexdigest() for p in files}
    (OUT/'manifest.json').write_text(json.dumps(manifest,indent=2)+'\n',encoding='utf-8')
    files.append(OUT/'manifest.json')
    with zipfile.ZipFile(OUT/'S400_models_and_animations.zip','w',zipfile.ZIP_DEFLATED) as z:
        for p in files:z.write(p,str(p.relative_to(OUT)))
    with zipfile.ZipFile(OUT/'S400_models_and_animations.zip') as z:assert z.testzip() is None
    digest=hashlib.sha256((OUT/'S400_models_and_animations.zip').read_bytes()).hexdigest()
    (OUT/'package.sha256').write_text(digest+'  S400_models_and_animations.zip\n')
    print('package',digest,flush=True)


def main():
    ap=argparse.ArgumentParser();ap.add_argument('--no-preview',action='store_true');ap.add_argument('--static-only',action='store_true');ap.add_argument('--package-only',action='store_true');args=ap.parse_args()
    OUT.mkdir(parents=True,exist_ok=True)
    if args.package_only:package();return
    particles.prepare()
    models={};records={}
    for kind in SPEC:
        m=Model('s400_missile_'+kind);missile(m,kind)
        d,record=save_model(m,m.data());models[m.key]=d;records[m.key]=record
        m,d,defs=launcher(kind);d,record=save_model(m,d,defs);models[m.key]=d;records[m.key]=record
    for kind in ['40n6','48n6']:
        m,d,defs=launcher(kind,True);d,record=save_model(m,d,defs);models[m.key]=d;records[m.key]=record
    m=Model('s400_launcher_rack');rack(m)
    d,record=save_model(m,m.data());models[m.key]=d;records[m.key]=record
    for small in [False,True]:
        m,d=empty_canister(small);d,record=save_model(m,d);models[m.key]=d;records[m.key]=record
        draw_scene(d,{},0).save(OUT/m.key/'preview.png')
    (OUT/'validation.json').write_text(json.dumps(records,indent=2)+'\n',encoding='utf-8')
    if not args.no_preview:previews(models,not args.static_only)
    package()


if __name__=='__main__':main()
