"""Check the recorded N1000 barrel and housing against the actual projectile.

From the production worktree, replay the two archived launch checks with
  python -B tools/director/v3/muzzle_v5.py v3t
  python -B tools/director/v3/muzzle_v5.py v3m
Only a launch check is possible on those archives. V5 additionally verifies
the complete server trajectory and the damage UUID in front_v5.trajectory.
"""
import argparse
import json
import math
from pathlib import Path

from release import require


def minus(a,b):
    return [x-y for x,y in zip(a,b,strict=True)]


def dot(a,b):
    return sum(x*y for x,y in zip(a,b,strict=True))


def unit(v):
    n=math.hypot(*v)
    require(math.isfinite(n) and n>1e-6,'bad bore vector')
    return [x/n for x in v]


def cross(a,b):
    x,y,z=a
    i,j,k=b
    return [y*k-z*j,z*i-x*k,x*j-y*i]


def rotate(q,v):
    require(abs(dot(q,q)-1)<.02,'bad recorded quaternion')
    x,y,z,w=unit(q)
    u=[x,y,z]
    t=cross(u,v)
    return [p+2*(w*a+b) for p,a,b in zip(v,t,cross(u,t))]


def angle(a,b):
    return math.degrees(math.atan2(math.hypot(*cross(a,b)),dot(a,b)))


def horizontal(v):
    return unit([v[0],0,v[2]])


def verify(take,target,fire,points):
    """Use DirectorFragments' actual centre and orientation, never steer from the shell."""
    require(0<=fire<len(take['frames']) and len(points)>=2,'no muzzle or flight samples')
    frame=take['frames'][fire]
    require(frame['t']==fire,'wrong launch clock')
    ship,=[a for a in frame['actors'] if a['id']=='ship_'+str(target)]
    muzzle=points[0]
    flight=unit(minus(points[1],muzzle))
    tubes=[]
    housing=[]
    for uid,kind,owner,_,_,_,cells,poses in take['nativeBodies']:
        if kind!='mount' or str(owner)!=str(target):
            continue
        sample=next((r for r in poses if r[0]==fire),None)
        if sample is None:
            continue

        def world(local):
            # A cell at (0,0,0) is already centred in the recorded pose.
            p=rotate(sample[4:],local)
            offset=minus(sample[1:4],ship['pivot'])
            rel=[(x+y)*s for x,y,s in zip(p,offset,ship['scale'])]
            return [x+y for x,y in zip(ship['pos'],rotate(ship['quat'],rel))]

        breech=[c[:3] for c in cells if 'createbigcannons:' in c[3] and 'breech' in c[3]]
        bores=[c[:3] for c in cells if 'createbigcannons:' in c[3] and 'cannon_barrel' in c[3]]
        if not bores or not breech:
            if any('copycat' in c[3] for c in cells):
                housing.append((uid,unit(minus(world([1,0,0]),world([0,0,0])))))
            continue
        require(len(breech)==1,'ambiguous breech')
        end=max(bores,key=lambda p:math.dist(p,breech[0]))
        barrel,tip=world(breech[0]),world(end)
        axis=unit(minus(tip,barrel))
        tubes.append(dict(tube=uid,barrel=barrel,tip=tip,axis=axis,
                          axisGap=math.hypot(*cross(axis,minus(muzzle,tip))),
                          tipGap=math.dist(muzzle,tip),angleDeg=angle(axis,flight)))
    require(len(tubes)==4 and len(housing)==1,'incomplete N1000 turret')
    best=min(tubes,key=lambda t:t['tipGap'])
    cover,yaw=housing[0]
    best.update(ship=str(target),fireTick=fire,housing=cover,muzzle=list(muzzle),
                housingYawDeg=angle(horizontal(yaw),horizontal(best['axis'])),
                bearingToHitDeg=angle(horizontal(best['axis']),horizontal(minus(points[-1],muzzle))))
    # Allow a fraction of a cell for recoil, rounding and the moving hull's tick boundary.
    require(best['axisGap']<=.60 and best['tipGap']<=1.5 and best['angleDeg']<=3
            and best['housingYawDeg']<=3,'unmatched muzzle or turret '+str(best))
    return best


def archived(label):
    game=Path(__file__).resolve().parents[3]/'build/promo38-v3'/('run-promo'+label)/'game'
    root=game/'config/radaraddon/director'
    audit=json.loads((root/'audit.json').read_text(encoding='utf8'))
    take=json.loads((root/'takes'/audit['take']).read_text(encoding='utf8'))
    if label=='v3t':
        uid,fire,end=audit['shot']['uuid'],audit['fireTick'],audit['impact']
    else:
        death,=audit['armor']['cookoffs']
        uid,fire,end=death['shot'],death['fire'],death['contact']['pos']
    with (game/'field.tsv').open(encoding='utf8') as stream:
        row,=[s for s in stream if ' CBC_JOIN ' in s and 'uuid='+uid+' ' in s]
    fields=dict(v.split('=',1) for v in row.split()[3:] if '=' in v)
    spawn=list(map(float,fields['pos'].split(',')))
    point,=[a['pos'] for a in take['frames'][fire]['actors'] if a['id']=='proj_'+uid]
    result=verify(take,fields['launch'],fire,[spawn,point,end])
    result['uuid']=uid
    result['initialVelocityAngleDeg']=angle(result['axis'],list(map(float,fields['v'].split(','))))
    return result


if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('label',choices=['v3t','v3m'])
    print(json.dumps(archived(parser.parse_args().label),indent=2,allow_nan=False))
