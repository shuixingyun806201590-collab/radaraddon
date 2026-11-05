"""Check module ports, repeated UVs, support contact and long assembly motion."""
import copy,json
import numpy as np
import build_lance as b
import build_modular as modular
import check_motion as support

def touching(a,c):
    return np.all(np.minimum(a['to'],c['to'])-np.maximum(a['from'],c['from'])>=-1e-6)

def animation_content(value):
    # Clip/keyframe UUIDs include the assembly name; channel content must agree.
    if isinstance(value,dict):return {k:animation_content(v) for k,v in value.items() if k!='uuid'}
    if isinstance(value,list):return [animation_content(v) for v in value]
    return value

def main():
    report={'runtime':'NOT_IMPLEMENTED','layouts':[],'long_pose_checks':0}
    baseline=b.model();base=copy.deepcopy(baseline.data('baseline'));b.motion(base)
    baseparts={e['name']:e for e in base['elements']};base_groups={g['name']:g for g in b.s.rig.groups(base['outliner'])}
    for n,g in [(1,1),(4,1),(8,1),(16,1),(2,0),(2,3)]:
        m=b.model(n,g);d=copy.deepcopy(m.data('check'));b.motion(d)
        by={e['name']:e for e in d['elements']};groups={g['name']:g for g in b.s.rig.groups(d['outliner'])}
        ids=[e['uuid'] for e in d['elements']]
        leaves=[c for group in groups.values() for c in group['children'] if isinstance(c,str)]
        assert len(ids)==len(set(ids)) and sorted(ids)==sorted(leaves)
        assert all(e['type']=='cube' for e in d['elements'] if not e['name'].startswith('cbc_'))
        assert groups['pitch']['origin']==[0,40,0]
        assert np.allclose(groups['muzzle_module']['origin'],np.array(base_groups['muzzle_module']['origin'])+[0,0,-16*(n+g-2)])
        for name,e in baseparts.items():
            if name.startswith(('cbc_','receiver_','rear_')):
                other=by[name]
                assert {k:v for k,v in other.items() if k!='faces'}=={k:v for k,v in e.items() if k!='faces'},name
                if name.startswith('cbc_'):assert other['faces']==e['faces']
                else:
                    # Omitting guide blocks changes packing, not painted pixels.
                    for face,info in e['faces'].items():
                        a=baseline.atlas.image.crop(tuple(info['uv']))
                        c=m.atlas.image.crop(tuple(other['faces'][face]['uv']))
                        assert np.array_equal(np.array(a),np.array(c)),(name,face)
        for i in range(n):
            module=[e for e in d['elements'] if e['name'].startswith(f'cooler_{i}_')]
            pts=np.array([e[k] for e in module for k in ('from','to')])/16
            assert np.allclose(pts.min(0),[-.49,2,-1.5-i])
            assert np.allclose(pts.max(0),[.49,2.99,-.5-i])
            # Every repeat keeps the template size/UVs and moves by exactly one block.
            for e in module:
                name=e['name'].replace(f'cooler_{i}_','cooler_0_',1);template=baseparts[name]
                for key in ['from','to']:assert np.allclose(e[key],np.array(template[key])+[0,0,-16*i])
                assert e['faces']==template['faces']
                if '_fin_' in e['name']:assert touching(e,by[f'cooler_{i}_spreader']),e['name']
            for p in ['core','keel','manifold_-1','manifold_1']:
                assert touching(by[f'cooler_{i}_{p}'],by[f'cooler_{i}_spreader'])
                if i:
                    a,c=by[f'cooler_{i-1}_{p}'],by[f'cooler_{i}_{p}']
                    assert np.isclose(a['from'][2],c['to'][2]) and touching(a,c)
                    assert np.allclose(a['from'][:2],c['from'][:2]) and np.allclose(a['to'][:2],c['to'][:2])
            assert sum('rear_flange_' in e['name'] for e in module)==4
        assert touching(by['receiver_bottom_shoe'],by['cooler_0_keel'])
        assert touching(by['receiver_spine'],by['cooler_0_core'])
        for side in [-1,1]:assert touching(by[f'coolant_front_vertical_{side}'],by[f'cooler_0_manifold_{side}'])
        preceding=by[f'cooler_{n-1}_keel']
        for j in range(g):
            assert touching(preceding,by[f'guide_{j}_keel']);preceding=by[f'guide_{j}_keel']
        assert touching(preceding,by['muzzle_keel'])
        for e in d['elements']:
            for f in e['faces'].values():
                uv=np.array(list(f['uv'].values()) if isinstance(f['uv'],dict) else f['uv'])
                assert np.isfinite(uv).all() and uv.min()>=0 and uv.max()<=512
        pts=np.concatenate([e['_points'] for e in b.s.scene(d) if not e['name'].startswith('cbc_')])/16
        assert np.isclose(pts[:,2].max()-pts[:,2].min(),n+g+3.25)
        # N=16 is static/export evidence only. Moving clearance is sampled at N=1/4/8.
        if n in [1,4,8] and g==1:
            aim=next(a for a in d['animations'] if a['name']=='aim')
            fixed={e['name']:e['_points'] for e in b.s.scene(d) if e['name'].startswith('cbc_cannon_mount_')}
            movingids=set().union(*(modular.descendants(v) for k,v in groups.items() if k.startswith(('radiator_module_','guide_module_','muzzle_module'))))
            for t in np.linspace(0,6,41):
                scene=b.s.scene(d,aim,t);geometry={e['name']:support.geometry(e) for e in scene}
                mounts=[e['name'] for e in scene if e['name'].startswith(('cbc_cannon_mount_','cbc_rotating_mount_'))]
                for e in scene:
                    assert np.isfinite(e['_points']).all()
                    if e['name'] in fixed:assert np.allclose(e['_points'],fixed[e['name']])
                    if e['uuid'] in movingids:
                        for name in mounts:assert not support.penetrates(geometry[e['name']],geometry[name]),(n,t,e['name'],name)
                report['long_pose_checks']+=1
            for clip in d['animations']:
                if clip['loop']=='loop':assert all(np.allclose(x['_points'],y['_points']) for x,y in zip(b.s.scene(d,clip,0),b.s.scene(d,clip,clip['length'])))
        report['layouts'].append({'radiators':n,'guides':g,'new_parts':len(d['elements'])-15,'weapon_size_blocks':(pts.max(0)-pts.min(0)).tolist()})
    # Exported component origins and animation tracks stay local to those components.
    metadata=json.loads((b.OUT/'modular_layout.json').read_text(encoding='utf-8'))
    for filename,spec in metadata['parts'].items():
        d=json.loads((b.OUT/(filename+'.bbmodel')).read_text(encoding='utf-8'))
        expected=modular.component(base,spec['source_group'],spec['translation_blocks'])
        assert d['elements']==expected['elements'] and d['outliner']==expected['outliner']
        assert animation_content(d['animations'])==animation_content(expected['animations'])
        gids={g['uuid'] for g in b.s.rig.groups(d['outliner'])}
        assert all(k in gids for a in d['animations'] for k in a['animators'])
    # The extended firing asset must keep beam-to-lens alignment after translation.
    demo=json.loads((b.OUT/'assembly_4coolers_demo.bbmodel').read_text(encoding='utf-8'))
    short=json.loads((b.OUT/'light_lance_demo.bbmodel').read_text(encoding='utf-8'))
    sby={e['name']:e for e in short['elements']}
    for e in demo['elements']:
        if e['name']=='demo_beam':
            for key in ['from','to']:assert np.allclose(e[key],np.array(sby[e['name']][key])+[0,0,-48])
    da=next(a for a in demo['animations'] if a['name']=='demonstration')
    assert all(np.allclose(x['_points'],y['_points']) for x,y in zip(b.s.scene(demo,da,0),b.s.scene(demo,da,8)))
    report.update(module_ports_touch=True,fin_spreader_support=True,continuous_keel_and_manifolds=True,
        repeat_geometry_and_UVs_unchanged=True,component_local_exports_match=True,muzzle_FX_translation=True,
        original_CBC_and_receiver_unchanged=True,new_weapon_cuboids_only=True,
        scope='Static ports and support contact; 123 aim poses, 0–20 degrees, modules vs CBC base/fork; loop endpoints. Not arbitrary combinations, continuous swept collision, structural physics, GUI or in-game testing.')
    (b.OUT/'modular_validation.json').write_text(json.dumps(report,ensure_ascii=False,indent=2),encoding='utf-8');print(json.dumps(report,ensure_ascii=False))

if __name__=='__main__':main()
