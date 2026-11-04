"""Local-only wall-rack adaptation and visual releases; full-size art payloads."""
from pathlib import Path
import sys,runpy,json,copy,uuid,hashlib,base64,math
import numpy as np
from PIL import Image,ImageDraw,ImageFont
HERE=Path(__file__).resolve().parent;ROOT=HERE.parents[1]
r=runpy.run_path(str(HERE.parent/'bomb_racks_20261104/build.py'),run_name='rack_dependency')
s=r['shared'];OUT=ROOT/'docs/ai/assets/heavy_bomber_bombs_20261104/rack_demo'
SOURCE=OUT.parent;SIZE=512;PITCH=1.65;BASE=-.16;LANE=.70;WALL=1.85;ARM_ROOT=1.79;SHIFT=.88;CYCLE=3.2;DURATION=3*CYCLE
SPECS={q['id']:q for q in json.loads((HERE/'specs.json').read_text(encoding='utf-8'))}
CONFIGS={'mixed':['heavy_3','heavy_2','heavy_1'],'all_240':['heavy_1']*3,'all_540':['heavy_2']*3,'all_870':['heavy_3']*3}
def uid(n):return str(uuid.uuid5(uuid.NAMESPACE_URL,'radaraddon:heavy-rack:'+n))
def shift(e,delta):
    delta=np.array(delta)*16;e['origin']=(np.array(e.get('origin',[0,0,0]))+delta).tolist()
    if e.get('type')=='mesh':e['vertices']={k:(np.array(v)+delta).tolist() for k,v in e['vertices'].items()}
    elif e.get('type')=='cube':
        for k in ['from','to']:e[k]=(np.array(e[k])+delta).tolist()

def payload(m,ident,slot,delta,parent):
    d=json.loads((SOURCE/(ident+'.bbmodel')).read_text(encoding='utf-8'));groups=list(s.rig.groups(d['outliner']))
    mapping={q['uuid']:uid(f'P{slot}:'+q['uuid']) for q in d['elements']+groups};i=int(ident[-1])-1;du,dv=i%2*256,i//2*256
    for e in d['elements']:
        e['uuid']=mapping[e['uuid']];e['name']=f'P{slot}__'+e['name'];shift(e,delta)
        for f in e['faces'].values():
            if isinstance(f['uv'],dict):f['uv']={k:[p[0]+du,p[1]+dv] for k,p in f['uv'].items()}
            else:f['uv']=[p+([du,dv][j%2]) for j,p in enumerate(f['uv'])]
    for g in groups:
        g['uuid']=mapping[g['uuid']];g['name']=f'P{slot}__'+g['name'];shift(g,delta);g['children']=[mapping[c] if isinstance(c,str) else c for c in g['children']]
    g=m.group(f'payload_{slot}',parent,delta);g['children']=d['outliner'];m.elements+=d['elements'];return g

def build(config):
    s.SIZE=SIZE;s.paint=r['paint'];s.uid=uid;m=s.Model();m.atlas.free=[(257,257,254,254)]
    for i in range(3):m.atlas.image.paste(Image.open(SOURCE/f'heavy_{i+1}.png'),((i%2)*256,(i//2)*256))
    root=m.group('wall_bay');channels={};slots=[]
    for level,ident in enumerate(CONFIGS[config]):
        base=BASE+level*PITCH;rad=SPECS[ident]['radius'];rail_dy=base+rad-.13
        tier=m.group(f'tier_{level}',root,(0,base,0));fixed=m.group(f'fixed_{level}',tier)
        arm_y=1.16+rail_dy
        for lane,sign in enumerate([-1,1]):
            slot=level*2+lane+1;z=sign*LANE
            z0,z1=sorted([sign*(WALL-.10),sign*WALL])
            m.box(f'fixed_{level}_wall_{lane}',(-.85,arm_y-.14,z0),(.80,arm_y+.14,z1),fixed,'rack')
            start=len(m.elements);pins=r['station'](m,tier,slot,0,z)
            slide=next(g for g in tier['children'] if isinstance(g,dict) and g['name']==f'station_{slot}')
            for e in m.elements[start:]:shift(e,[0,rail_dy,0])
            for g in s.rig.groups([slide]):shift(g,[0,rail_dy,0])
            p=payload(m,ident,slot,[0,base,z],tier)
            t=level*CYCLE+.28+lane*.30;drop=t+.23;retract=level*CYCLE+2.05;end=retract+.60
            for pin in pins:channels[pin]={'position':[(0,[0,0,0]),(t,[0,0,0]),(t+.18,[0,0,1.92])]}
            # Smooth accelerating display descent; actual game physics is not implemented.
            descent=[(0,[0,0,0]),(drop,[0,0,0])]+[(drop+u,[0,-16*7*u*u,0]) for u in [.15,.30,.45,.60,.80,1.0,1.2]]
            channels[p['name']]={'position':descent}
            channels[slide['name']]={'position':[(0,[0,0,0]),(retract,[0,0,0]),(end,[0,0,sign*SHIFT*16])]}
            for j,x in enumerate([-.65,.60]):
                g=m.group(f'arm_{slot}_{j}',tier,(x,arm_y,sign*ARM_ROOT));a,b=sorted([z,sign*ARM_ROOT])
                m.box(f'arm_{slot}_{j}',(x-.06,arm_y-.04,a),(x+.06,arm_y+.04,b),g,'rack')
                channels[g['name']]={'scale':[(0,[1,1,1]),(retract,[1,1,1]),(end,[1,1,(ARM_ROOT-LANE-SHIFT)/(ARM_ROOT-LANE)])]}
            slots.append(dict(slot=slot,level=level,lane=lane,prototype=ident,label=SPECS[ident]['label'],payload_root=p['uuid'],base_y=base,z=z,unlock=t,drop=drop,retract=retract,retracted=end))
    d=m.data(config+'_wall_rack');s.rig.clip(d,'bottom_to_top_release',DURATION,channels)
    for k in ['name','path','relative_path']:d['textures'][0][k]=config+'_atlas.png'
    d['rack_demo']={'capacity':6,'levels':3,'per_level':2,'payload_scale':1,'pitch':PITCH,'wall_planes_z':[-WALL,WALL],'retraction':SHIFT,'slots':slots,'reserved_xyz':[6,5,4],'visual_only':True,'source_geometry_unchanged':True}
    return d,m.atlas.image

def empty(d):
    q=copy.deepcopy(d);remove=set();roots={v['payload_root'] for v in d['rack_demo']['slots']}
    def prune(nodes):
        keep=[]
        for g in nodes:
            if isinstance(g,dict) and g['uuid'] in roots:remove.update(c for x in s.rig.groups([g]) for c in x['children'] if isinstance(c,str))
            elif isinstance(g,dict):g['children']=prune(g['children']);keep.append(g)
            else:keep.append(g)
        return keep
    q['outliner']=prune(q['outliner']);q['elements']=[e for e in q['elements'] if e['uuid'] not in remove];q['animations']=[];q['name']+='_empty';return q

def box(p):return p.min(0),p.max(0)
def separate(a,b,tol=1e-7):return np.any(np.maximum(a[0]-b[1],b[0]-a[1])>=-tol)

def verify(d):
    anim=d['animations'][0];sc=lambda t:{e['name']:e['_points']/16 for e in s.scene(d,anim,t)};initial=sc(0);slots=d['rack_demo']['slots']
    solids=[k for k in initial if not k.startswith('P')];fixed=[k for k in initial if k.startswith('fixed_')]
    boxes={v['slot']:box(np.concatenate([p for k,p in initial.items() if k.startswith(f'P{v["slot"]}__')])) for v in slots}
    assert all(separate(a,b) for i,a in boxes.items() for j,b in boxes.items() if j>i)
    for v in slots:
        n=v['slot'];source=json.loads((SOURCE/(v['prototype']+'.bbmodel')).read_text(encoding='utf-8'))
        # Compare every source point after the documented translation: never scale bombs.
        for e in s.scene(source):assert np.allclose(initial[f'P{n}__'+e['name']],e['_points']/16+[0,v['base_y'],v['z']])
        for j in range(2):
            pin=initial[f's{n}_pin_{j}'];bridge=initial[f'P{n}__lug_{j}_bridge']
            assert np.isclose(pin[:,1].max(),bridge[:,1].min())
            assert np.isclose(pin[:,0].mean(),bridge[:,0].mean())
            unlocked=sc(v['drop']);pin=unlocked[f's{n}_pin_{j}']
            assert pin[:,2].min()>v['z']+.045
            arm=initial[f'arm_{n}_{j}'];plate=initial[f'fixed_{v["level"]}_wall_{v["lane"]}']
            assert np.all(np.minimum(arm.max(0),plate.max(0))-np.maximum(arm.min(0),plate.min(0))>0)
        if v['level']:
            # More explicit complete lower-level slot selection, including fixed plates.
            lowerids=[p['slot'] for p in slots if p['level']<v['level']]
            lowernames=[k for k in solids if any(k.startswith(f's{x}_') or k.startswith(f'arm_{x}_') for x in lowerids) or any(k.startswith(f'fixed_{l}_') for l in range(v['level']))]
            assert all(separate(boxes[n],box(initial[k])) for k in lowernames),'Loaded upper payload intersects lower mount'
            at=sc(v['level']*CYCLE);lo,hi=boxes[n];lo=lo.copy();lo[1]=-12
            assert all(separate((lo,hi),box(at[k])) for k in lowernames),'Vertical path intersects retracted lower mount'
    allpts=np.concatenate(list(initial.values()));lo,hi=box(allpts)
    for t in np.linspace(0,DURATION,121):
        cur=sc(float(t));assert all(np.allclose(cur[k],initial[k]) for k in fixed)
        struct=np.concatenate([cur[k] for k in solids]);a,b=box(struct)
        assert np.all(a>=lo-1e-6) and np.all(b<=hi+1e-6),'Structure moved outside loaded envelope'
        for v in slots:
            n=v['slot'];p=np.concatenate([q for k,q in cur.items() if k.startswith(f'P{n}__')])
            assert np.allclose(cur[f'P{n}__shell'][:,[0,2]],initial[f'P{n}__shell'][:,[0,2]])
            displacement=initial[f'P{n}__shell'][0,1]-cur[f'P{n}__shell'][0,1]
            # During the initial 0.15-block drop, the lugs still occupy the
            # downward-open pockets. Check their actual clearance, rather than
            # treating the concave rail as a solid enclosing bounding box.
            if displacement<=.15:
                rail_bottom=1+v['base_y']+SPECS[v['prototype']]['radius']-.13
                for j,x in enumerate([-.45,.30]):
                    for suffix in ['bridge','leg_-1','leg_1']:
                        lug=cur[f'P{n}__lug_{j}_{suffix}'];active=lug[lug[:,1]>=rail_bottom-1e-7]
                        if len(active):
                            assert active[:,0].min()>=x-.10-1e-7 and active[:,0].max()<=x+.10+1e-7
                            assert active[:,2].min()>=v['z']-.05-1e-7 and active[:,2].max()<=v['z']+.05+1e-7
                            assert active[:,1].max()<=rail_bottom+.14+1e-7
            if displacement>.15:
                hits=[k for k in solids if not separate(box(p),box(cur[k]))]
                assert not hits,('Falling payload intersects mount',t,n,hits)
        pboxes=[box(np.concatenate([q for k,q in cur.items() if k.startswith(f'P{v["slot"]}__')])) for v in slots]
        assert all(separate(a,b) for i,a in enumerate(pboxes) for b in pboxes[i+1:]),'Falling payloads intersect'
    for q in [d,empty(d)]:
        ids=[e['uuid'] for e in q['elements']];leaves=[c for g in s.rig.groups(q['outliner']) for c in g['children'] if isinstance(c,str)]
        assert len(ids)==len(set(ids)) and sorted(ids)==sorted(leaves)
        for e in q['elements']:
            for f in e['faces'].values():
                uv=np.array(list(f['uv'].values()) if isinstance(f['uv'],dict) else f['uv']);assert np.isfinite(uv).all() and uv.min()>=0 and uv.max()<=SIZE
    return {'capacity':6,'payload_scale':1,'source_points_match':True,'loaded_xyz':(hi-lo).round(4).tolist(),'reserved_xyz':[6,5,4],'wall_planes':[-WALL,WALL],'sampled_poses':121,'pins_clear_before_drop':True,'initial_lug_pocket_clearance_checked':True,'supports_contact_wall_plates':True,'lower_racks_clear_upper_sweep':True,'sampled_falling_payloads_clear_structure_and_each_other':True,'fixed_plates_stable':True,'GUI_game':'NOT_RUN'}

def caption(im,title,sub):
    out=Image.new('RGB',(im.width,im.height+90),'#dce3e6');out.paste(im,(0,90));dr=ImageDraw.Draw(out);font=lambda n:ImageFont.truetype('C:/Windows/Fonts/msyh.ttc',n)
    dr.text((22,10),title,font=font(25),fill='#293f4a');dr.text((22,50),sub,font=font(16),fill='#536a75');return out

def export(d,name):
    (OUT/(name+'.bbmodel')).write_text(json.dumps(d,indent=2),encoding='utf-8');s.OUT=OUT;s.export_obj(d)
    for ext in ['obj','mtl']:
        p=OUT/('phalanx.'+ext);txt=p.read_text().replace('phalanx',name)
        if ext=='mtl':txt=txt.replace(name+'.png',d['textures'][0]['name'])
        (OUT/(name+'.'+ext)).write_text(txt,encoding='utf-8');p.unlink()

VIEW=[-.65,.35,1]
def stills():
    OUT.mkdir(parents=True,exist_ok=True);reports={}
    for config in CONFIGS:
        d,tex=build(config);tex.save(OUT/(config+'_atlas.png'));export(d,config+'_loaded');export(empty(d),config+'_empty')
        d=json.loads((OUT/(config+'_loaded.bbmodel')).read_text());reports[config]=verify(d)
        assert base64.b64decode(d['textures'][0]['source'].split(',')[1])==(OUT/(config+'_atlas.png')).read_bytes()
        label='混装六发：每档两枚' if config=='mixed' else config.split('_')[1]+'KG · 六发挂载'
        caption(s.render(d,tex,VIEW,(1200,1050)),label,'贴墙挂架加大版 · 原弹尺寸保留 · 宽4×高5×深6格预留').save(OUT/(config+'_loaded.png'))
        if config=='mixed':
            e=empty(d);caption(s.render(e,tex,VIEW,(1200,1050)),'两侧贴墙式挂架 / 空架','三层各两条挂轨 · 由飞机舱壁承托').save(OUT/'mixed_empty.png')
            sheet=Image.new('RGB',(1440,1160),'#dce3e6')
            for i,(v,title) in enumerate([([-1,0,0],'正视：三层各两发'),([0,.001,1],'侧视：三档载荷'),([0,1,.001],'俯视：两侧安装面'),(VIEW,'整体斜视')]):
                sheet.paste(caption(s.render(d,tex,v,(720,490)),title,'同一混装工程'),((i%2)*720,(i//2)*580))
            sheet.save(OUT/'mixed_views.png')
        print(config,reports[config],flush=True)
    (OUT/'validation.json').write_text(json.dumps(reports,indent=2),encoding='utf-8')

def motions():
    s.SIZE=SIZE
    for config in CONFIGS:
        d=json.loads((OUT/(config+'_loaded.bbmodel')).read_text());tex=Image.open(OUT/(config+'_atlas.png'));anim=d['animations'][0]
        pts=np.concatenate([e['_points'] for e in s.scene(d)]);lo,hi=box(pts);lo[1]=-25
        bounds=np.array([[x,y,z] for x in [lo[0],hi[0]] for y in [lo[1],hi[1]] for z in [lo[2],hi[2]]]);frames=[]
        for t in np.linspace(0,DURATION,97):
            level=min(2,int(t/CYCLE));stage='解锁与投放' if t%CYCLE<2.05 else '空挂轨向墙边收回'
            label='三档混装' if config=='mixed' else config.split('_')[1]+'KG 六发'
            im=caption(s.render(d,tex,VIEW,(760,760),clip=anim,t=float(t),bounds=bounds),label+f' / 第{level+1}层{stage}','下层 → 中层 → 上层；仅模型投放演示')
            frames.append(im.convert('P',palette=Image.Palette.ADAPTIVE,colors=128))
        frames[0].save(OUT/(config+'_release.gif'),save_all=True,append_images=frames[1:]+[frames[-1]]*6,duration=100,loop=0,disposal=2)
        if config=='mixed':
            sheet=Image.new('RGB',(1140,850),'#dce3e6')
            for j,i in enumerate([0,13,30,45,62,78]):sheet.paste(frames[i].convert('RGB').resize((380,425)),((j%3)*380,(j//3)*425))
            sheet.save(OUT/'release_keyframes.png')
        print(config,'GIF done',flush=True)

if __name__=='__main__':
    if '--animate' not in sys.argv:stills()
    if '--still' not in sys.argv:motions()
