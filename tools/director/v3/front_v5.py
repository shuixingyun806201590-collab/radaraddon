"""V5 production. Server sightings are mandatory, even when the V4 client missed the projectile."""
from pathlib import Path
import argparse, json, math, shutil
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


def trajectories(rows,take,ship,enemy):
    joins={}
    positions={}
    impacts={}
    for _,_,k,v in rows:
        if k not in ('CBC_JOIN','CBC_FLY','ARMOR_LIFE'):continue
        row=_fields(v)
        if k=='ARMOR_LIFE':
            # LimbArmor tests dynamic hinge volumes before hull raycasting. The projectile
            # may continue past the hinge, so a hull hit cannot determine the break point.
            if row.get('kind')=='PART_BREAK' and row['ship']==enemy:
                uid=row['detail'].split('projectile=')[-1]
                impacts[uid,int(row['tick'])]=row
            continue
        uid=row['uuid']
        tick=int(row['tick'])
        if k=='CBC_JOIN' and row['launch']==ship and row['target']==enemy and row['model']=='n1000':
            joins[uid]=row
        if uid not in joins:continue
        if k=='CBC_FLY':positions.setdefault(uid,{})[tick]=_point(row['pos'])
    for event in take['events']:
        if event['type']!='PART_BREAK' or str(event.get('shipId'))!=enemy:continue
        uid=event['detail'].split('projectile=')[-1]
        end=event['serverTick']
        if uid not in joins or (uid,end) not in impacts:continue
        cause=impacts[uid,end]
        require(cause['uuid']==event['entity'] and cause['detail']==event['detail']
                and math.dist(_point(cause['pos']),event['pos'])<.01,'mismatched limb contact')
        join=joins[uid]
        begin=int(join['tick'])
        path=positions.get(uid,{})
        if begin>=end or not all(i in path for i in range(begin,end)):continue
        require(any(v['type']=='PART_DETACH' and str(v.get('shipId'))==enemy
                    and v['serverTick']==end and v['detail'].endswith('source='+event['entity'])
                    for v in take['events']),'no same tick detachment')
        pts=[path[i] for i in range(begin,end)]+[event['pos']]
        require(math.dist(pts[0],_point(join['pos']))<.1,'missing native muzzle')
        require(all(0<math.dist(a,b)<16 for a,b in zip(pts,pts[1:])),'gap in CBC track')
        yield join,event,pts


def trajectory(rows,take,ship,enemy):
    result=next(trajectories(rows,take,ship,enemy),None)
    require(result is not None,'No continuous N1000 shot, impact, S50 break and detachment')
    return result


def choose(rows,take,target,walker):
    """Choose one intact, well framed shot. Never join the muzzle and impact of different shells."""
    from muzzle_v5 import verify
    reasons=[]
    valid=[]
    for join,event,points in trajectories(rows,take,target,walker):
        uid=join['uuid']
        try:
            births=[e['t'] for e in take['events'] if e['type']=='PROJECTILE_SPAWN'
                    and e.get('projectileId')=='proj_'+uid]
            require(len(births)==1,'no unique recorded spawn')
            fire,hit=births[0],event['t']
            require(fire>=46 and fire<hit and hit+28<=len(take['frames']),'insufficient handles')
            require(abs(hit-fire+1-len(points))<=12,'misaligned shot clocks')
            ranges=[_distance(at(take,t,'ship_'+target),at(take,t,'ship_'+walker))
                    for t in range(fire-46,hit+28)]
            require(360<=min(ranges)<=max(ranges)<=420 and 370<=ranges[46]<=410,'not a 400 m engagement')
            require(_distance(points[0],points[-1])>=330,'short flight')
            muzzle=verify(take,target,fire,points)
            require(muzzle['bearingToHitDeg']<=3,'off-axis impact')
            valid.append((join,event,points,ranges,muzzle))
        except (StopIteration,ValueError) as err:
            reasons.append(uid+' '+(str(err) or 'ship outside capture'))
    require(valid,'No continuous N1000 shot, impact, S50 break and detachment '+str(reasons))
    return min(valid,key=lambda x:abs(400-x[3][46]))


def restore(take,join,event,points):
    """Use the observed entity type and positions, never extrapolate or extend past impact."""
    actor='proj_'+join['uuid']
    kind=join.get('registry')
    if not kind:
        kind=next(a['type'] for f in take['frames'] for a in f['actors'] if a['id']==actor)
    require(kind=='createbigcannons:ap_shot','unexpected ammunition')
    hit=event['t']
    fire,=[e['t'] for e in take['events'] if e['type']=='PROJECTILE_SPAWN' and e.get('projectileId')==actor]
    require(0<=fire<hit and abs(hit-fire+1-len(points))<=12,'misaligned shot clocks')
    # Keep the real client flash and damage frames. Only read measured server samples,
    # with exactly the same linear interpolation as the playback actor between ticks.
    path=[]
    for i in range(hit-fire+1):
        u=i*(len(points)-1)/(hit-fire)
        j=int(u)
        path.append(points[j] if j==u else [a+(b-a)*(u-j) for a,b in zip(points[j],points[j+1])])
    for f in take['frames']:
        f['actors']=[a for a in f['actors'] if a['id']!=actor]
    for i,p in enumerate(path):
        a,b=(p,path[i+1]) if i+1<len(path) else (path[i-1],p)
        x,y,z=[(v-u)*20 for u,v in zip(a,b)]
        row=take['frames'][fire+i]['actors']
        require(len(row)<128,'actor capacity')
        row.append(dict(id=actor,kind='projectile',type=kind,pos=p,vel=[x,y,z],
                    yaw=math.degrees(math.atan2(-x,z)),pitch=-math.degrees(math.atan2(y,math.hypot(x,z))),roll=0))
    return fire,hit,actor


def duel(take,rows,proof,walker):
    target,=[v.split()[0] for _,_,k,v in rows if k=='TARGET' and 'n1000 armorSide=-1' in v]
    require(proof['hulls'].get(target) and proof['hulls'].get(walker),'incomplete hull')
    join,event,points,ranges,muzzle_proof=choose(rows,take,target,walker)
    cover,=[b for b in take['nativeBodies'] if b[0]==muzzle_proof['housing']]
    material=[c[4].get('material','') if len(c)>4 else '' for c in cover[6] if 'copycat' in c[3]]
    require(len(cover[6])==437 and len(material)==168 and all('locometal' in m for m in material),
            'incomplete or non-metal N1000 turret')
    proof['turretMaterials']={m:material.count(m) for m in sorted(set(material))}
    fire,hit,actor=restore(take,join,event,points)
    start=fire-46
    end=hit+28
    proof['muzzle']=muzzle_proof
    gaps={int(v.split()[0]):float(v.split()[-1]) for _,_,k,v in rows if k=='LIVE'}
    real_fire=gaps[int(join['tick'])]
    real_impact=gaps[event['serverTick']]
    require(370<=real_fire<=410 and 360<=real_impact<=420,'unverified server distance')
    proof.update(serverRangeAtFire=real_fire,serverRangeAtImpact=real_impact,
                 flightLength=sum(math.dist(a,b) for a,b in zip(points,points[1:])))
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


def bind_victim(take,rows,proof,uid,first,tick,client_hit):
    """Use the server samples belonging to each displayed rig, not network interpolation."""
    rig={int(v.split()[0]):int(v.split()[1]) for _,_,k,v in rows if k=='RIG_CLOCK'}
    trace={int(r['tick']):r for _,_,k,v in rows if k=='CLAW_TRACE'
           and (r:=_fields(v))['victim']==uid and r['held']=='true'}
    stamps=[t for t,s in sorted(rig.items()) if first<=s<=tick]
    require(len(stamps)>=8 and stamps==list(range(stamps[0],stamps[-1]+1)),'incomplete grab poses')
    begin,end=stamps[0],stamps[-1]
    require(first<=rig[begin]<=first+1 and tick-1<=rig[end]<=tick and abs(end-client_hit)<=24,
            'claw timebase mismatch')
    actor='living_'+uid
    originals=[a for f in take['frames'][max(0,begin-12):end+1] for a in f['actors']
               if a['id']==actor and a['type']=='radaraddon:siege_soldier']
    require(len(originals)>=8,'no actual infantry actor')
    limited=[]
    for t in stamps:
        r=trace[rig[t]]
        pos,tip=_point(r['pos']),_point(r['tip'])
        if math.dist(pos,tip)>=2.5:
            # LimbTentacle.follow limits an otherwise >8 block sweep to 7.9.
            # Accept only the observed step in that direction. Never move
            # the passenger onto the claw, or accept a separated impact.
            previous=trace.get(rig[t]-1)
            require(previous and rig[t]<tick,'victim separated from claw')
            old=_point(previous['pos'])
            aim=shift(tip,0,-.975,0)
            distance=math.dist(old,aim)
            require(distance>8 and math.dist(pos,[a+7.9*(b-a)/distance for a,b in zip(old,aim)])<.01,
                    'unverified passenger sweep')
            limited.append(rig[t])
        frame=take['frames'][t]
        row=[a for a in frame['actors'] if a['id']!=actor]
        require(len(row)<128,'actor capacity')
        row.append(dict(originals[0],pos=pos,vel=_point(r['vel']),
                        yaw=float(r['yaw']),pitch=float(r['pitch'])))
        frame['actors']=row
    # Keep only the actual recorded impact, preserving its native gain and pitch.
    hits=[e for e in take['events'] if e['type']=='SOUND'
          and e['path']=='radaraddon:sounds/stalker/slam_impact.ogg' and abs(e['t']-client_hit)<=4]
    if len(hits)==1:
        stamp=hits[0]['t']
        for e in take['events']:
            if e is hits[0] or (e['t']==stamp and e['type']=='SOUND'
                                and e['path'].startswith('minecraft:sounds/damage/hit')):
                e['t']=end
        take['events'].sort(key=lambda e:e['t'])
        proof['soundShift']=end-stamp
    proof.update(rigFirst=rig[begin],rigLast=rig[end],originalActorSamples=len(originals),limitedSteps=limited)
    return begin,end


def claw(take,rows,proof,walker):
    hold={}
    held=set()
    damage={}
    clocks={}
    slams=[]
    for _,_,k,v in rows:
        if k=='CLOCK':
            a,b=map(int,v.split())
            clocks[b]=a
        if k not in ('CLAW_HOLD','CLAW_SLAM','CLAW_DAMAGE','CLAW_TRACE'):continue
        r=_fields(v)
        key=r['victim'],int(r['tick'])
        if k=='CLAW_HOLD':hold[key[0]]=key[1]
        if k=='CLAW_TRACE' and r['held']=='true':held.add(key)
        if k=='CLAW_DAMAGE' and float(r['amount'])>0:damage[key]=r
        if k=='CLAW_SLAM' and key in damage and key[0] in hold:slams.append(key)
    require(slams,'no held infantry and same tick claw damage')
    uid,tick=slams[0]
    # A soldier can escape and be caught again. Cut from the uninterrupted
    # grip leading to the witnessed slam, never an earlier failed attempt.
    first=tick
    while (uid,first-1) in held:first-=1
    require(first>=hold[uid] and tick-first>=8,'short or unverified grip')
    def sample(server):
        stamp=min(clocks,key=lambda t:abs(server-t))
        require(abs(stamp-server)<=2,'claw clock gap')
        return clocks[stamp]
    grip,release=bind_victim(take,rows,proof,uid,first,tick,sample(tick))
    require(grip<release,'missing grip')
    soldier='living_'+uid
    tracked=[i for i in range(grip,release+1) if any(a['id']==soldier and 'soldier' in a['type']
             for a in take['frames'][i]['actors'])]
    require(len(tracked)>=min(8,release-grip),'victim not recorded')
    motion=[at(take,i,soldier) for i in tracked]
    high=max(p[1] for p in motion)
    q=_point(damage[uid,tick]['tip'])
    require(damage[uid,tick]['type']=='generic' and math.dist(q,_point(damage[uid,tick]['pos']))<=2.5,
            'unrelated soldier damage')
    a=max(0,min(grip-27,release-73))
    b=min(len(take['frames']),release+26)
    low=min(p[1] for p in motion)
    require(high-low>6,'no visible lift')
    proof.update(victim=uid,hold=grip,damage=damage[uid,tick],impactTick=release,tracked=len(tracked),
                 gripServerTick=first,peak=high,lift=high-low)
    # Keep the entire arc and the ground in frame, including a 26-block lift.
    focus=[(min(col)+max(col))/2 for col in zip(*motion,q)]
    focus[1]+=1
    span=max(31,high-low+6)
    return [[shot('grab',a,b,55,shift(focus,span+7,-3,6),shift(focus,span,-5,10),focus)],
            [shot('claw',a,b,57,shift(focus,-span-5,2,11),shift(focus,-span,-4,6),focus)]]


def approve(game,release,*,projection=None):
    root,file,take,rows,_,proof=setup(game,release,read_only=projection is not None)
    _,walker,mode,*_=next(v.split() for _,_,k,v in rows if k=='PICKUP')
    proof.update(trench=line(rows),mode=mode,ship=walker)
    groups={'duel':duel,'claw':claw}[mode](take,rows,proof,walker)
    if projection:
        import hashlib
        dest,kind,expected_take,expected_log=projection
        require(kind==mode and proof['sha256']==expected_take and proof['notesSha256']==expected_log,
                'sealed source changed')
        root=dest/'config/radaraddon/director'
        require(not (dest/'field.tsv').exists() and not (root/'approved.txt').exists(),'used projection')
        (root/'takes').mkdir(parents=True,exist_ok=True)
        shutil.copyfile(game/'field.tsv',dest/'field.tsv')
        file=shutil.copyfile(file, root/'takes'/file.name)
        with (dest/'mods/early-warning-0.1.7.0.jar').open('rb') as f:
            proof['playbackJar']=hashlib.file_digest(f,'sha256').hexdigest()
        proof['archive']=game.parent.name
        (dest/'play-pickup').write_text(kind,encoding='utf8')
    suffix='_flight' if mode=='duel' else '_grip'
    export=file.with_name(file.stem+suffix+'.json')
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
