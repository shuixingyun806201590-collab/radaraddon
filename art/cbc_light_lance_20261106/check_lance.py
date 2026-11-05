"""Targeted art checks: CBC clearance, local pivot and connected moving pieces."""
import json
from collections import Counter
import numpy as np
import build_lance as b
import check_motion as support

def main():
    d=json.loads((b.OUT/'light_lance_mounted.bbmodel').read_text(encoding='utf-8'))
    local=json.loads((b.OUT/'light_lance.bbmodel').read_text(encoding='utf-8'))
    assert not any(e['name'].startswith('cbc_') for e in local['elements'])
    assert all(e['type']=='cube' for e in local['elements']), 'Only cuboids in the new weapon: no round or polygonal-round parts'
    assert not any(e['name']=='charge_core' for e in local['elements'])
    pivot=next(g['origin'] for g in b.s.rig.groups(local['outliner']) if g['name']=='pitch')
    assert pivot==[8,8,8]
    ids=[e['uuid'] for e in d['elements']]
    leaves=[n for g in b.s.rig.groups(d['outliner']) for n in g['children'] if isinstance(n,str)]
    assert sorted(ids)==sorted(leaves)
    for e in d['elements']:
        if not e['name'].startswith('cbc_') and e['type']=='mesh':
            edges=Counter(tuple(sorted((f['vertices'][i],f['vertices'][(i+1)%len(f['vertices'])]))) for f in e['faces'].values() for i in range(len(f['vertices'])))
            assert all(n==2 for n in edges.values()),e['name']
        for f in e['faces'].values():
            uv=np.array(list(f['uv'].values()) if isinstance(f['uv'],dict) else f['uv'])
            assert np.isfinite(uv).all() and uv.min()>=0 and uv.max()<=512
    checks=0;bounds=[]
    for clip in d['animations']:
        for t in np.linspace(0,clip['length'],41):
            scene=b.s.scene(d,clip,t);by={e['name']:support.geometry(e) for e in scene}
            bounds.extend(p[0] for p in by.values())
            mount=[n for n in by if n.startswith(('cbc_cannon_mount_','cbc_rotating_mount_'))]
            gun=[n for n in by if not n.startswith('cbc_')]
            for name in gun:
                for part in mount:
                    assert not support.penetrates(by[name],by[part]),(clip['name'],float(t),name,part)
                    checks+=1
            for i in range(4):
                for j in range(4):
                    assert not support.penetrates(by[f'fan_blade_{i}'],by[f'fan_rim_{j}']),(clip['name'],float(t),'fan rim')
                    checks+=1
                assert support.penetrates(by[f'fan_blade_{i}'],by['fan_hub'])
            for n in by:
                if n in ('lever_arm','lever_grip'):
                    for radiator in [part for part in by if part.startswith('radiator_')]:
                        assert not support.penetrates(by[n],by[radiator]),(clip['name'],t,n,radiator)
                        checks+=1
            assert support.penetrates(by['lever_shaft'],by['lever_hub'])
            assert support.penetrates(by['receiver_spine'],by['cbc_carriage_axle_0'])
            assert support.penetrates(by['receiver_spine'],by['cbc_carriage_axle_1'])
    # The independently exported block-local mesh preserves every mounted pose.
    for clip in d['animations']:
        lc=next(a for a in local['animations'] if a['name']==clip['name'])
        for t in [0,clip['length']/2,clip['length']]:
            mounted={e['name']:e['_points'] for e in b.s.scene(d,clip,t)}
            for e in b.s.scene(local,lc,t):assert np.allclose(e['_points'],mounted[e['name']]+[8,-32,8])
    result=json.loads((b.OUT/'validation.json').read_text(encoding='utf-8'))
    demo=json.loads((b.OUT/'light_lance_demo.bbmodel').read_text(encoding='utf-8'))
    da=next(a for a in demo['animations'] if a['name']=='demonstration')
    assert not any(e['name'].startswith('demo_') for e in local['elements'])
    for t in np.linspace(0,8,97):
        assert all(np.isfinite(e['_points']).all() for e in b.s.scene(demo,da,t))
    assert all(np.allclose(x['_points'],y['_points']) for x,y in zip(b.s.scene(demo,da,0),b.s.scene(demo,da,8)))
    result.update(fx_sampled_poses=97,fx_loop_endpoints_match=True,fx_excluded_from_main_mesh=True)
    points=np.concatenate(bounds)/16
    result.update(weapon_local_pivot=pivot,new_meshes_closed=True,UV_in_atlas=True,
        targeted_clearance_pair_checks=checks,axle_receiver_contact=True,lever_shaft_connected=True,fan_blades_connected=True,new_weapon_cuboids_only=True,no_central_round_emitter=True,
        sampled_mount_motion_bounds=[points.min(0).tolist(),points.max(0).tolist()],
        local_export_preserves_animation=True,clearance_scope='205 sampled poses: new geometry vs original CBC base/fork; fan blades vs square rim; lever vs radiator. Not full continuous swept collision; no game test.')
    (b.OUT/'validation.json').write_text(json.dumps(result,ensure_ascii=False,indent=2),encoding='utf-8');print(result)

if __name__=='__main__':main()
