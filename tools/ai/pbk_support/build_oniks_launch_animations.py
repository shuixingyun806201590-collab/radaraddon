"""Editable, visual-only hatch/canister animations; no game or weapon physics code."""
import base64
import copy
import hashlib
import inspect
import io
import json
import math
from pathlib import Path
import uuid
import zipfile

import numpy as np
from PIL import Image, ImageDraw
import build_rgm84_model as core

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / 'docs/ai/assets/oniks_launch_animations'
ASSETS = ROOT / 'docs/ai/assets'
STOWED = ASSETS / 'p800_oniks/launcher_set/stowed/stowed.bbmodel'
SOURCES = {
    '3s14': ASSETS / '3s14_vls/closed/closed.bbmodel',
    'twin_canister': ASSETS / 'p800_oniks/launcher_set/twin_launcher/twin_launcher.bbmodel',
    'single_canister': ASSETS / 'p800_oniks/launcher_set/canister/canister.bbmodel',
}


def uid(s):
    return str(uuid.uuid5(uuid.NAMESPACE_URL, 'radaraddon:oniks-animation:' + s))


def groups(nodes):
    for n in nodes:
        if isinstance(n, dict):
            yield n
            yield from groups(n.get('children', []))


def rot(angles):
    # All source cubes rotate around only one axis. Generic model uses ZYX.
    x,y,z=np.radians(angles);cx,sx=np.cos(x),np.sin(x);cy,sy=np.cos(y),np.sin(y);cz,sz=np.cos(z),np.sin(z)
    return np.array([[cz,-sz,0],[sz,cz,0],[0,0,1]]) @ np.array([[cy,0,sy],[0,1,0],[-sy,0,cy]]) @ np.array([[1,0,0],[0,cx,-sx],[0,sx,cx]])


def shift_model(d, delta):
    for e in d['elements']:
        for k in ('from', 'to', 'origin'):
            e[k] = (np.array(e.get(k,[0,0,0])) + delta).tolist()
    for g in groups(d['outliner']):
        g['origin'] = (np.array(g.get('origin',[0,0,0])) + delta).tolist()


def merge_missile(d, kind):
    m = json.loads(STOWED.read_text(encoding='utf-8'))
    # Keep one reusable demonstration missile, positioned by the chosen clip.
    base = [-13.8,-45.6,-4.65] if kind == '3s14' else ([-6.1,0,0] if kind == 'twin_canister' else [0,0,0])
    shift_model(m, base)
    remap = {n['uuid']: uid(kind + ':' + n['uuid']) for n in m['elements'] + list(groups(m['outliner']))}
    for e in m['elements']:
        e['uuid'] = remap[e['uuid']]
        e['name'] = 'oniks_' + e['name']
        for f in e['faces'].values():
            f['uv'][0] += 512; f['uv'][2] += 512
    for g in groups(m['outliner']):
        g['uuid'] = remap[g['uuid']]
        g['name'] = 'oniks_' + g['name']
        g['children'] = [remap[n] if isinstance(n,str) else n for n in g['children']]
    missile = m['outliner'][0]
    missile['name'] = 'ONIKS_DEMO'
    d['elements'].extend(m['elements']); d['outliner'].append(missile)
    atlas = Image.new('RGBA',(1024,1024))
    for source, offset in ((d,0),(m,512)):
        im = Image.open(io.BytesIO(base64.b64decode(source['textures'][0]['source'].split(',')[1])))
        atlas.paste(im,(offset,0))
    path = OUT / f'{kind}_atlas.png';atlas.save(path)
    d['textures'] = [dict(name=path.name,path=path.name,relative_path=path.name,uuid=uid(kind+':atlas'),id='0',
                          width=1024,height=1024,uv_width=1024,uv_height=1024,mode='bitmap',saved=True,
                          source='data:image/png;base64,'+base64.b64encode(path.read_bytes()).decode())]
    for e in d['elements']:
        e['box_uv'] = False
        for f in e['faces'].values():f['texture']=0
    d['meta'] = dict(format_version='4.10',model_format='free',box_uv=False)
    d['resolution'] = dict(width=1024,height=1024)
    d['name'] = kind + '_oniks_animated'
    d['model_identifier'] = d['name'];d['animations']=[]
    return atlas, missile, base


def clip(d, name, length, channels):
    anim = dict(uuid=uid(d['name']+':'+name),name=name,loop='hold',override=False,length=length,snapping=20,animators={})
    index = {g['name']:g for g in groups(d['outliner'])}
    for bone, streams in channels.items():
        frames=[]
        for channel, samples in streams.items():
            for time, val in samples:
                # BB <5 uses inverted animation X position and X/Y rotation.
                # Static bone/cube angles are unchanged. BB 5's compatibility loader
                # converts these fields back to the renderer convention below.
                val=list(val)
                if channel in ('position','rotation'):val[0]*=-1
                if channel=='rotation':val[1]*=-1
                frames.append(dict(uuid=uid(f'{d["name"]}:{name}:{bone}:{channel}:{time}'),channel=channel,time=time,
                                   interpolation='linear',data_points=[dict(zip('xyz',val))]))
        anim['animators'][index[bone]['uuid']] = dict(name=bone,type='bone',keyframes=frames)
    d['animations'].append(anim)
    return anim


def smooth_samples(a,b,t0,t1,count=12):
    a=np.array(a);b=np.array(b)
    return [(round(t0+(t1-t0)*i/count,6),(a+(b-a)*((i/count)**2*(3-2*i/count))).tolist()) for i in range(count+1)]


def animations(d, kind, base):
    if kind == '3s14':
        for i in range(8):
            name=f'hatch_{i+1}'; angle=(-100 if i<4 else 100)
            opened=smooth_samples([0,0,0],[angle,0,0],.3,1.5)
            for action, end in [('open',angle),('close',0)]:
                start=0 if action=='open' else angle
                clip(d,f'{name}_{action}',1.2,{name:{'rotation':smooth_samples([start,0,0],[end,0,0],0,1.2)}})
            x=[-13.8,-4.6,4.6,13.8][i%4];z=-4.65 if i<4 else 4.65
            dx=x-base[0];dz=z-base[2]
            travel=[(0,[dx,0,dz]),(1.8,[dx,0,dz]),(2.4,[dx,15,dz]),(3.1,[dx,55,dz]),
                    (3.8,[dx,115,dz]),(4.5,[dx,190,dz]),(5.0,[dx,260,dz]),(6.5,[dx,260,dz])]
            # Close only after the entire 86-unit stowed missile clears the deck.
            keys=[(0,[0,0,0])]+opened+[(4.6,[angle,0,0])]+smooth_samples([angle,0,0],[0,0,0],4.7,5.9)+[(6.5,[0,0,0])]
            clip(d,f'launch_cell_{i+1:02d}',6.5,{name:{'rotation':keys},'ONIKS_DEMO':{'position':travel}})
    else:
        for side, dx, sign in ([('left',0,-1),('right',12.2,1)] if kind=='twin_canister' else [('single',0,-1)]):
            cap=f'{side}_front_cap' if kind=='twin_canister' else 'front_cap'
            # Art-only removable endcap, not an invented real hinge.
            capkeys=[(0,[0,0,0]),(.3,[0,0,0]),(.75,[0,8,0]),(1.5,[sign*17,12,0]),(6.5,[sign*17,12,0])]
            clip(d,f'cap_{side}_open',1.5,{cap:{'position':capkeys[:-1]}})
            clip(d,f'cap_{side}_reset',1.5,{cap:{'position':[(0,[sign*17,12,0]),(.75,[0,8,0]),(1.5,[0,0,0])]}})
            clip(d,f'launch_{side}',6.5,{cap:{'position':capkeys},'ONIKS_DEMO':{'position':[
                (0,[dx,0,0]),(1.8,[dx,0,0]),(2.4,[dx,15,0]),(3.1,[dx,55,0]),
                (3.8,[dx,115,0]),(4.5,[dx,190,0]),(5.0,[dx,260,0]),(6.5,[dx,260,0])]}})


def sample(anim, ident, channel, t):
    keys=sorted([k for k in anim.get('animators',{}).get(ident,{}).get('keyframes',[]) if k['channel']==channel],key=lambda k:k['time'])
    if not keys:return np.array([1.,1.,1.] if channel=='scale' else [0.,0.,0.])
    def val(k):
        v=np.array([float(k['data_points'][0][a]) for a in 'xyz'])
        if channel in ('position','rotation'):v[0]*=-1
        if channel=='rotation':v[1]*=-1
        return v
    if t<=keys[0]['time']:return val(keys[0])
    for a,b in zip(keys,keys[1:]):
        if t<=b['time']:return val(a)+(val(b)-val(a))*(t-a['time'])/(b['time']-a['time'])
    return val(keys[-1])


def scene(d, anim, t):
    elems={e['uuid']:e for e in d['elements']};result=[]
    def walk(nodes, parent):
        for n in nodes:
            if isinstance(n,dict):
                p=np.array(n.get('origin',[0,0,0]),float)
                r=rot(np.array(n.get('rotation',[0,0,0]))+sample(anim,n['uuid'],'rotation',t))
                s=sample(anim,n['uuid'],'scale',t);r=r@np.diag(s)
                matrix=np.eye(4);matrix[:3,:3]=r
                matrix[:3,3]=p-r@p+sample(anim,n['uuid'],'position',t)
                walk(n['children'],parent@matrix)
            else:
                e=elems[n];x,y,z=e['from'];X,Y,Z=e['to']
                pts=np.array([[x,y,z],[X,y,z],[X,Y,z],[x,Y,z],[x,y,Z],[X,y,Z],[X,Y,Z],[x,Y,Z]],float)
                p=np.array(e.get('origin',[0,0,0]));pts=(pts-p)@rot(e.get('rotation',[0,0,0])).T+p
                pts=pts@parent[:3,:3].T+parent[:3,3]
                result.append(dict(name=e['name'],uuid=n,_points=pts,faces={k:v['uv'] for k,v in e['faces'].items()},group='visual'))
    walk(d['outliner'],np.eye(4))
    return result


def fixed_renderer():
    # Reuse the established textured z-buffer, changing only camera auto-fit and orientation.
    src=inspect.getsource(core.render).replace('def render(', 'def render_fixed(')
    src=src.replace('if abs(direction[1])<.95:right,up=up,-right','if False:right,up=up,-right')
    src=src.replace('pts=np.concatenate([world_points(b)@basis.T for b in active])', 'pts=CAMERA_POINTS@basis.T')
    env=dict(core.__dict__);env['world_points']=lambda b:b['_points'];env['SIZE']=1024
    exec(src,env)
    return env


def render_sequence(d, atlas, kind):
    name='launch_cell_06' if kind=='3s14' else ('launch_left' if kind=='twin_canister' else 'launch_single')
    anim=next(a for a in d['animations'] if a['name']==name)
    env=fixed_renderer();frames=[];thumbs=[]
    # Fixed camera deliberately lets the departing missile leave frame; no zoom during launch.
    floor=-94 if kind=='3s14' else -49;top=105 if kind=='3s14' else 150
    bounds=np.array([[x,y,z] for x in [-30,30] for y in [floor,top] for z in [-20,20]])
    close_bounds=np.array([[x,y,z] for x in [-22,22] for y in [-4,19] for z in [-15,15]])
    for idx,t in enumerate(np.linspace(0,6.5,66)):
        boxes=scene(d,anim,float(t));env['BOXES']=boxes;env['CAMERA_POINTS']=bounds
        full=env['render_fixed'](atlas,[.7,.28,1],430,720)
        if kind=='3s14':
            env['CAMERA_POINTS']=close_bounds
            close=env['render_fixed'](atlas,[.65,1.2,1],600,380)
        else:
            env['CAMERA_POINTS']=np.array([[x,y,z] for x in [-30,20] for y in [37,70] for z in [-12,12]])
            close=env['render_fixed'](atlas,[.65,.8,1],600,380)
        canvas=Image.new('RGB',(1040,810),(18,28,37));canvas.paste(full,(0,65));canvas.paste(close,(435,90))
        dr=ImageDraw.Draw(canvas)
        title='3S14 / SINGLE CELL 06' if kind=='3s14' else ('P-800 / LEFT CANISTER' if kind=='twin_canister' else 'P-800 / SINGLE CANISTER')
        dr.text((25,16),title,font=core.font(26),fill='#edf0e9')
        dr.text((455,475),'HATCH DETAIL' if kind=='3s14' else 'REMOVABLE CAP / ART MOTION',font=core.font(19),fill='#9bced6')
        phase='READY' if t<.3 else ('OPENING' if t<1.5 else ('CLEAR / READY' if t<1.8 else ('MISSILE EXIT' if t<4.5 else ('CLOSING' if kind=='3s14' and t<5.9 else 'COMPLETE'))))
        dr.text((455,525),f'{t:04.1f}s   {phase}',font=core.font(24),fill='#edf0e9')
        dr.text((455,575),'Other hatches remain closed.' if kind=='3s14' else 'Endcap motion is illustrative.',font=core.font(18),fill='#a7b6be')
        dr.text((455,610),'Folded missile / independent animation tracks',font=core.font(17),fill='#a7b6be')
        dr.text((25,777),'VISUAL ASSET DEMO  |  Editorial timing  |  Playback repeats from a fresh scene',font=core.font(16),fill='#89a0ac')
        frames.append(canvas)
        if idx in [0,12,22,32,40,59]:thumbs.append(canvas.copy())
        if idx%15==0:print(f'{kind} frame {idx}/65',flush=True)
    frames[0].save(OUT/f'{kind}_launch.gif',save_all=True,append_images=frames[1:],duration=100,loop=0,optimize=False)
    sheet=Image.new('RGB',(1560,810),(18,28,37))
    for i,f in enumerate(thumbs):sheet.paste(f.resize((520,405),Image.Resampling.LANCZOS),((i%3)*520,(i//3)*405))
    sheet.save(OUT/f'{kind}_storyboard.png')
    frames[32].save(OUT/f'{kind}_preview.png')


def validate(d, kind):
    ids={e['uuid'] for e in d['elements']};gs={g['uuid']:g for g in groups(d['outliner'])}
    assert len(ids)==len(d['elements']) and not ids.intersection(gs)
    leaves=[c for g in gs.values() for c in g['children'] if isinstance(c,str)]
    assert len(leaves)==len(set(leaves)) and set(leaves)==ids
    for a in d['animations']:
        assert set(a['animators']).issubset(gs)
        for b,an in a['animators'].items():
            for k in an['keyframes']:
                assert 0<=k['time']<=a['length']
                assert all(math.isfinite(float(v)) for v in k['data_points'][0].values())
    missile=next(g for g in gs.values() if g['name']=='ONIKS_DEMO')
    launch=[a for a in d['animations'] if a['name'].startswith('launch_')]
    # Targeted interval checks, using the serialized tracks consumed by the preview.
    for a in launch:
        moving=[gs[k]['name'] for k in a['animators'] if k!=missile['uuid']]
        assert len(moving)==1
        assert sample(a,missile['uuid'],'position',1.8)[1]==0
        assert sample(a,missile['uuid'],'position',3.8)[1]>90
        for t in [0,.75,1.5,1.8,3.1,4.6,5.3,6.5]:
            assert all(np.isfinite(b['_points']).all() for b in scene(d,a,t))
        if kind=='3s14':
            h=next(k for k in a['animators'] if k!=missile['uuid'])
            assert abs(sample(a,h,'rotation',1.8)[0])==100
            assert abs(sample(a,h,'rotation',4.6)[0])==100
            assert abs(sample(a,h,'rotation',5.9)[0])<1e-7
            # At launch, each open lid is entirely outside the missile's +-3.7 section.
            g=gs[h];sign=-1 if g['origin'][2]<0 else 1;cellz=sign*4.65
            lidids=set(g['children'])
            lid=np.concatenate([b['_points'] for b in scene(d,a,1.8) if b['uuid'] in lidids])
            assert lid[:,2].max()<cellz-3.7 if sign<0 else lid[:,2].min()>cellz+3.7
    return dict(cuboids=len(ids),groups=len(gs),clips=len(d['animations']),launch_options=len(launch),
                checks='PASS: UUIDs/hierarchy, finite poses, independent covers, launch delay, full tail clearance before hatch closure',
                pending=['Blockbench GUI playback','Minecraft animation/render integration'],
                units='Authoring 10 units/metre; metre-scale file 16 units/metre')


def scaled(d):
    d=copy.deepcopy(d)
    for e in d['elements']:
        for k in ['from','to','origin']:e[k]=[v*1.6 for v in e[k]]
    for g in groups(d['outliner']):g['origin']=[v*1.6 for v in g['origin']]
    for a in d['animations']:
        for b in a['animators'].values():
            for k in b['keyframes']:
                if k['channel']=='position':
                    for axis in 'xyz':k['data_points'][0][axis]*=1.6
    return d


def main():
    import argparse
    p=argparse.ArgumentParser();p.add_argument('--no-preview',action='store_true');args=p.parse_args()
    OUT.mkdir(parents=True,exist_ok=True);report={}
    hashes={str(p.relative_to(ROOT)):hashlib.sha256(p.read_bytes()).hexdigest() for p in [STOWED,*SOURCES.values()]}
    for kind,path in SOURCES.items():
        d=json.loads(path.read_text(encoding='utf-8'));atlas,missile,base=merge_missile(d,kind);animations(d,kind,base)
        (OUT/f'{kind}_animated.bbmodel').write_text(json.dumps(d,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
        metre=scaled(d)
        (OUT/f'{kind}_metre_scale.bbmodel').write_text(json.dumps(metre,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
        report[kind]=validate(d,kind)
        assert [a['name'] for a in metre['animations']]==[a['name'] for a in d['animations']]
        a=next(a for a in d['animations'] if a['name'].startswith('launch_'));b=next(b for b in metre['animations'] if b['name']==a['name'])
        for t in [0,1.2,3.2,5.2]:
            assert all(np.allclose(q['_points']*1.6,r['_points']) for q,r in zip(scene(d,a,t),scene(metre,b,t)))
        if not args.no_preview:render_sequence(d,atlas,kind)
        print(kind,report[kind],flush=True)
    assert all(hashlib.sha256((ROOT/p).read_bytes()).hexdigest()==v for p,v in hashes.items())
    report['input_sha256']=hashes
    report['output_sha256']={p.name:hashlib.sha256(p.read_bytes()).hexdigest() for p in OUT.iterdir()
                             if p.is_file() and p.suffix not in ('.zip',) and p.name!='validation.json'}
    (OUT/'validation.json').write_text(json.dumps(report,indent=2)+'\n',encoding='utf-8')
    with zipfile.ZipFile(OUT/'ONIKS_LAUNCH_ANIMATIONS_v1.zip','w',zipfile.ZIP_DEFLATED) as z:
        for f in OUT.iterdir():
            if f.is_file() and f.suffix!='.zip':z.write(f,f.name)


if __name__=='__main__':main()
