"""V5 production. Server sightings are mandatory, even when the V4 client missed the projectile."""
from pathlib import Path
import argparse, json, math
from armor_gate import _fields, _point, _distance
from pickup_gate import setup, issue, shift, shot
from release import write, require
from wing_replay import publish


def line(rows):
    plan, = [_fields(v) for _,_,k,v in rows if k=='LINE_SURVEY']
    require(min(int(plan[k]) for k in ('homeConnected','enemyConnected'))>=180
            and int(plan['gapMin'])>=60 and int(plan['gapMax'])<=100, 'unverified trench')
    require(not any(k in ('FIELD_KIT','ARMOUR_SKIRT') for _,_,k,v in rows),'staged armour')
    return plan


def at(take,t,key):
    return next(a['pos'] for a in take['frames'][t]['actors'] if a['id']==key)


def trajectory(rows,take,ship,enemy):
    joins={}
    positions={}
    impacts={}
    for _,_,k,v in rows:
        if k not in ('CBC_JOIN','CBC_FLY','CBC_RAW'):continue
        row=_fields(v)
        uid=row['uuid']
        tick=int(row['tick'])
        if k=='CBC_JOIN' and row['launch']==ship and row['target']==enemy and row['model']=='n1000':
            joins[uid]=row
        if uid not in joins:continue
        if k=='CBC_FLY':positions.setdefault(uid,{})[tick]=_point(row['pos'])
        if k=='CBC_RAW' and row['ship']==enemy and row.get('paired')=='true':
            impacts[uid,tick]=row
    for event in take['events']:
        if event['type']!='PART_BREAK' or str(event.get('shipId'))!=enemy:continue
        uid=event['detail'].split('projectile=')[-1]
        end=event['serverTick']
        if (uid,end) not in impacts:continue
        join=joins[uid]
        begin=int(join['tick'])
        path=positions.get(uid,{})
        if begin>=end or not all(i in path for i in range(begin,end)):continue
        require(any(v['type']=='PART_DETACH' and str(v.get('shipId'))==enemy
                    and v['serverTick']==end for v in take['events']),'no same tick detachment')
        pts=[path[i] for i in range(begin,end)]+[_point(impacts[uid,end]['pos'])]
        require(math.dist(pts[0],_point(join['pos']))<.1,'missing native muzzle')
        require(all(0<math.dist(a,b)<16 for a,b in zip(pts,pts[1:])),'gap in CBC track')
        require(math.dist(pts[-1],event['pos'])<8,'unrelated damage')
        return join,event,pts
    raise ValueError('No continuous N1000 shot, impact, S50 break and detachment')


def restore(take,join,event,points):
    """Use the observed entity type and positions, never extrapolate or extend past impact."""
    actor='proj_'+join['uuid']
    kind=join.get('registry')
    if not kind:
        kind=next(a['type'] for f in take['frames'] for a in f['actors'] if a['id']==actor)
    require(kind=='createbigcannons:ap_shot','unexpected ammunition')
    hit=event['t']
    fire=hit+1-len(points)
    require(fire>=0,'shot predates take')
    for f in take['frames']:
        f['actors']=[a for a in f['actors'] if a['id']!=actor]
    for i,p in enumerate(points):
        a,b=(p,points[i+1]) if i+1<len(points) else (points[i-1],p)
        x,y,z=[(v-u)*20 for u,v in zip(a,b)]
        row=take['frames'][fire+i]['actors']
        require(len(row)<128,'actor capacity')
        row.append(dict(id=actor,kind='projectile',type=kind,pos=p,vel=[x,y,z],
                    yaw=math.degrees(math.atan2(-x,z)),pitch=-math.degrees(math.atan2(y,math.hypot(x,z))),roll=0))
    return fire,hit,actor


def duel(take,rows,proof,walker):
    target,=[v.split()[0] for _,_,k,v in rows if k=='TARGET' and 'n1000 armorSide=-1' in v]
    require(proof['hulls'].get(target) and proof['hulls'].get(walker),'incomplete hull')
    join,event,points=trajectory(rows,take,target,walker)
    fire,hit,actor=restore(take,join,event,points)
    start=fire-46
    end=hit+28
    require(start>=0 and end<len(take['frames']),'insufficient handles')
    ranges=[_distance(at(take,t,'ship_'+target),at(take,t,'ship_'+walker)) for t in range(start,end)]
    require(360<=min(ranges)<=max(ranges)<=420 and 370<=ranges[46]<=410,'not a 400 m engagement')
    require(_distance(points[0],points[-1])>=330,'short flight')
    from muzzle_v5 import verify
    proof['muzzle']=verify(take,target,fire,points)
    tank=at(take,fire,'ship_'+target)
    walker_pos=at(take,fire,'ship_'+walker)
    mid=[(x+y)/2 for x,y in zip(tank,walker_pos)]
    muzzle=points[0]
    joint=event['pos']
    proof.update(fireTick=fire,hitTick=hit,shot=join,samples=len(points),serverStart=int(join['tick']),
                 serverHit=event['serverTick'],minRange=min(ranges),maxRange=max(ranges),atFire=ranges[46],
                 atImpact=ranges[hit-start],flight=points,impact=joint,target=target)
    def bridge(a,b,x,y,z):
        return fire+2,hit-2,dict(camId=a,archetype='projectile_bridge',followEntity=actor,
                localOffset=[x,y,z],lookAtEntity=actor,fov=b,smoothTauSec=.02,avoidOcclusion=False,rollDeg=-1)
    # View both trench lines across the firing corridor. From behind the tank
    # the far target would be outside the 18-chunk resident view in fog.
    return [[shot('front',start,fire-17,83,shift(mid,-162,73,6),shift(mid,-146,55,-8),
                  shift(mid,0,-2,0),-1),
             shot('breech',fire-17,fire+2,45,shift(muzzle,-22,4,-11),shift(muzzle,-16,2,-8),
                  shift(muzzle,0,-1,7)),
             bridge('round',47,1.9,.68,-2.6),
             shot('fracture',hit-2,end,51,shift(joint,20,3,12),shift(joint,14,2,7),joint,1)],
            [shot('sight',start,fire-17,28,shift(tank,15,16,19),shift(tank,7,12,13),
                  shift(tank,0,5,-112)),
             shot('barrels',fire-17,fire+2,47,shift(muzzle,26,4,18),shift(muzzle,21,3,11),
                  shift(muzzle,0,-.6,8)),
             bridge('flightSide',39,-2.4,.52,-1.45),
             shot('impact',hit-2,end,38,shift(joint,-26,3,11),shift(joint,-19,2,5),joint)]]


def claw(take,rows,proof,walker):
    hold={}
    damage={}
    clocks={}
    slams=[]
    for _,_,k,v in rows:
        if k=='CLOCK':
            a,b=map(int,v.split())
            clocks[b]=a
        if k not in ('CLAW_HOLD','CLAW_SLAM','CLAW_DAMAGE'):continue
        r=_fields(v)
        key=r['victim'],int(r['tick'])
        if k=='CLAW_HOLD':hold[key[0]]=key[1]
        if k=='CLAW_DAMAGE' and float(r['amount'])>0:damage[key]=r
        if k=='CLAW_SLAM' and key in damage and key[0] in hold:slams.append(key)
    require(slams,'no held infantry and same tick claw damage')
    uid,tick=slams[0]
    release=clocks[tick]
    grip=clocks[hold[uid]]
    require(grip<release,'missing grip')
    soldier='living_'+uid
    tracked=[i for i in range(grip,release) if any(a['id']==soldier and 'soldier' in a['type']
             for a in take['frames'][i]['actors'])]
    require(len(tracked)>=min(8,release-grip),'victim not recorded')
    body=at(take,grip,'ship_'+walker)
    p=at(take,grip,soldier)
    q=_point(damage[uid,tick]['tip'])
    require(damage[uid,tick]['type']=='generic' and math.dist(q,_point(damage[uid,tick]['pos']))<=2.5,
            'unrelated soldier damage')
    a=max(0,min(grip-27,release-73))
    b=min(len(take['frames']),release+26)
    proof.update(victim=uid,hold=grip,damage=damage[uid,tick],impactTick=release,tracked=len(tracked))
    focus=[(x+y)/2 for x,y in zip(body,q)]
    return [[shot('grab',a,b,53,shift(focus,28,4,8),shift(focus,20,3,11),shift(focus,0,3,0))],
            [shot('claw',a,b,56,shift(p,-17,6,-3),shift(q,-15,4,6),shift(q,0,4,0))]]


def approve(game,release):
    root,file,take,rows,_,proof=setup(game,release)
    _,walker,mode,*_=next(v.split() for _,_,k,v in rows if k=='PICKUP')
    proof.update(trench=line(rows),mode=mode,ship=walker)
    groups={'duel':duel,'claw':claw}[mode](take,rows,proof,walker)
    export=file
    if mode=='duel':
        export=file.with_name(file.stem+'_flight.json')
        take['takeId']=export.stem
        proof['projectionSha256']=publish(export,take)
    proof['ok']=True
    write(root/'audit.json',proof)
    brief={k:v for k,v in proof.items() if k!='flight'}
    (root/'gate.txt').write_text(json.dumps(brief,ensure_ascii=False)+'\nPASS\n',encoding='utf8')
    issue(root,export,proof,groups)


if __name__=='__main__':
    p=argparse.ArgumentParser()
    p.add_argument('game',type=Path)
    p.add_argument('sha256')
    args=p.parse_args()
    approve(args.game,args.sha256.lower())
