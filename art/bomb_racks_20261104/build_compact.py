"""Opposing wall mounts: two bombs per tier, three tiers, within 2 x 2 x 2 blocks."""
from pathlib import Path
import runpy,copy,json,uuid,hashlib
import numpy as np
from PIL import Image
HERE=Path(__file__).resolve().parent
r=runpy.run_path(str(HERE/'build.py'),run_name='compact_dependency');s=r['shared'];OUT=r['OUT']
SCALE=.5;SHIFT=.32;LANE=.48;OUTER=.96;CYCLE=2.4
PITCH=2/3;BASE_Y=-.28
def tier_y(level):return level*PITCH+BASE_Y
def uid(n):return str(uuid.uuid5(uuid.NAMESPACE_URL,'radaraddon:compact-six:'+n))

def attach(m,source,level,lane,parent):
    d=copy.deepcopy(source);prefix=f'L{level}_B{lane}_';delta=np.array([0,tier_y(level)+.12,(-1 if lane==0 else 1)*LANE])*16
    mapping={e['uuid']:uid(prefix+e['uuid']) for e in d['elements']}
    mapping.update({g['uuid']:uid(prefix+g['uuid']) for g in s.rig.groups(d['outliner'])})
    for e in d['elements']:
        e['name']=prefix+e['name'];e['uuid']=mapping[e['uuid']]
        e['origin']=(np.array(e['origin'])*SCALE+delta).tolist()
        if e['type']=='mesh':e['vertices']={k:(np.array(v)*SCALE+delta).tolist() for k,v in e['vertices'].items()}
        else:
            for k in ['from','to']:e[k]=(np.array(e[k])*SCALE+delta).tolist()
        m.elements.append(e)
    for g in s.rig.groups(d['outliner']):
        g['name']=prefix+g['name'];g['uuid']=mapping[g['uuid']];g['origin']=(np.array(g['origin'])*SCALE+delta).tolist()
        g['children']=[mapping[c] if isinstance(c,str) else c for c in g['children']]
    slide=d['outliner'][0];slide['name']=prefix+'slide'
    payload=next(g for g in slide['children'] if isinstance(g,dict) and g['name']==prefix+'payload_01')
    slide['children'].remove(payload);payload['name']=prefix+'payload'
    parent['children'] += [slide,payload]
    return prefix,payload['uuid']

def build(levels=3):
    source,_,atlas=r['geometry']('single')
    s.SIZE=512;m=s.Model();m.atlas.image.paste(atlas,(0,0));m.atlas.free=[(1,258,510,252)]
    root=m.group('compact_bay');channels={};payloads=[]
    for level in range(levels):
        y=tier_y(level)
        tier=m.group(f'tier_{level}',root,(0,y,0));fixed=m.group(f'L{level}_fixed',tier)
        box=lambda name,lo,hi,style='rack':m.box(f'L{level}_fixed_{name}',(np.array(lo)+[0,y,0]).tolist(),(np.array(hi)+[0,y,0]).tolist(),fixed,style)
        for sign in [-1,1]:
            # Thin plates lie against the existing bay walls at Z=+/-1.
            # The aircraft/player-built walls provide support; no freestanding
            # corner posts, perimeter crossbars, or common central backbone.
            z0,z1=sorted([sign*.94,sign*1.0])
            box(f'wall_plate_{sign}',(-.34,.67,z0),(.34,.94,z1))
        for lane,sign in enumerate([-1,1]):
            prefix,payload=attach(m,source,level,lane,tier);payloads.append(payload)
            t=level*CYCLE+.30+lane*.30;start=level*CYCLE+1.7;end=level*CYCLE+2.1
            for j in [0,1]:channels[prefix+f's1_release_pin_{j}']={'position':[(0,[0,0,0]),(t,[0,0,0]),(t+.18,[0,0,.96])]}
            channels[prefix+'payload']={'position':[(0,[0,0,0]),(t+.22,[0,0,0]),(t+.45,[0,-8,0]),(t+1.,[0,-64,0])]}
            channels[prefix+'slide']={'position':[(0,[0,0,0]),(start,[0,0,0]),(end,[0,0,sign*SHIFT*16])]}
            for j,x in enumerate([-.18,.18]):
                g=m.group(prefix+f'telescope_{j}',tier,(x,y+.82,sign*OUTER))
                z0,z1=sorted([sign*LANE,sign*OUTER])
                m.box(prefix+f'arm_{j}',(x-.04,y+.79,z0),(x+.04,y+.85,z1),g,'rack')
                channels[g['name']]={'scale':[(0,[1,1,1]),(start,[1,1,1]),(end,[1,1,(OUTER-LANE-SHIFT)/(OUTER-LANE)])]}
    d=m.data(f'compact_{levels}_tiers');s.rig.clip(d,'bottom_to_top_release',levels*CYCLE,channels)
    for tex in d['textures']:
        for key in ['name','path','relative_path']:tex[key]='compact_rack.png'
    d['compact_study']={'levels':levels,'bombs_per_level':2,'capacity':levels*2,'bounds_blocks':[2,levels*PITCH,2],
                        'axes':'X depth, Y height, Z width','tier_pitch':PITCH,'payload_scale':SCALE,
                        'payload_roots':payloads,'retraction_per_side':SHIFT,'visual_only':True,
                        'mount_type':'opposing_wall_plates','mount_planes_z':[-1,1],'external_walls_required':True}
    return d,m.atlas.image

def empty_copy(d):
    e=copy.deepcopy(d);removed=set();payloads=set(d['compact_study']['payload_roots'])
    def prune(nodes):
        result=[]
        for g in nodes:
            if isinstance(g,dict) and g['uuid'] in payloads:
                removed.update(c for p in s.rig.groups([g]) for c in p['children'] if isinstance(c,str))
            elif isinstance(g,dict):g['children']=prune(g['children']);result.append(g)
            else:result.append(g)
        return result
    e['outliner']=prune(e['outliner']);e['elements']=[v for v in e['elements'] if v['uuid'] not in removed];e['animations']=[]
    return e

def verify(d):
    n=d['compact_study']['levels'];clip=d['animations'][0]
    scene=lambda t:{v['name']:v['_points']/16 for v in s.scene(d,clip,t)}
    initial=scene(0);bounds=lambda p:(p.min(0),p.max(0))
    def separate(a,b):return np.any(np.maximum(a[0]-b[1],b[0]-a[1])>=-1e-7)
    pts=np.concatenate(list(initial.values()));lo,hi=bounds(pts)
    assert np.all(lo>=np.array([-1,0,-1])-1e-7) and np.all(hi<=np.array([1,n*PITCH,1])+1e-7)
    assert not any('_post_' in k or '_end_tie_' in k or '_side_rail_' in k for k in initial)
    for level in range(n):
        for sign in [-1,1]:
            plate=initial[f'L{level}_fixed_wall_plate_{sign}']
            assert np.isclose((plate[:,2].min() if sign<0 else plate[:,2].max()),sign)
            for j in [0,1]:
                lane=0 if sign<0 else 1
                arm=initial[f'L{level}_B{lane}_arm_{j}']
                assert np.all(np.minimum(plate.max(0),arm.max(0))-np.maximum(plate.min(0),arm.min(0))>0),'Arm is not attached to wall plate'
    fixed=[k for k in initial if '_fixed_' in k];structure=[k for k in initial if 'payload_01__' not in k]
    payload_boxes=[]
    for level in range(n):
        for lane in [0,1]:
            prefix=f'L{level}_B{lane}_payload_01__'
            payload_boxes.append(bounds(np.concatenate([p for k,p in initial.items() if k.startswith(prefix)])))
    assert all(separate(a,b) for i,a in enumerate(payload_boxes) for b in payload_boxes[i+1:])
    # The tighter tier spacing must clear even fully loaded lower mounts before
    # any release or retraction, not merely at the end of the animation.
    for level in range(1,n):
        lower=[bounds(p) for k,p in initial.items() if k.startswith(f'L{level-1}_') and 'payload_01__' not in k]
        assert all(separate(payload_boxes[level*2+lane],b) for lane in [0,1] for b in lower)
    for level in range(1,n):
        clear=scene(level*CYCLE)
        lower=[bounds(p) for k,p in clear.items() if any(k.startswith(f'L{j}_') for j in range(level)) and 'payload_01__' not in k]
        for lane in [0,1]:
            low,high=payload_boxes[level*2+lane];low=low.copy();low[1]-=4
            assert all(separate((low,high),b) for b in lower),'Lower rack obstructs upper payload'
        for sign in [-1,1]:
            assert np.isclose(initial[f'L{level}_fixed_wall_plate_{sign}'][:,1].mean()-initial[f'L{level-1}_fixed_wall_plate_{sign}'][:,1].mean(),PITCH)
    for t in np.linspace(0,n*CYCLE,97):
        cur=scene(float(t));assert all(np.allclose(cur[k],initial[k]) for k in fixed)
        moving=np.concatenate([cur[k] for k in structure]);a,b=bounds(moving)
        assert np.all(a>=lo-1e-7) and np.all(b<=hi+1e-7),'Retraction exceeds footprint'
        for level in range(n):
            for lane in [0,1]:
                k=f'L{level}_B{lane}_payload_01__mk82_shell'
                assert np.allclose(cur[k][:,[0,2]],initial[k][:,[0,2]])
    for model in [d,empty_copy(d)]:
        leaves=[c for g in s.rig.groups(model['outliner']) for c in g['children'] if isinstance(c,str)]
        assert len(leaves)==len(set(leaves))==len(model['elements'])
        assert set(leaves)=={e['uuid'] for e in model['elements']}
        for e in model['elements']:
            for f in e['faces'].values():
                uv=np.array(list(f['uv'].values()) if isinstance(f['uv'],dict) else f['uv'])
                assert np.isfinite(uv).all() and uv.min()>=0 and uv.max()<=512
    return {'levels':n,'bombs_per_level':2,'capacity':n*2,'loaded_bounds_blocks':(hi-lo).tolist(),
            'structure_stays_inside_bounds':True,'sampled_poses':97,'upper_sweeps_clear_retracted_lower_racks':True,
            'payloads_do_not_follow_retraction':True,'wall_mount_pitch_blocks':PITCH,'arms_attach_to_wall_plates':True,
            'reserved_bounds_blocks':[2,n*PITCH,2],'loaded_y_range_blocks':[float(lo[1]),float(hi[1])],
            'loaded_upper_payloads_clear_lower_mounts':True,
            'mount_planes_z':[-1,1],'no_perimeter_frame':True,'payload_scale':SCALE,'minecraft_tested':False}

def main():
    report={}
    for levels,label in [(1,'pair'),(3,'six')]:
        d,tex=build(levels);tex.save(OUT/'compact_rack.png');e=empty_copy(d)
        d=r['export'](d,'compact',label+'_loaded');r['export'](e,'compact',label+'_empty');report[label]=verify(d)
        title='双侧贴墙 / 单层两发' if levels==1 else '双侧贴墙 / 三层六发'
        view=[-.55,.32,1]
        for data,state in [(d,'loaded'),(e,'empty')]:
            r['caption'](s.render(data,tex,view,(1200,1100)),title+(' / 空挂架' if state=='empty' else ''),'2×2×2 格内 · 实际高约 1.99 格 · 三层共六发' if levels==3 else '两侧底座贴墙 · 层距 2/3 格').save(OUT/f'compact_{label}_{state}.png')
        if levels==3:
            sheet=Image.new('RGB',(1600,1100),'#dce3e6')
            for i,(v,title2) in enumerate([([-1,0,0],'正视：三层压入高 2 格'),([0,0,1],'侧视：深 2 格，高 2 格'),([0,1,.001],'俯视：2×2 格'),(view,'三层六发 / 高 2 格')]):
                im=s.render(d,tex,v,(800,450));sheet.paste(r['caption'](im,title2,'同一导出工程'),((i%2)*800,(i//2)*550))
            sheet.save(OUT/'compact_multiview.png')
            camera=np.array([[x,y,z] for x in [-16,16] for y in [-10,32] for z in [-16,16]])
            frames=[]
            for t in np.linspace(0,7.2,97):
                layer=min(2,int(t/CYCLE));stage='投放' if t%CYCLE<1.7 else '挂轨短距收回'
                im=s.render(d,tex,view,(850,850),clip=d['animations'][0],t=float(t),bounds=camera)
                frames.append(r['caption'](im,f'三层六发 / 第 {layer+1} 层{stage}','下层 → 中层 → 上层；仅模型动作演示'))
            frames[0].save(OUT/'compact_release.gif',save_all=True,append_images=frames[1:],duration=75,loop=0,optimize=False)
            for i in [0,30,62,96]:frames[i].save(OUT/f'compact_release_{i:02d}.png')
    report['files']={p.name:hashlib.sha256(p.read_bytes()).hexdigest() for p in OUT.glob('compact_*.bbmodel')}
    (OUT/'compact_validation.json').write_text(json.dumps(report,indent=2),encoding='utf-8');print(json.dumps(report,indent=2))
if __name__=='__main__':main()
