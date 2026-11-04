"""Stackable six-place game-art bays: empty trays park sideways before upper release."""
from pathlib import Path
import runpy,copy,json,uuid,hashlib
import numpy as np
from PIL import Image
HERE=Path(__file__).resolve().parent
r=runpy.run_path(str(HERE/'build.py'),run_name='rack_stack_dependency')
s=r['shared'];OUT=r['OUT'];PITCH=2.;TRAVEL=3.
def ident(name):return str(uuid.uuid5(uuid.NAMESPACE_URL,'radaraddon:stack-bay:'+name))

def module():
    d,_,tex=r['geometry']('six');d['animations']=[]
    s.SIZE=512;m=s.Model();m.atlas.image.paste(tex,(0,0));m.atlas.free=[(1,258,510,252)]
    root=m.group('module');fixed=m.group('fixed_frame',root)
    tray=d['outliner'][0];tray['name']='sliding_tray'
    payloads=[g for g in tray['children'] if isinstance(g,dict) and g['name'].startswith('payload_')]
    tray['children']=[g for g in tray['children'] if g not in payloads]
    root['children'] += [tray]+payloads
    m.elements.extend(d['elements'])
    # Guideways stay beyond the full bomb/tail X envelope. The lateral parking
    # zone remains empty and is part of the module's required installation space.
    for side in [-1,1]:
        x=side*4.0
        m.box(f'guide_{side}',(x-.10,1.26,-1.60),(x+.10,1.38,4.60),fixed,'rack')
        m.box(f'tray_end_{side}',(x-.20,1.38,-1.52),(x+.20,1.52,1.52),tray,'rack')
        px=side*4.35
        for zside in [-1,1]:
            z=zside*1.5
            m.box(f'post_{side}_{zside}',(px-.09,0,z-.09),(px+.09,2,z+.09),fixed,'rack')
            m.box(f'guide_bracket_{side}_{zside}',(min(x,px)-.10,1.24,z-.10),(max(x,px)+.10,1.38,z+.10),fixed,'rack')
            for y,label in [(0,'lower'),(1.90,'upper')]:
                m.box(f'join_{label}_{side}_{zside}',(px-.14,y,z-.14),(px+.14,y+.10,z+.14),fixed,'steel')
        # Two short braces explain the guide extension's support.
        m.beam(f'guide_brace_{side}',[x,.40,1.5],[x,1.27,3.0],.10,fixed,'rack')
        m.box(f'guide_brace_foot_{side}',(min(x,px)-.10,.38,1.4),(max(x,px)+.10,.50,1.6),fixed,'rack')
    for zside in [-1,1]:
        z=zside*.96
        m.box(f'tray_longitudinal_{zside}',(-3.85,1.22,z-.07),(3.85,1.40,z+.07),tray,'rack')
    out=m.data('stack_module');out['animations']=[]
    for t in out['textures']:
        for key in ['name','path','relative_path']:t[key]='stack_rack.png'
    return out,m.atlas.image

def clone_level(source,level):
    d=copy.deepcopy(source);prefix=f'L{level}_';delta=np.array([0,level*PITCH*16,0])
    mapping={e['uuid']:ident(prefix+e['uuid']) for e in d['elements']}
    mapping.update({g['uuid']:ident(prefix+g['uuid']) for g in s.rig.groups(d['outliner'])})
    for e in d['elements']:
        e['uuid']=mapping[e['uuid']];e['name']=prefix+e['name'];e['origin']=(np.array(e['origin'])+delta).tolist()
        if e['type']=='mesh':e['vertices']={k:(np.array(v)+delta).tolist() for k,v in e['vertices'].items()}
        else:
            for k in ['from','to']:e[k]=(np.array(e[k])+delta).tolist()
    for g in s.rig.groups(d['outliner']):
        g['uuid']=mapping[g['uuid']];g['name']=prefix+g['name'];g['origin']=(np.array(g['origin'])+delta).tolist()
        g['children']=[mapping[c] if isinstance(c,str) else c for c in g['children']]
    return d

def assembly(base,levels):
    d=copy.deepcopy(base);d['elements']=[];d['outliner']=[];d['name']=f'stack_{levels}_levels';channels={}
    for level in range(levels):
        part=clone_level(base,level);d['elements']+=part['elements'];d['outliner']+=part['outliner'];offset=4*level
        for i,order in enumerate([0,2,1,3,5,4],1):
            t=offset+.35+order*.20
            for j in [0,1]:channels[f'L{level}_s{i}_release_pin_{j}']={'position':[(0,[0,0,0]),(t,[0,0,0]),(t+.18,[0,0,1.92])]}
            channels[f'L{level}_payload_{i:02d}']={'position':[(0,[0,0,0]),(t+.22,[0,0,0]),(t+.52,[0,-12,0]),(t+1.20,[0,-96,0])]}
        channels[f'L{level}_sliding_tray']={'position':[(0,[0,0,0]),(offset+2.8,[0,0,0]),(offset+3.8,[0,0,TRAVEL*16])]}
    s.rig.clip(d,'bottom_up_release_and_clear',levels*4,channels)
    d['stack_study']={'levels':levels,'capacity':levels*6,'stack_pitch_blocks':PITCH,'parking_travel_blocks':TRAVEL,
                      'parking_side':'+Z','module_join_centers':[[-4.35,0,-1.5],[-4.35,0,1.5],[4.35,0,-1.5],[4.35,0,1.5]],
                      'visual_only':True,'release_order':'bottom tier, empty tray parks, next tier'}
    return d

def empty_copy(d):
    d=copy.deepcopy(d);ids=set()
    def prune(nodes):
        result=[]
        for g in nodes:
            if isinstance(g,dict) and '_payload_' in g['name'] and '__' not in g['name']:
                ids.update(c for child in s.rig.groups([g]) for c in child['children'] if isinstance(c,str))
            elif isinstance(g,dict):g['children']=prune(g['children']);result.append(g)
            else:result.append(g)
        return result
    d['outliner']=prune(d['outliner']);d['elements']=[e for e in d['elements'] if e['uuid'] not in ids];d['animations']=[]
    return d

def verify(d):
    n=d['stack_study']['levels'];clip=d['animations'][0]
    scene=lambda t:{b['name']:b['_points']/16 for b in s.scene(d,clip,t)}
    initial=scene(0)
    fixed=[k for k in initial if any(v in k for v in ['_post_','_join_','_guide_'])]
    def box(points):return points.min(0),points.max(0)
    def separated(a,b):return np.any(np.maximum(a[0]-b[1],b[0]-a[1])>=-1e-7)
    # Use each payload's whole AABB; fixed frames and parked lower trays must
    # miss its vertical swept envelope. The launching tier's hooks are excluded.
    for upper in range(1,n):
        current=scene(upper*4)
        lower={k:box(v) for k,v in current.items() if any(k.startswith(f'L{l}_') for l in range(upper)) and '_payload_' not in k}
        for i in range(1,7):
            pts=np.concatenate([v for k,v in initial.items() if k.startswith(f'L{upper}_payload_{i:02d}__')]);lo,hi=box(pts);lo[1]-=6
            assert all(separated((lo,hi),bounds) for bounds in lower.values()),'Lower structure blocks the upper bomb'
    for t in np.linspace(0,n*4,81):
        current=scene(float(t));assert all(np.allclose(current[k],initial[k]) for k in fixed)
        # Sliding tray must clear upright posts, brackets and braces throughout
        # travel. Surface contact with guideways is allowed; penetration is not.
        moving=[k for k in current if k not in fixed and '_payload_' not in k]
        fixed_bounds=[box(current[k]) for k in fixed]
        assert all(separated(box(current[k]),b) for k in moving for b in fixed_bounds),'Tray intersects fixed frame'
        for level in range(n):
            for i in range(1,7):
                k=f'L{level}_payload_{i:02d}__mk82_shell'
                assert np.allclose(current[k][:,[0,2]],initial[k][:,[0,2]]),'Released bomb follows sliding tray'
    if n>1:
        for side in [-1,1]:
            for zside in [-1,1]:
                assert np.isclose(initial[f'L0_join_upper_{side}_{zside}'][:,1].max(),initial[f'L1_join_lower_{side}_{zside}'][:,1].min())
    for model in [d,empty_copy(d)]:
        leaves=[c for g in s.rig.groups(model['outliner']) for c in g['children'] if isinstance(c,str)]
        assert set(leaves)=={e['uuid'] for e in model['elements']} and len(leaves)==len(set(leaves))
    return {'capacity':n*6,'elements':len(d['elements']),'empty_elements':len(empty_copy(d)['elements']),
            'sampled_poses':81,'join_faces_touch':True,'upper_drop_sweeps_clear_lower_structure':True,
            'payloads_do_not_follow_empty_trays':True,'fixed_frames_stationary':True,'sampled_trays_clear_fixed_frame':True,'minecraft_tested':False}

def main():
    base,tex=module();tex.save(OUT/'stack_rack.png');report={}
    for levels,name in [(1,'stack_module'),(2,'stack_two_levels')]:
        d=assembly(base,levels);e=empty_copy(d)
        d=r['export'](d,'stack',name+'_loaded');r['export'](e,'stack',name+'_empty')
        report[name]=verify(d)
        title='六发可拼接挂架模块' if levels==1 else '两层拼接 / 12 发'
        view=[-.48,.45,1];points=np.concatenate([b['_points'] for b in s.scene(d)])
        r['caption'](s.render(d,tex,view,(1500,1000)),title,'上下接口对齐 · 侧面预留空架停车区 · 模型演示').save(OUT/(name+'_loaded.png'))
        r['caption'](s.render(e,tex,view,(1500,1000)),title+' / 空架','导轨位于弹体首尾外侧，释放后侧滑让道').save(OUT/(name+'_empty.png'))
        if levels==2:
            lo=points.min(0);hi=points.max(0);lo[1]=-18
            bounds=np.array([[x,y,z] for x in [lo[0],hi[0]] for y in [lo[1],hi[1]] for z in [lo[2],hi[2]]])
            frames=[]
            for t in np.linspace(0,8,97):
                stage='下层依次投放' if t<2.8 else ('下层空架侧滑让道' if t<4 else ('上层依次投放' if t<6.8 else '上层空架侧滑 / 演示结束'))
                im=s.render(d,tex,view,(1000,800),clip=d['animations'][0],t=float(t),bounds=bounds)
                frames.append(r['caption'](im,title+' / '+stage,'先清空下层，再开放上层通道；仅美术流程'))
            frames[0].save(OUT/'stack_release.gif',save_all=True,append_images=frames[1:],duration=83,loop=0,optimize=False)
            for i in [0,33,48,66,96]:frames[i].save(OUT/f'stack_release_{i:02d}.png')
    report['files']={p.name:hashlib.sha256(p.read_bytes()).hexdigest() for p in OUT.glob('stack_*.bbmodel')}
    (OUT/'stack_validation.json').write_text(json.dumps(report,indent=2),encoding='utf-8');print(json.dumps(report,indent=2))
if __name__=='__main__':main()
