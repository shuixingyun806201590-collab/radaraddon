"""Phalanx Block 1B-inspired original Minecraft art; one block = 16 units."""
from pathlib import Path
import base64,copy,io,json,math,uuid,zipfile,hashlib
import numpy as np
from PIL import Image,ImageDraw
import rig_support as rig
import render_support as core
from texture_paint import paint
import structure_parts as structure
HERE=Path(__file__).resolve().parent
OUT=HERE.parents[1]/'docs/ai/assets/phalanx_study_20261104'
SIZE=256
P={'white':'#e1e5df','white_light':'#f2f3e9','white_dark':'#b7c1ba',
   'grey':'#899996','grey_light':'#b0bcb4','grey_dark':'#596e70','line':'#3d5359',
   'steel':'#52656c','steel_light':'#7b8d91','steel_dark':'#293c45','black':'#192c34',
   'lens':'#355761','lens_light':'#779896','amber':'#c6a35b','red':'#9d5e51'}
def uid(s):return str(uuid.uuid5(uuid.NAMESPACE_URL,'radaraddon:phalanx:20261104:'+s))

class Atlas:
    def __init__(self):
        self.image=Image.new('RGBA',(SIZE,SIZE));self.free=[(1,1,SIZE-2,SIZE-2)];self.cache={};self.regions=[]
    def tile(self,style,w,h):
        w,h=max(1,round(w)),max(1,round(h));key=(style,w,h)
        if key in self.cache:return list(self.cache[key])
        rw,rh=w+2,h+2
        choices=[(min(fw-rw,fh-rh),x,y) for x,y,fw,fh in self.free if fw>=rw and fh>=rh]
        if not choices:raise ValueError('Atlas full')
        _,px,py=min(choices);pieces=[]
        for x,y,W,H in self.free:
            if px>=x+W or px+rw<=x or py>=y+H or py+rh<=y:pieces.append((x,y,W,H));continue
            if px>x:pieces.append((x,y,px-x,H))
            if px+rw<x+W:pieces.append((px+rw,y,x+W-px-rw,H))
            if py>y:pieces.append((x,y,W,py-y))
            if py+rh<y+H:pieces.append((x,py+rh,W,y+H-py-rh))
        pieces=list(dict.fromkeys(pieces))
        self.free=[r for i,r in enumerate(pieces) if not any(i!=j and r[0]>=s[0] and r[1]>=s[1] and r[0]+r[2]<=s[0]+s[2] and r[1]+r[3]<=s[1]+s[3] for j,s in enumerate(pieces))]
        im=paint(style,w,h,P)
        x,y=px+1,py+1;self.image.paste(im,(x,y));uv=[x,y,x+w,y+h]
        # One texel of edge extrusion prevents transparent atlas seams.
        self.image.paste(im.crop((0,0,w,1)),(x,y-1));self.image.paste(im.crop((0,h-1,w,h)),(x,y+h))
        self.image.paste(im.crop((0,0,1,h)),(x-1,y));self.image.paste(im.crop((w-1,0,w,h)),(x+w,y))
        for dx,dy,sx,sy in [(-1,-1,0,0),(w,-1,w-1,0),(-1,h,0,h-1),(w,h,w-1,h-1)]:
            self.image.putpixel((x+dx,y+dy),im.getpixel((sx,sy)))
        self.cache[key]=uv;self.regions.append(dict(style=style,uv=uv));return list(uv)

exec((HERE/'model_class.py.inc').read_text(encoding='utf-8'))
Model.octagon=structure.octagon

def oct_mesh(m,name,levels,parent,style='white',capstyle=None):
    # Low-sided mesh only for the radome skin/chamfer: flat planes, no stair-step dome.
    verts={};faces={};n=8
    for j,(y,r,z) in enumerate(levels):
        for k in range(n):
            a=2*math.pi*k/n+math.pi/8
            verts[f'{j}_{k}']=[16*r*math.cos(a),16*y,16*(z+r*math.sin(a))]
    def face(label,keys,st):
        pts=np.array([verts[k] for k in keys]);v=pts[1]-pts[0];u=v/np.linalg.norm(v)
        normal=np.cross(v,pts[2]-pts[0]);normal/=np.linalg.norm(normal);vertical=np.cross(normal,u)
        # Keep v down on vertical shell faces; upper painted edges must stay up.
        if vertical[1]>.5:vertical=-vertical
        xy=np.stack([(pts-pts[0])@u,(pts-pts[0])@vertical],axis=1);lo=xy.min(0);sz=xy.max(0)-lo
        x,y,X,Y=m.atlas.tile(st,*sz);scaled=(xy-lo)*np.array([(X-x)/max(sz[0],1e-6),(Y-y)/max(sz[1],1e-6)])+[x,y]
        faces[label]={'vertices':keys,'uv':{k:scaled[i].tolist() for i,k in enumerate(keys)},'texture':0}
    for j in range(len(levels)-1):
        for k in range(n):face(f'side_{j}_{k}',[f'{j}_{k}',f'{j}_{(k+1)%n}',f'{j+1}_{(k+1)%n}',f'{j+1}_{k}'],f'{style}:{k}' if style in ('radome_shell','radome_roof') else style)
    face('bottom',[f'0_{k}' for k in reversed(range(n))],capstyle or style)
    face('top',[f'{len(levels)-1}_{k}' for k in range(n)],capstyle or style)
    # Correct outward winding independently, using a point known inside the convex shell.
    center=np.mean(list(verts.values()),axis=0)
    for f in faces.values():
        pts=np.array([verts[k] for k in f['vertices']]);normal=np.cross(pts[1]-pts[0],pts[2]-pts[0])
        if np.dot(normal,pts.mean(0)-center)<0:f['vertices'].reverse()
    e={'name':name,'uuid':uid(name),'type':'mesh','origin':[0,0,0],'rotation':[0,0,0],'vertices':verts,'faces':faces,'visibility':True,'export':True,'color':0}
    m.elements.append(e);parent['children'].append(e['uuid'])

def geometry():
    m=Model();base=m.group('deck_mount')
    m.box('foundation',(-1.1,0,-.95),(1.1,.2,1),base,'panel')
    m.box('pedestal',(-.78,.2,-.65),(.78,.55,.72),base,'panel',faces={'south':'rear_panel'})
    m.octagon('bearing',(0,.625,.08),.88,.15,'y',base,'steel','steel')
    az=m.group('azimuth',origin=(0,.7,.08))
    m.box('rotating_deck',(-1,.7,-.8),(1,.85,.88),az,'panel')
    for side in [-1,1]:
        x=side*.86
        m.box(f'yoke_{side}',(x-.16,.85,-.25),(x+.16,2.28,.55),az,'panel',faces={'east':'access','west':'access'})
        m.box(f'yoke_foot_{side}',(x-.22,.85,-.65),(x+.22,1.12,.6),az,'grey')
        m.octagon(f'hinge_{side}',(side*.78,2.12,.05),.3,.2,'x',az,'grey_dark','grey_dark')
        m.box(f'side_box_{side}',(x-.19,1.4,.42),(x+.19,2.15,.92),az,'access')
    moving=m.group('elevation',az,(0,2.12,.05))
    drum=m.group('ammunition_housing',moving)
    m.octagon('feed_drum',(0,1.42,-.11),.56,.9,'z',drum,'grey','grey')
    m.octagon('drum_lid',(0,1.42,-.59),.54,.09,'z',drum,'white_dark','white_dark')
    m.box('drum_center',(-.15,1.27,-.68),(.15,1.57,-.59),drum,'panel')
    m.box('drum_rib_horizontal',(-.43,1.38,-.66),(.43,1.46,-.60),drum,'grey_dark')
    m.box('drum_rib_vertical',(-.04,.99,-.66),(.04,1.85,-.60),drum,'grey_dark')
    m.box('drum_mount',(-.32,1.80,.12),(.32,2.03,.45),drum,'grey')
    m.box('receiver',(-.44,1.96,-.6),(.44,2.28,.55),moving,'steel',faces={'north':'steel_dark','south':'vents'})
    # Visible load path: dome -> solid saddle -> receiver/trunnions -> columns.
    m.box('radar_saddle',(-.72,2.28,-.50),(.72,2.48,.94),moving,'panel')
    for s in [-1,1]:
        x=s*.56
        m.box(f'trunnion_bridge_{s}',(x-.14,2.01,-.13),(x+.14,2.23,.24),moving,'steel')
    radar=m.group('radome',moving)
    oct_mesh(m,'radome_lower',[(2.48,.73,.23),(2.68,.73,.23)],radar,'radome_band','white_dark')
    oct_mesh(m,'radome_main',[(2.68,.70,.23),(3.91,.70,.23)],radar,'radome_shell','radome_cap')
    oct_mesh(m,'radome_crown',[(3.91,.70,.23),(4.22,.40,.23)],radar,'radome_roof','radome_cap')
    optics=m.group('optical_head',moving,(-.96,3.05,.1))
    m.box('optics_mount_foot',(-1.14,2.39,-.10),(-.60,2.57,.33),optics,'panel')
    m.box('optics_mount_mast',(-1.12,2.54,.03),(-.94,2.98,.27),optics,'grey')
    for i,z in enumerate([(-.06,.02),(.24,.32)]):
        structure.prism(m,f'optics_gusset_{i}',[(-.64,2.41),(-1.06,2.41),(-1.06,2.95)],z,2,optics,'grey')
    m.box('optics_housing',(-1.31,2.94,-.12),(-.91,3.42,.34),optics,'white_dark',faces={'north':'lens_face','west':'access'})
    m.box('optics_hood',(-1.37,3.4,-.2),(-.85,3.48,.38),optics,'white')
    rotor=m.group('barrel_cluster',moving,(0,2.13,-.6))
    for i in range(6):
        a=2*math.pi*i/6;x=.23*math.sin(a);y=2.13+.23*math.cos(a)
        m.box(f'barrel_{i+1}',(x-.0625,y-.0625,-2.78),(x+.0625,y+.0625,-.57),rotor,'steel_dark',faces={'north':'black','up':'steel'})
    m.octagon('breech_collar',(0,2.13,-.7),.35,.25,'z',rotor,'steel','steel')
    for band,z,depth in [('middle',-1.55,.1),('muzzle',-2.53,.28)]:
        r=.34;half=r*math.tan(math.pi/8)
        for k in range(8):
            m.box(f'{band}_ring_{k}',(-half,2.13+r-.075,z-depth/2),(half,2.13+r,z+depth/2),rotor,
                  'steel',rotation=(0,0,k*45),origin=(0,2.13,z),faces={'east':'barrel_vents','west':'barrel_vents'})
    m.box('rear_electronics',(-.56,.85,.59),(.56,1.92,1.01),az,'panel',faces={'south':'rear_panel'})
    m.box('warning_plate',(-.99,.9,-.66),(-.65,1.09,-.59),az,'grey',faces={'north':'warning'})
    feed_channels,feed_info=structure.feed(m,moving)
    d=m.data('phalanx_block1b_study')
    rig.clip(d,'traverse_demo',4,{'azimuth':{'rotation':[(0,[0,-25,0]),(2,[0,25,0]),(4,[0,-25,0])]}})['loop']='loop'
    rig.clip(d,'barrel_spin',2,{'barrel_cluster':{'rotation':[(0,[0,0,0]),(2,[0,0,360])]}})['loop']='loop'
    rig.clip(d,'feed_cycle_demo',feed_info['duration'],feed_channels)['loop']='loop'
    d['radaraddon_study']={'revision':'structure-v2','feed':feed_info,'not_real_mechanism':True}
    return d,m.atlas

def scene(d,clip=None,t=0):
    clip=clip or {};index={e['uuid']:e for e in d['elements']};result=[]
    def walk(nodes,parent):
        for n in nodes:
            if isinstance(n,dict):
                p=np.array(n.get('origin',[0,0,0]));r=rig.rot(np.array(n.get('rotation',[0,0,0]))+rig.sample(clip,n['uuid'],'rotation',t))@np.diag(rig.sample(clip,n['uuid'],'scale',t))
                a=np.eye(4);a[:3,:3]=r;a[:3,3]=p-r@p+rig.sample(clip,n['uuid'],'position',t);walk(n['children'],parent@a)
            else:
                e=index[n];extra={}
                if e['type']=='mesh':
                    keys=list(e['vertices']);pts=np.array([e['vertices'][k] for k in keys],float)
                    extra['face_indices']={k:[keys.index(v) for v in f['vertices']] for k,f in e['faces'].items()}
                    extra['uv_coords']={k:[f['uv'][v] for v in f['vertices']] for k,f in e['faces'].items()}
                    faces={k:[0,0,1,1] for k in e['faces']}
                else:
                    x,y,z=e['from'];X,Y,Z=e['to'];pts=np.array([[x,y,z],[X,y,z],[X,Y,z],[x,Y,z],[x,y,Z],[X,y,Z],[X,Y,Z],[x,Y,Z]],float)
                    faces={k:f['uv'] for k,f in e['faces'].items()}
                p=np.array(e.get('origin',[0,0,0]));pts=(pts-p)@rig.rot(e.get('rotation',[0,0,0])).T+p
                pts=pts@parent[:3,:3].T+parent[:3,3]
                result.append(dict(name=e['name'],uuid=n,_points=pts,faces=faces,group='visual',**extra))
    walk(d['outliner'],np.eye(4));return result

def uvcoords(b,face):
    if 'uv_coords' in b:return b['uv_coords'][face]
    u,v,U,V=b['faces'][face]
    return [[u,v],[u,V],[U,V],[U,v]] if face=='up' else ([[u,v],[U,v],[U,V],[u,V]] if face=='down' else [[u,V],[U,V],[U,v],[u,v]])

def render(d,im,view,size=(1200,1000),clip=None,t=0,grey=False,bounds=None,reference=False,unlit=False):
    import inspect
    src=inspect.getsource(core.render).replace('def render(','def render_model(')
    src=src.replace('if abs(direction[1])<.95:right,up=up,-right','if False:right,up=up,-right')
    src=src.replace('pts=np.concatenate([world_points(b)@basis.T for b in active])','pts=CAMERA_POINTS@basis.T')
    src=src.replace('[18+int(5*yy/height),28+int(5*yy/height),37+int(7*yy/height)]','[220-int(12*yy/height),227-int(12*yy/height),230-int(12*yy/height)]')
    src=src.replace('for face,ids in FACES.items():',"for face,ids in b.get('face_indices',FACES).items():")
    src=src.replace('uv=np.array([[u0,v1],[u1,v1],[u1,v0],[u0,v0]])','uv=np.array(uvcoords(b,face))')
    src=src.replace('for ids3 in [(0,1,2),(0,2,3)]:','for ids3 in [(0,i,i+1) for i in range(1,len(ids)-1)]:')
    src=src.replace('shade=.62+.38*max(0,np.dot(normal,light))','shade=.76+.24*max(0,np.dot(normal,light))')
    if unlit:src=src.replace('shade=.76+.24*max(0,np.dot(normal,light))','shade=1.0')
    boxes=scene(d,clip,t);env=dict(core.__dict__);env.update(SIZE=SIZE,BOXES=boxes,world_points=lambda b:b['_points'],uvcoords=uvcoords,
                CAMERA_POINTS=np.concatenate([b['_points'] for b in boxes]) if bounds is None else bounds)
    if reference:
        cube=np.array([[x,y,z] for x in [2.1*16,3.1*16] for y in [0,16] for z in [.5*16,1.5*16]])
        env['CAMERA_POINTS']=np.concatenate([env['CAMERA_POINTS'],cube])
        def ground(pixels,basis,center,scale):
            h,w=pixels.shape[:2];bg=Image.fromarray(pixels);dr=ImageDraw.Draw(bg)
            def project(p):
                q=np.array(p)@basis.T
                return tuple((q[:2]-center[:2])*[scale,-scale]+[w/2,h/2])
            for x in range(-4,5):dr.line([project([x*16,-.03*16,-4*16]),project([x*16,-.03*16,3*16])],fill='#c4d0d4',width=1)
            for z in range(-4,4):dr.line([project([-4*16,-.03*16,z*16]),project([4*16,-.03*16,z*16])],fill='#c4d0d4',width=1)
            for i,a in enumerate(cube):
                for j,b in enumerate(cube):
                    if j>i and np.count_nonzero(a!=b)==1:dr.line([project(a),project(b)],fill='#8da6b0',width=2)
            pos=project([2.6*16,0,.3*16]);dr.text((pos[0]-24,pos[1]+12),'1 BLOCK',font=core.font(14),fill='#536f7c')
            return np.asarray(bg).copy()
        env['ground']=ground
        src=src.replace('depth=np.full((height,width),-np.inf);tex=np.asarray(im)','pixels=ground(pixels,basis,center,scale)\n    depth=np.full((height,width),-np.inf);tex=np.asarray(im)')
    exec(src,env)
    if grey:
        im=Image.new('RGBA',im.size,(160,170,173,255))
    return env['render_model'](im,view,*size)

def export_obj(d):
    lines=['mtllib phalanx.mtl','usemtl phalanx'];vi=ti=1
    for b in scene(d):
        lines.append('o '+b['name'])
        for p in b['_points']/16:lines.append('v '+' '.join(f'{v:.6f}' for v in p))
        for f,ids in b.get('face_indices',core.FACES).items():
            for u,v in uvcoords(b,f):lines.append(f'vt {u/SIZE:.7f} {1-v/SIZE:.7f}')
            lines.append('f '+' '.join(f'{vi+j}/{ti+k}' for k,j in enumerate(ids)));ti+=len(ids)
        vi+=len(b['_points'])
    (OUT/'phalanx.obj').write_text('\n'.join(lines)+'\n',encoding='utf-8')
    (OUT/'phalanx.mtl').write_text('newmtl phalanx\nKd 1 1 1\nd 1\nillum 1\nmap_Kd phalanx.png\n',encoding='utf-8')

def caption(im,title,sub):
    canvas=Image.new('RGB',(im.width,im.height+95),'#dce3e6');canvas.paste(im,(0,95));dr=ImageDraw.Draw(canvas)
    dr.text((28,18),title,font=core.font(27),fill='#293f4a');dr.text((30,57),sub,font=core.font(15),fill='#5d747a');return canvas

def main():
    OUT.mkdir(parents=True,exist_ok=True);d,atlas=geometry();atlas.image.save(OUT/'phalanx.png')
    (OUT/'phalanx.bbmodel').write_text(json.dumps(d,indent=2),encoding='utf-8')
    (OUT/'atlas_regions.json').write_text(json.dumps(atlas.regions,indent=2),encoding='utf-8')
    d=json.loads((OUT/'phalanx.bbmodel').read_text());export_obj(d)
    gs=list(rig.groups(d['outliner']));ids={e['uuid'] for e in d['elements']};leaves=[v for g in gs for v in g['children'] if isinstance(v,str)]
    assert len(leaves)==len(set(leaves))==len(ids)
    assert sum(e['name'].startswith('barrel_') and e['name'][-1].isdigit() for e in d['elements'])==6
    for e in d['elements']:
        for face in e['faces'].values():
            values=[v for uv in face['uv'].values() for v in uv] if e['type']=='mesh' else face['uv']
            assert all(0<=v<=SIZE for v in values)
    pts=np.concatenate([b['_points'] for b in scene(d)])/16
    report=dict(cuboids=sum(e['type']=='cube' for e in d['elements']),faceted_meshes=sum(e['type']=='mesh' for e in d['elements']),groups=len(gs),barrels=6,
                atlas=[SIZE,SIZE],palette_colors=len({tuple(p) for p in np.asarray(atlas.image).reshape(-1,4) if p[3]}),target_texels_per_block=16,
                bounds=[pts.min(0).tolist(),pts.max(0).tolist()],file_reloaded=True,blender_connection='unavailable',blockbench_gui_tested=False,minecraft_tested=False)
    (OUT/'validation.json').write_text(json.dumps(report,indent=2),encoding='utf-8');print(json.dumps(report),flush=True)
    hero=render(d,atlas.image,[-1,.42,-1.25],(1350,1100),reference=True)
    caption(hero,'PHALANX / BLOCK 1B STUDY','Original Minecraft-style model  |  16 px per block  |  Neutral flat lighting').save(OUT/'preview.png')
    views=[([0,.001,-1],'FRONT'),([1,.001,0],'LEFT'),([0,.001,1],'REAR'),([-1,.001,0],'RIGHT'),([0,1,0],'TOP'),([-1,.42,-1.25],'THREE-QUARTER')]
    sheet=Image.new('RGB',(1800,1320),'#dce3e6')
    bounds=np.array([[x,y,z] for x in [-24,24] for y in [0,70] for z in [-46,20]])
    for i,(view,label) in enumerate(views):
        im=render(d,atlas.image,view,(600,660),bounds=bounds)
        ImageDraw.Draw(im).text((20,15),label,font=core.font(20),fill='#293f4a');sheet.paste(im,((i%3)*600,(i//3)*660))
    sheet.save(OUT/'multiview.png')
    both=Image.new('RGB',(1600,900),'#dce3e6')
    for i,grey in enumerate([False,True]):
        im=render(d,atlas.image,[-1,.42,-1.25],(800,800),grey=grey,bounds=bounds);both.paste(im,(800*i,100))
        ImageDraw.Draw(both).text((800*i+25,30),'TEXTURED' if not grey else 'GREY / SILHOUETTE',font=core.font(24),fill='#293f4a')
    both.save(OUT/'texture_and_grey.png')
    frames=[]
    # Constant-size camera: a single turntable shows the actual mesh, not generated images.
    # A circular camera fit keeps the apparent scale constant through the turntable.
    bounds=np.array([[44*math.sin(a),y,-10+44*math.cos(a)] for a in np.linspace(0,2*math.pi,128) for y in [0,70]])
    for i in range(40):
        a=2*math.pi*i/40;im=render(d,atlas.image,[math.sin(a),.34,-math.cos(a)],(700,700),bounds=bounds)
        frames.append(caption(im,'PHALANX / MODEL TURNTABLE','Editable geometry + pixel atlas'))
    frames[0].save(OUT/'turntable.gif',save_all=True,append_images=frames[1:],duration=100,loop=0,optimize=False)
    print('Written',OUT,flush=True)

if __name__=='__main__':main()
