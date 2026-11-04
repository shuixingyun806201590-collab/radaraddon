"""Original single and six-place game-art racks matching the 110KG bomb mesh."""
from pathlib import Path
import sys,json,copy,uuid,base64,hashlib,math
import numpy as np
from PIL import Image,ImageDraw,ImageFont
HERE=Path(__file__).resolve().parent;ROOT=HERE.parents[1]
sys.path.insert(0,str(HERE.parent/'phalanx_20261104'))
import build as shared
import structure_parts as parts
from texture_paint import paint as metal_paint
OUT=ROOT/'docs/ai/assets/bomb_racks_20261104';SOURCE=ROOT/'docs/ai/assets/mk82_study_20261104'
SIZE=256
def uid(s):return str(uuid.uuid5(uuid.NAMESPACE_URL,'radaraddon:rack-study:20261104:'+s))

def paint(style,w,h,p):
    if style in ('rack','rack_mount'):
        im=Image.new('RGBA',(w,h),'#929c9e');dr=ImageDraw.Draw(im)
        if h>=3:
            dr.line((0,0,w-1,0),fill='#b6bfbe')
            dr.line((0,h-1,w-1,h-1),fill='#68777b')
        if w>=12 and h>=3:
            # Local service seams and broad quiet panels, not outlined blocks.
            for x in [w//3,2*w//3]:dr.line((x,1,x,h-2),fill='#7d8a8e')
        return im
    im=metal_paint(style,w,h,p);dr=ImageDraw.Draw(im)
    if style=='warning' and min(w,h)>2:
        dr.rectangle((1,1,w-2,h-2),fill='#b7a45f')
        for x in range(2,w-2,4):dr.line((x,1,min(w-2,x+1),h-2),fill='#3e5055')
    return im

def payload(m,source,ident,offset,parent):
    data=copy.deepcopy(source);mapping={}
    for e in data['elements']:mapping[e['uuid']]=uid(ident+e['uuid'])
    for g in shared.rig.groups(data['outliner']):mapping[g['uuid']]=uid(ident+g['uuid'])
    delta=np.array(offset)*16
    for e in data['elements']:
        e['uuid']=mapping[e['uuid']];e['name']=ident+'__'+e['name']
        if e['type']=='mesh':
            e['vertices']={k:(np.array(v)+delta).tolist() for k,v in e['vertices'].items()}
        else:
            for k in ['from','to']:e[k]=(np.array(e[k])+delta).tolist()
        e['origin']=(np.array(e['origin'])+delta).tolist()
        for f in e['faces'].values():
            if e['type']=='mesh':f['uv']={k:[v[0],v[1]+128] for k,v in f['uv'].items()}
            else:f['uv']=[v+(128 if i%2 else 0) for i,v in enumerate(f['uv'])]
        m.elements.append(e)
    for g in shared.rig.groups(data['outliner']):
        g['uuid']=mapping[g['uuid']];g['name']=ident+'__'+g['name'];g['origin']=(np.array(g['origin'])+delta).tolist()
        g['children']=[mapping[v] if isinstance(v,str) else v for v in g['children']]
    mount=m.group(ident,parent,offset);mount['children']=data['outliner']
    return mount

def recessed_rail(m,parent,index,x,z):
    # Boundary-only mesh with two open-bottom lug pockets. Lowering a solid beam
    # would hide the gap by intersecting the unchanged bomb lugs.
    xs=[-1.12,-.55,-.35,.20,.40,.92];ys=[1.00,1.14,1.18];zs=[-.115,-.05,.05,.115]
    occupied={(i,j,k) for i in range(5) for j in range(2) for k in range(3)
              if not (i in (1,3) and j==0 and k==1)}
    verts=[];faces=[];lookup={}
    for i,j,k in sorted(occupied):
        for axis,sign in [(0,-1),(0,1),(1,-1),(1,1),(2,-1),(2,1)]:
            neighbor=[i,j,k];neighbor[axis]+=sign
            if tuple(neighbor) in occupied:continue
            others=[a for a in range(3) if a!=axis];quad=[]
            for u,v in [(0,0),(1,0),(1,1),(0,1)]:
                q=[i,j,k];q[axis]+=int(sign>0);q[others[0]]+=u;q[others[1]]+=v
                key=tuple(q)
                if key not in lookup:
                    lookup[key]=len(verts);verts.append([x+xs[q[0]],ys[q[1]],z+zs[q[2]]])
                quad.append(lookup[key])
            if (axis==1)==(sign>0):quad.reverse()
            faces.append(quad)
    e=parts.mesh(m,f's{index}_load_beam',verts,faces,parent,'rack')
    # This is concave: preserve cell-boundary winding instead of the helper's
    # convex-center heuristic, especially on the inside walls of the pockets.
    for i,face in enumerate(faces):e['faces'][str(i)]['vertices']=[str(k) for k in face]
    for label,poly in [('front',[(-1.25,1),(-1.12,1),(-1.12,1.18),(-1.25,1.09)]),
                       ('rear',[(.92,1),(1.05,1),(1.05,1.09),(.92,1.18)])]:
        parts.prism(m,f's{index}_rail_{label}',[(x+a,b) for a,b in poly],[z-.115,z+.115],2,parent,'rack')

def station(m,root,index,x,z):
    g=m.group(f'station_{index}',root,(x,0,z));box=lambda name,a,c,style='panel',**kw:m.box(f's{index}_{name}',(np.array(a)+[x,0,z]).tolist(),(np.array(c)+[x,0,z]).tolist(),g,style,**kw)
    # Compact fairing around the load beam, matching Bread's narrow rail silhouette.
    recessed_rail(m,g,index,x,z)
    pins=[]
    for j,lug in enumerate([-.45,.30]):
        # Pocket walls replace the long exposed cheeks.
        # Short travel inside the compact underside lock, no projecting actuator arm.
        box(f'lock_actuator_{j}',(lug-.06,1.01,.05),(lug+.06,1.16,.20),'rack')
        pin=m.group(f's{index}_release_pin_{j}',g,(x+lug,1.05,z));pins.append(pin['name'])
        m.box(f's{index}_pin_{j}',(x+lug-.025,1.025,z-.06),(x+lug+.025,1.075,z+.06),pin,'steel_light')
    return pins

def geometry(kind):
    shared.SIZE=SIZE;shared.paint=paint;shared.uid=uid
    m=shared.Model();m.atlas.free=[(1,1,254,126)]
    root=m.group(kind+'_rack_root');source=json.loads((SOURCE/'mk82.bbmodel').read_text(encoding='utf-8'))
    positions=[(0,0)] if kind=='single' else [(x,z) for x in [-1.98,1.98] for z in [-.90,0,.90]]
    channels={};payloads=[]
    for i,(x,z) in enumerate(positions,1):
        pins=station(m,root,i,x,z)
        p=payload(m,source,f'payload_{i:02d}',(x,0,z),root);payloads.append(p['uuid'])
        # Independent one-shot visual releases; no physical ejector simulation.
        order=[0,2,1,3,5,4][i-1] if kind=='six' else 0;t=.35+order*.35
        for pin in pins:channels[pin]={'position':[(0,[0,0,0]),(t,[0,0,0]),(t+.18,[0,0,1.92]),(3.8,[0,0,1.92])]}
        channels[p['name']]={'position':[(0,[0,0,0]),(t+.22,[0,0,0]),(t+.42,[0,-4,0]),(t+.82,[0,-24,0]),(t+1.12,[0,-44,0]),(3.8,[0,-44,0])]}
    if kind=='single':
        parts.prism(m,'airframe_mount',[(a,b-.14) for a,b in [(-.80,1.30),(.60,1.30),(.60,1.39),(.47,1.52),(-.67,1.52),(-.80,1.39)]],[-.07,.07],2,root,'rack_mount')
    else:
        # One central spine and two transverse saddles, not an overhead ladder.
        parts.prism(m,'central_spine',[(a,b-.14) for a,b in [(-2.68,1.40),(2.52,1.40),(2.52,1.49),(2.38,1.61),(-2.54,1.61),(-2.68,1.49)]],[-.14,.14],2,root,'rack')
        for i,x in enumerate([-1.98,1.98]):
            m.box(f'crossmember_{i}',(x-.24,1.16,-1.015),(x+.24,1.30,1.015),root,'rack')
            parts.prism(m,f'airframe_mount_{i}',[(x+a,b-.14) for a,b in [(-.43,1.59),(.43,1.59),(.43,1.68),(.30,1.79),(-.30,1.79),(-.43,1.68)]],[-.085,.085],2,root,'rack_mount')
    m.atlas.image.paste(Image.open(SOURCE/'mk82.png').convert('RGBA'),(0,128))
    d=m.data(kind+'_bomb_rack_loaded')
    for t in d['textures']:
        for k in ['name','path','relative_path']:t[k]=kind+'_rack.png'
    shared.rig.clip(d,'release_demo',3.8,channels)
    d['rack_study']={'capacity':len(positions),'slots':positions,'payload_roots':payloads,'forward_axis':'-X','mount_surface_y':1.38 if kind=='single' else 1.65,'visual_only':True,'revision':'recessed_lug_close_fit','rail_bottom_y':1.00,'shell_top_y':.93,'shell_rail_gap':.07}
    empty=copy.deepcopy(d);removed=set()
    def prune(nodes):
        keep=[]
        for n in nodes:
            if isinstance(n,dict) and n['uuid'] in payloads:
                for g in shared.rig.groups([n]):removed.update(c for c in g['children'] if isinstance(c,str))
            elif isinstance(n,dict):n['children']=prune(n['children']);keep.append(n)
            else:keep.append(n)
        return keep
    empty['outliner']=prune(empty['outliner']);empty['elements']=[e for e in empty['elements'] if e['uuid'] not in removed];empty['animations']=[]
    empty['name']=kind+'_bomb_rack_empty';return d,empty,m.atlas.image

def caption(im,title,sub):
    out=Image.new('RGB',(im.width,im.height+100),'#dce3e6');out.paste(im,(0,100));dr=ImageDraw.Draw(out)
    font=lambda s:ImageFont.truetype('C:/Windows/Fonts/msyh.ttc',s)
    dr.text((25,16),title,font=font(28),fill='#293f4a');dr.text((26,60),sub,font=font(17),fill='#536a75');return out

def export(d,kind,variant):
    name=kind+'_'+variant
    (OUT/(name+'.bbmodel')).write_text(json.dumps(d,indent=2),encoding='utf-8')
    data=json.loads((OUT/(name+'.bbmodel')).read_text(encoding='utf-8'))
    shared.OUT=OUT;shared.export_obj(data)
    obj=(OUT/'phalanx.obj').read_text().replace('phalanx.mtl',kind+'_rack.mtl').replace('usemtl phalanx','usemtl '+kind+'_rack')
    (OUT/(name+'.obj')).write_text(obj,encoding='utf-8')
    (OUT/(kind+'_rack.mtl')).write_text((OUT/'phalanx.mtl').read_text().replace('phalanx',kind+'_rack'),encoding='utf-8')
    (OUT/'phalanx.obj').unlink();(OUT/'phalanx.mtl').unlink()
    return data

def check(d,empty,kind):
    info=d['rack_study'];scene={b['name']:b['_points']/16 for b in shared.scene(d)}
    payload_boxes=[]
    for i,(x,z) in enumerate(info['slots'],1):
        points=np.concatenate([v for name,v in scene.items() if name.startswith(f'payload_{i:02d}__')]);payload_boxes.append((points.min(0),points.max(0)))
        for j,lug in enumerate([-.45,.30]):
            pin=scene[f's{i}_pin_{j}'];bridge=scene[f'payload_{i:02d}__lug_{j}_bridge']
            assert abs(pin[:,1].max()-bridge[:,1].min())<1e-6
            assert np.isclose(pin[:,0].mean(),x+lug)
            assert pin[:,2].min()<z-.045 and pin[:,2].max()>z+.045
    gaps=[]
    for i,(lo,hi) in enumerate(payload_boxes):
        for LO,HI in payload_boxes[i+1:]:
            sep=np.maximum(LO-hi,lo-HI);assert max(sep[[0,2]])>0
            gaps.append(float(max(sep[[0,2]])))
    for model in [d,empty]:
        ids={e['uuid'] for e in model['elements']};leaves=[c for g in shared.rig.groups(model['outliner']) for c in g['children'] if isinstance(c,str)]
        assert len(ids)==len(leaves)==len(set(leaves))
        for e in model['elements']:
            for f in e['faces'].values():
                v=[n for uv in f['uv'].values() for n in uv] if e['type']=='mesh' else f['uv']
                assert all(math.isfinite(n) and 0<=n<=256 for n in v)
    clip=d['animations'][0];fixed=[name for name in scene if not name.startswith('payload_') and '_pin_' not in name]
    for t in np.linspace(0,3.8,77):
        current={b['name']:b['_points']/16 for b in shared.scene(d,clip,float(t))}
        assert all(np.allclose(scene[name],current[name]) for name in fixed)
        for i in range(1,len(info['slots'])+1):
            name=f'payload_{i:02d}__mk82_shell';assert np.allclose(current[name][:,[0,2]],scene[name][:,[0,2]])
    return {'capacity':len(info['slots']),'loaded_elements':len(d['elements']),'empty_elements':len(empty['elements']),
            'lug_bridge_contacts':2*len(info['slots']),'min_payload_aabb_separation_blocks':min(gaps) if gaps else None,
            'sampled_poses':77,'fixed_structure_unchanged':True,'uv_and_references_valid':True,'gui_tested':False,'minecraft_tested':False}

def main():
    OUT.mkdir(exist_ok=True,parents=True);report={}
    for kind in ['single','six']:
        loaded,empty,atlas=geometry(kind);atlas.save(OUT/(kind+'_rack.png'))
        loaded=export(loaded,kind,'loaded');empty=export(empty,kind,'empty');report[kind]=check(loaded,empty,kind)
        view=[-.40,.62,1] if kind=='six' else [.25,.35,1]
        title='六发轰炸机弹舱挂架' if kind=='six' else '单发航弹挂架'
        caption(shared.render(loaded,atlas,view,(1500,900),reference=True),title,'独立双挂点 · 110KG 航弹 · 实际模型预览').save(OUT/(kind+'_loaded.png'))
        caption(shared.render(empty,atlas,view,(1400,800),reference=True),title+' / 空架','支架、挂点与投放通道').save(OUT/(kind+'_empty.png'))
        sheet=Image.new('RGB',(1600,1300),'#dce3e6')
        for i,(v,label) in enumerate([([0,.001,1],'侧视'),([0,1,.001],'俯视'),([-1,.001,0],'前视'),([1,.001,0],'后视')]):
            im=shared.render(loaded,atlas,v,(800,550));sheet.paste(caption(im,label,'装弹位置与连接检查'),((i%2)*800,(i//2)*650))
        sheet.save(OUT/(kind+'_multiview.png'))
        frames=[];pts=np.concatenate([b['_points'] for b in shared.scene(loaded)]);lo=pts.min(0);hi=pts.max(0);lo[1]-=45
        bounds=np.array([[x,y,z] for x in [lo[0],hi[0]] for y in [lo[1],hi[1]] for z in [lo[2],hi[2]]])
        for t in np.linspace(0,3.8,58):
            im=shared.render(loaded,atlas,view,(1000,800),clip=loaded['animations'][0],t=float(t),bounds=bounds)
            frames.append(caption(im,title+' / 投放示意','先解锁、后下落；循环重播，仅为美术动作'))
        frames[0].save(OUT/(kind+'_release.gif'),save_all=True,append_images=frames[1:]+[frames[-1]]*8,duration=66,loop=0,optimize=False)
        for i in [0,20,40,57]:frames[i].save(OUT/f'{kind}_release_{i:02d}.png')
    report['source_bomb_sha256']=hashlib.sha256((SOURCE/'mk82.bbmodel').read_bytes()).hexdigest()
    report['files']={p.name:hashlib.sha256(p.read_bytes()).hexdigest() for p in OUT.glob('*.bbmodel')}
    (OUT/'validation.json').write_text(json.dumps(report,indent=2),encoding='utf-8');print(json.dumps(report,indent=2),flush=True)

if __name__=='__main__':main()
