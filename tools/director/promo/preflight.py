"""Join server-side proof to the completed client take. Do not release go.txt on a failed gate."""
import bisect,collections,hashlib,json,math,re,shutil
from pathlib import Path
Counter=collections.Counter
SPAWN,HIT='PROJECTILE_SPAWN','PROJECTILE_HIT'
TANKS=('n1000','n90m')

def dump(path,body):
    tmp=path.with_suffix('.pending')
    tmp.write_text(json.dumps(body,separators=(',',':'),ensure_ascii=False,allow_nan=False),'utf8')
    tmp.replace(path)

def lerp(path,t):
    if t<=path[0][0]:return path[0][1:]
    i=bisect.bisect_left(path,t,key=lambda row:row[0])
    if i==len(path):return path[-1][1:]
    a,b=path[i-1],path[i]
    f=(t-a[0])/(b[0]-a[0])
    return [x+(y-x)*f for x,y in zip(a[1:],b[1:])]

def xz(a,b):return math.hypot(a[0]-b[0],a[2]-b[2])
def join(root):
    takefile=next((root/'takes').glob('take_*_promo.json'))
    raw=root/'raw_client.json'
    if not raw.exists():shutil.copy2(takefile,raw)
    take=json.loads(raw.read_text('utf8'))
    X,Y,Z=map(int,(root/'stage.txt').read_text().split())
    def world(x,y,z):return [X+x,Y+y,Z+z]
    samples=[list(map(int,r.split())) for r in (root/'clock.txt').read_text().splitlines()]
    # One row for every client-side director tick. Interpolate dropped render instants against the integrated server.
    clock=[p[1] for p in samples]
    if not all(y>=x for x,y in zip(clock,clock[1:])):raise ValueError('server clock reversed')
    def client(t):
        j=bisect.bisect_left(clock,t)
        if j==0:return 0.
        if j==len(clock):return float(samples[-1][0])
        return samples[j-1][0]+(t-clock[j-1])*(samples[j][0]-samples[j-1][0])/(clock[j]-clock[j-1])
    moves=collections.defaultdict(dict)
    for row in (root/'squads.txt').read_text().splitlines():
        t,group,uid,*pos=row.split()
        moves[group].setdefault(uid,[]).append([client(int(t)),*map(float,pos)])
    events=[json.loads(line) for line in (root/'action.jsonl').read_text().splitlines()]
    angles=collections.defaultdict(dict)
    for row in (root/'headings.txt').read_text().splitlines():
        t,group,uid,yaw,pitch=row.split()
        angles[uid][int(t)]=float(yaw),float(pitch)
    for e in events:
        if e['model']!='infantry' or e['type']!=SPAWN:continue
        uid=re.search(r'shooter=(\S+)',e['proof'])[1]
        vx,vy,vz=e['vel']
        angles[uid][e['t']]=math.degrees(math.atan2(-vx,vz)),-math.degrees(math.atan2(vy,math.hypot(vx,vz)))
    facing={}
    for uid,keys in angles.items():
        path=[]
        for rec,(yaw,pitch) in sorted(keys.items()):
            if path:yaw=path[-1][1]+math.remainder(yaw-path[-1][1],360)
            path.append([client(rec),yaw,pitch])
        facing['living_'+uid]=path
    metrics=json.loads((root/'metrics.json').read_text())
    tables=collections.defaultdict(list)
    for e in events:tables[e['projectileId']].append(e)
    actors=collections.defaultdict(list)
    # The client nearby-entity budget can fill with animals before either platoon.
    # Build the same living_<UUID> replay actors from authoritative five-tick waypoints.
    # The native playback then masks the corresponding present-day world entities.
    soldiers={'living_'+uid:path for unit in moves.values() for uid,path in unit.items()}
    for f in take['frames']:
        f['actors']=[a for a in f['actors'] if a['id'] not in soldiers]
        tick=f['t']
        for key,path in soldiers.items():
            p=lerp(path,tick)
            v=[(r-q)*5 for q,r in zip(lerp(path,tick-2),lerp(path,tick+2))]
            yaw,pitch=lerp(facing[key],tick)
            f['actors'].append(dict(kind='living',type='radaraddon:siege_soldier',id=key,
                                    pos=p,vel=v,yaw=yaw,pitch=pitch,roll=0))
        for a in f['actors']:
            if a['kind']=='ship':actors[a['id']].append([f['t'],*a['pos']])
    lookup={}
    for model,origin in [('n1000',world(-22,3,65)),('n90m',world(-26,3,-65)),('s50',world(22,10,-62))]:
        if actors:
            launchers={v['launcher'] for v in events if v['model']==model and v['type']==SPAWN}
            if len(launchers)>1:raise ValueError('ambiguous native gun IDs '+model)
            key=next(iter(launchers)) if launchers else min(actors,key=lambda k:xz(actors[k][0][1:],origin))
            if key not in actors:raise ValueError('missing native ship track '+key)
            lookup[model]=key
    rows=[];verified=[];fx=[];plane={}
    for model,width,sign in [('n1000',8,-1),('n90m',3,1)]:
        path=actors[lookup[model]]
        for j in range(5,len(path),4):
            t,x,y,z=path[j]
            if abs(z-path[j-5][3])<.07:continue
            for side in (-1,1):
                fx.append(dict(actor='tread',id=f'{model}_{t}_{side}',hit=False,
                          path=[[t,x+side*width,Y+.11,z-sign*(10 if model=='n1000' else 5)]]))
    for uid,data in tables.items():
        e=data[0];kind=e['model']
        if kind=='foot':
            fx.append(dict(actor=kind,id=uid,hit=False,path=[[client(e['t']),*e['pos']]]))
            continue
        if kind=='fighter':
            name=e['launcher']
            path=[p for p in actors[name] if client(data[0]['t'])<=p[0]<=client(data[-1]['t'])]
            plane=dict(id=name,blueprint=e['proof'],samples=len(data),recorded=len(actors[name]))
            fx.append(dict(actor=kind,id=uid,hit=False,path=path))
            continue
        if e['type']!=SPAWN:continue
        if kind!='infantry' and lookup.get(kind)!=e['launcher']:continue
        match=re.search(r'shooter=(\S+)',e['proof'])
        launcher='soldier_'+match[1] if match else e['launcher']
        impact=next((v for v in data if v['type']==HIT and v['t']>=e['t']),None)
        keys={r['t']:r['pos'] for r in data}
        path=[[client(t),*p] for t,p in sorted(keys.items())]
        if kind=='infantry':
            origin=e['pos'];tip=impact['pos'] if impact else [x+y for x,y in zip(origin,e['vel'])]
            path=[[client(e['t']),*origin],[client(e['t'])+1.3,*tip]]
        for v in [e,impact]:
            if v:
                verified.append(dict(t=round(client(v['t'])),type=v['type'],sourceId=launcher,sourceModel=kind,
                    projectileId=uid,pos=v['pos'],serverTick=v['t'],proof=v['proof']))
        fx.append(dict(actor=kind,id=uid,hit=bool(impact),path=path))
        if kind in TANKS:
            rows.append(dict(actor=kind,id=uid,t=round(client(e['t'])),rec=e['t'],hit=round(client(impact['t'])) if impact else None,
                             muzzle=e['pos'],impact=impact['pos'] if impact else None,path=path))
    # Native client projectile notifications can lack gun identity or arrive late.
    # Keep the pristine take and store server observations once per verified UUID.
    take['events']=[e for e in take['events'] if e.get('projectileId') not in tables]+verified
    take['events'].sort(key=lambda e:e['t'])
    # Two local placeholders in this pack are zero bytes. Retain the event, timestamp,
    # spatial gain and pitch. Record the exact substitute, never write to either asset.
    alternate={'cannon_fire':'naval_cannon_fire','auto_cannon_fire':'xin_ji_qiang_kai_huo_'}
    sounds=Path(__file__).resolve().parents[3]/'src/main/resources/assets/radaraddon/sounds'
    changes=Counter()
    for original,replacement in alternate.items():
        source=sounds/(original+'.ogg')
        if not source.is_file() or source.stat().st_size:continue
        if not (sounds/(replacement+'.ogg')).stat().st_size:raise ValueError('invalid replacement sound')
        for sound in take['events']:
            if sound.get('path')!='radaraddon:sounds/'+original+'.ogg':continue
            sound['originalPath']=sound['path']
            sound['path']='radaraddon:sounds/'+replacement+'.ogg'
            changes[original+' -> '+replacement]+=1
    take['summary']['soundSubstitutions']=changes
    # The integrated server can observe fast CBC rounds between network packets.
    # Reuse the actual entity UUID, type and samples. Keep the unmodified client take alongside.
    for shot in rows:
        if not shot['hit']:continue
        name=next(e['proof'].split()[-1] for e in verified if e['projectileId']==shot['id'] and e['type']==SPAWN)
        if ':' not in name:raise ValueError('no registry ID '+name)
        path=shot['path']
        for f in take['frames']:
            f['actors']=[a for a in f['actors'] if a['id']!=shot['id']]
            t=f['t']
            if t<shot['t'] or t>shot['hit']:continue
            p=lerp(path,t)
            v=[(q-r)*20 for q,r in zip(lerp(path,t+.5),lerp(path,t-.5))]
            f['actors'].append(dict(kind='projectile',id=shot['id'],type=name,pos=p,vel=v,
                yaw=math.degrees(math.atan2(-v[0],v[2])),pitch=-math.degrees(math.atan2(v[1],math.hypot(v[0],v[2]))),roll=0))
    take['summary']['counts']=dict(Counter(e['type'] for e in take['events']))
    by_unit=collections.defaultdict(Counter)
    by_source=collections.defaultdict(Counter)
    for event in verified:
        by_unit[event['sourceModel']][event['type']]+=1
        by_source[event['sourceId']][event['type']]+=1
    sections={}
    for group,members in moves.items():
        d={uid:xz(p[0][1:],p[-1][1:]) for uid,p in members.items()}
        fire=sum((by_source.get("soldier_"+uid,Counter()) for uid in members),Counter())
        sections[group]=dict(nativeId=metrics.get(group+'SquadId'),meanNetXZ=sum(d.values())/len(d),
                             memberNetXZ=d,events=fire)
    take['summary']['battle']=dict(continuousTrench=metrics.get('span',0),sections=sections,
        netXZ={model:xz(actors[key][0][1:],actors[key][-1][1:]) for model,key in lookup.items()},
        eventsByModel=by_unit,eventsByLauncher=by_source)
    take['fieldSurvey']=dict(origin=[X,Y,Z],metrics=metrics,squads=moves,ships=lookup,weaponTracks=rows,plane=plane,
                             opposingSides=[['n1000','infantry'],['s50','n90m']],
                             air=[x['path'] for x in fx if x['actor']=='fighter'],rawSHA256=hashlib.sha256(raw.read_bytes()).hexdigest())
    dump(takefile,take)
    dump(root/'fx.json',fx)
    return takefile

def verify(root,file,*,save=True):
    take=json.loads(file.read_text('utf8'))
    survey=take['fieldSurvey'];m=survey['metrics']
    lines=[file.name,'take SHA-256 '+hashlib.sha256(file.read_bytes()).hexdigest(),
           'isolation terrain TERR2  '+str(survey['origin'])+'  client ticks '+str(take['durationTicks'])]
    failed=[]
    def check(ok,message):
        lines.append(('PASS ' if ok else 'FAIL ')+message)
        if not ok:failed.append(message)
    check(m.get('span',0)>=60 and m.get('sandbags',0)>=100,
        'main trench BFS contiguous=%g network=%g usable=%g sandbags=%g'%(m.get('span',0),m.get('networkSpan',0),m.get('walkableTrenchCells',0),m.get('sandbags',0)))
    check(m.get('plainsOf9',0)>=6 and m.get('coast',0)>500 and m.get('clearanceSpan',0)>=150 and m.get('roadRelief',999)<=4,
        'inland coast=%.0f plains=%g/9 sight corridor=%g road relief=%g'%(m.get('coast',0),m.get('plainsOf9',0),m.get('clearanceSpan',0),m.get('roadRelief',999)))
    check(len(set(survey['ships'].values()))==3,'distinct active hulls '+str(survey['ships']))
    lines.append("Opposing sides: N1000 and infantry -> -Z / S50 and N90M -> +Z")
    progress={}
    for model,key in survey['ships'].items():
        p=[a['pos'] for f in take['frames'] for a in f['actors'] if a['id']==key]
        d=xz(p[0],p[-1])
        dz=p[-1][2]-p[0][2]
        progress[model]=(p[0][2],p[-1][2])
        check(d>=20 and dz*(-1 if model=='n1000' else 1)>0 and len(p)>.90*len(take['frames']),
              f'{model} {key} net XZ={d:.3f} dZ={dz:+.3f} start={p[0]} end={p[-1]}')
    gaps=[a-b for a,b in zip(progress['n1000'],progress['s50'])]
    check(gaps[0]-gaps[1]>=40 and gaps[1]>0,
          f'opposing N1000 and S50, longitudinal separation {gaps[0]:.2f} -> {gaps[1]:.2f}')
    squads=set()
    for group in ('alpha','bravo'):
        troops=survey['squads'].get(group,{})
        members=set(troops)
        net=[xz(p[0][1:],p[-1][1:]) for p in troops.values()]
        mean=sum(net)/max(1,len(net))
        shots=take['summary']['battle']['sections'].get(group,{}).get('events',{})
        guns={'soldier_'+u for u in members}
        armed={e['sourceId'] for e in take['events'] if e['type']==SPAWN and e.get('sourceId') in guns}
        check(mean>=10 and len(members)>=4 and not members.intersection(squads) and len(armed)>=2,
            f'{group} native squad {m.get(group+"SquadId")} size={len(net)} mean net XZ={mean:.3f} members='+
            str([round(a,2) for a in net])+f' shooters={len(armed)} '+str(shots))
        squads.update(members)
    check('alphaSquadId' in m and 'bravoSquadId' in m and m['alphaSquadId']!=m['bravoSquadId'],'separate infantry command groups')
    shots=[]
    for who in ('n1000','n90m','s50','infantry'):
        s=[e for e in take['events'] if e.get('sourceModel')==who and e['type']==SPAWN]
        impacts=[e for e in take['events'] if e.get('sourceModel')==who and e['type']==HIT]
        ids={e['projectileId'] for e in s}
        hits={e['projectileId'] for e in impacts}&ids
        quarters={min(3,e['serverTick']//275) for e in s}
        if who=='s50':
            check(len(ids)==m.get('s50BeltShots') and len(hits)==m.get('s50HitCount'),
                  'belt debits and real HMG projectiles agree')
        check(len(ids)>=(2 if who in TANKS else 8) and len(hits)>=(2 if who in TANKS else 1)
            and (who in TANKS or len(quarters)>=3),f'{who} {SPAWN}={len(ids)} {HIT}={len(hits)} intervals={len(quarters)}/4')
        if who in TANKS:
            for e in s:
                impact=next((v for v in impacts if v['projectileId']==e['projectileId']),None)
                lines.append('  '+str(e['sourceId'])+' '+e['projectileId']+' server@'+str(e['serverTick'])+' hit='+(str(impact['serverTick'])+' '+impact['proof'] if impact else 'unconfirmed'))
            shots.extend([x for x in survey['weaponTracks'] if x['actor']==who and x['hit'] is not None and
                          len(x['path'])>=3 and (x['impact'][2]-x['muzzle'][2])*(-1 if who=='n1000' else 1)>12])
    check(all(sum(x['actor']==m for x in shots)>=2 for m in TANKS),'two-way flight with physical contact '+str([(x['actor'],x['t'],x['hit']) for x in shots]))
    check(min(m.get(f's50Foot{i}Contacts',0) for i in range(4))>=3 and
          m.get('s50Steps',0)>8 and m.get('s50MovingLegs')==4 and m.get('s50JointSamples',0)>400 and
          m.get('s50RawJitter',0)>m.get('s50SmoothJitter',0),'S50 gait '+str({k:round(v,4) for k,v in m.items() if k.startswith('s50')}))
    air=survey['air'][0] if survey['air'] else []
    plane=survey['plane'];height=min((q[2] for q in air),default=0)-survey['origin'][1]
    lines.append('Aircraft native mounts '+str({k:v for k,v in m.items() if k.startswith('fighter')}))
    check(m.get('fighterLifetime')==-1 and m.get('fighterMaxTime')==-1,
          'airframe lifetime held for sequential camera passes')
    lines.append('Empty audio resource substitutions '+str(take['summary']['soundSubstitutions']))
    span=xz(air[0][1:],air[-1][1:]) if air else 0
    check(plane.get('id') not in survey['ships'].values() and m.get('fighterBlockEntities',0)>=12
          and m.get('fighterMissileRacks',0)+m.get('fighterCannonMounts',0)>0 and
          any('ship_'+str(h[0])==plane.get('id') and h[7] and len(h[8])>10 for h in take['hulls'])
          and len(air)>=100 and span>120 and height>9 and air[0][1]>=survey['origin'][0]+77 and air[-1][1]<=survey['origin'][0]-5,
          f'VS aircraft {plane} flight samples={len(air)} distance={span:.2f} min center AGL={height:.2f}')
    soldiers={'living_'+uid for group in survey['squads'].values() for uid in group}
    check(len(soldiers)==24 and all(soldiers.issubset({a['id'] for a in f['actors']}) for f in take['frames']),
          'all 24 native soldiers in replay with sampled positions and orientations')
    check(all('living_'+e['sourceId'][8:] in soldiers for e in take['events'] if e.get('sourceModel')=='infantry'),
          'every rifle ray matched to a recorded soldier UUID')
    check(not any(take['summary'][k] for k in ('droppedFrames','droppedEvents','droppedSounds')),'no capture drops')
    lines+=['REJECTED - do not export' if failed else 'PASS - ready for camera planning']
    text='\n'.join(lines)
    print(text,flush=True)
    if save:(root/'gate.txt').write_text(text+'\n','utf8')
    elif (root/'gate.txt').read_text('utf8')!=text+'\n':raise ValueError('preflight report changed')
    if failed:raise ValueError('failed preflight')
    return take,shots
