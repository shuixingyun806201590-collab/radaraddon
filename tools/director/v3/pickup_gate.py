"""Release only the individually witnessed insert from a sealed production take."""
import collections,json,math,sys
from pathlib import Path
from audit_take import read,fingerprint,SHIP
from release import require,write
from armor_gate import _point,_fields,_distance

def issue(root,take,proof,groups):
    approval=root/'approved.txt'
    require(not approval.exists() and proof['ok'] and (root/'gate.txt').read_text(encoding='utf8').strip().endswith('PASS'),'no clearance')
    sig=['NATIVE_V3_PASS',take.stem,fingerprint(take),proof['notesSha256'],fingerprint(root/'gate.txt')]
    require(1<=len(groups)<=12,'passes')
    for i,g in enumerate(groups,1):
        timeline=[]
        total=sum(b-a for a,b,c in g)
        speed=min(4,max(.25,total/415))
        require(18<=total/(20*speed)<=32,'duration')
        prev=0
        for a,b,c in g:
            require(prev<=a<b<=proof['durationTicks'],'source time')
            prev=b
            timeline.append(dict(startTick=a,endTick=b,camId=c['camId'],speed=speed))
        plan=dict(schemaVersion=2,takeId=take.stem,output=dict(width=1920,height=1080,fps=30,audio=True,subtitles=False),
                  cameras=[c for _,_,c in g],timeline=timeline)
        path=root/f'batch{i}.json'
        write(path,plan)
        sig.append(fingerprint(path))
    print((root/'gate.txt').read_text(encoding='utf8'),flush=True)
    tmp=root/'approval.tmp'
    tmp.write_text('\n'.join(sig)+'\n',encoding='utf8')
    tmp.rename(approval)

def setup(game,release=SHIP,*,read_only=False):
    root=game/'config/radaraddon/director'
    require(read_only or not (root/'approved.txt').exists(),'already released')
    checks=(game/'checks.txt').read_text(encoding='utf8')
    require(' sealed ' in checks and '/director rec stop' in checks and ' FAIL ' not in checks,'unsealed')
    file,=(root/'takes').glob('take_*_v3.json')
    take=json.loads(file.read_text(encoding='utf8'))
    rows=read(game/'field.tsv')
    require(fingerprint(game/'mods/early-warning-0.1.7.0.jar')==release and any(k=='OFFICIAL' and v==release for _,_,k,v in rows),'installation')
    counts=collections.Counter(e['type'] for e in take['events'])
    n=take['durationTicks']
    require(len(take['frames'])==n and counts==take['summary']['counts'],'take consistency')
    require(not take['nativeDrops'] and not any(take['summary'][k] for k in ('droppedFrames','droppedEvents','droppedSounds')),'capture drops')
    clock=[(int(v.split()[0]),r) for _,r,k,v in rows if k=='CLOCK']
    require([i for i,_ in clock]==list(range(n)),'clock')
    def tick(r):return min(clock,key=lambda p:abs(p[1]-r))[0]
    events=collections.defaultdict(list)
    for _,r,k,v in rows:
        if k!='CLOCK' and -2<=r<=clock[-1][1]+1:events[k].append((tick(r),v))
    hulls={str(h[0]):h[7] for h in take['hulls']}
    result=dict(take=file.name,sha256=fingerprint(file),notesSha256=fingerprint(game/'field.tsv'),durationTicks=n,
                hulls=hulls,events=counts,jar=release,ok=False)
    return root,file,take,rows,events,result

def shift(p,x,y,z):return [p[0]+x,p[1]+y,p[2]+z]
def shot(name,a,b,fov,start,end,subject,roll=0):
    c=dict(camId=name,archetype='lineup_flyby',fov=fov,rollDeg=roll,avoidOcclusion=False,smoothTauSec=.025,
           dollyStart=start,dollyEnd=end)
    c['lookAtEntity' if isinstance(subject,str) else 'lookAt']=subject
    return a,b,c

def approve(game):
    root,file,take,rows,events,proof=setup(game)
    deploy,=[v.split() for _,_,k,v in rows if k=='PICKUP']
    _,walker,mode,*_=deploy
    n=take['durationTicks']
    sid='ship_'+walker
    def xyz(t,id=sid):return next(a['pos'] for a in take['frames'][t]['actors'] if a['id']==id)
    require(proof['hulls'].get(walker),'walker model')
    proof['mode']=mode
    if mode=='jump':
        phases={v:t for t,v in events['PHASE']}
        lift,land=phases['HIGH_LEAP'],phases['LAND_IMPACT']
        require(lift<phases['GLIDE_DESCENT']<land,'incomplete jump')
        peak=max(range(lift,land),key=lambda t:xyz(t)[1])
        height=xyz(peak)[1]-xyz(lift)[1]
        require(height>4,'no jump')
        proof.update(phases=phases,peak=peak,height=height)
        a=max(lift-7,0)
        b=min(n,max(land+22,a+94))
        base=xyz(lift)
        groups=[[shot('ascent',a,peak,54,shift(base,-24,-6,15),shift(xyz(peak),-26,-13,8),sid,-2),
                 shot('plunge',peak,b,58,shift(xyz(peak),23,12,22),shift(xyz(b-1),24,2,15),sid,2)]]
    elif mode in ('sting','retaliate','range'):
        _,target=events['TARGET'][0]
        other,model=target.split()[:2]
        require(_fields(target)['armorSide']=='-1' and proof['hulls'].get(other),'enemy model')
        oid='ship_'+other
        proof.update(opponent=model,ship=walker,target=other)
        joins={d['uuid']:(i,d) for i,v in events['CBC_JOIN'] if (d:=_fields(v))['target'] in (walker,other)}
        gun=[(i,d) for i,d in joins.values() if d['launch']==walker and d['target']==other]
        proof['autocannon']=len(gun)
        if mode=='sting' and model=='n90m' and not events['STING_CONTACT'] and not events['ARMOUR_SKIRT']:
            # A light vehicle was thrown. Qualify it for a separate gun insert only.
            victims=[e for e in take['events'] if str(e.get('shipId'))==other and e['type']=='COOKOFF']
            eject=[e for e in take['events'] if str(e.get('shipId'))==other and e['type']=='TURRET_EJECT']
            require(gun and victims and eject and victims[0]['serverTick']==eject[0]['serverTick'],'no real gun kill')
            death=victims[0]
            source=[_fields(v) for i,v in events['ARMOR_LIFE'] if 'kind=COOKOFF' in v and _fields(v)['launch']==walker]
            require(source and source[0]['duringCBC'] in {q['uuid'] for _,q in gun},'unattributed kill')
            require(any(_fields(v)['uuid']==source[0]['duringCBC'] and _fields(v)['ship']==other and
                    int(_fields(v)['tick'])==death['serverTick'] for _,v in events['CBC_RAW']),'no contact')
            proof.update(mode='gun_kill',tailContacts=0,cookoff=death['t'],event=source[0])
            base=xyz(gun[0][0])
            point=death['pos']
            hit=death['t']
            groups=[[shot('fling',hit-120,hit-67,57,shift(base,19,1,13),shift(base,23,1,18),shift(base,0,0,12),-2),
                    shot('burst',hit-67,hit-16,46,shift(base,-12,-1,16),shift(base,-9,-3,12),shift(base,0,0,5),2),
                    shot('kill',hit-16,hit+54,50,shift(point,23,4,-6),shift(point,15,1,-9),shift(point,0,4,0))]]
        elif mode=='sting':
            require(model!='n1000','wrong vehicle for close combat')
            hit,data=events['STING_CONTACT'][0]
            src,dst,contact,depth=data.split()
            require(src==walker and dst==other and any(_fields(v)['ship']==walker and
                    _fields(v)['target']==other for _,v in events['S50_PIERCE']),'missing native sting')
            point=_point(contact)
            require(math.dist(point,xyz(hit,oid))<24,'miss')
            proof.update(contact=point,contactTick=hit,depth=int(depth.split('=')[1]),contacts=len(events['STING_CONTACT']),
                         plates=events['ARMOUR_SKIRT'],mass=events['DISPLACEMENT'],
                         setup=[v for _,_,k,v in rows if k=='FIELD_KIT'],pierce=events['S50_PIERCE'])
            base=xyz(hit)
            center=[(2*x+y)/3 for x,y in zip(point,base)]
            a=max(events['TARGET'][0][0]+4,hit-86)
            b=min(n,max(hit+68,a+97))
            end=hit-15
            center[1]+=3
            groups=[[shot('prime',a,end,46,shift(base,13,-2,21),shift(base,9,-2,14),shift(base,0,0,5),-2),
                     shot('sting',end,hit+25,45,shift(point,16,12,-7),shift(point,10,8,-4),shift(point,0,2,0),1),
                     shot('plating',hit+25,b,49,shift(point,-9,9,-10),shift(point,-8,5,-6),shift(point,0,2,0),-2)],
                    [shot('strikeWide',a,b,46,shift(center,29,5,12),shift(center,24,1,2),center,-1)]]
        elif mode=='range':
            require(model=='n1000','not a long range target')
            pairs={}
            for i,f in enumerate(take['frames']):
                pair={a['id']:a['pos'] for a in f['actors'] if a['id'] in {sid,oid}}
                if len(pair)==2:pairs[i]=_distance(pair[sid],pair[oid])
            require(pairs,'missing joint tracks')
            contacts=[(i,c) for i,v in events['CBC_RAW'] if (c:=_fields(v))['uuid'] in joins and
                      c['ship']==walker and c['launch']==other and c['paired']=='true' and joins[c['uuid']][1]['target']==walker]
            breaks=[z for z in take['events'] if z['type']=='PART_BREAK' and str(z.get('shipId'))==walker]
            require(contacts,'no N1000 impact')
            hit,raw=next(((i,c) for i,c in contacts if any(c['uuid'] in z['detail'] for z in breaks)),contacts[0])
            fire,src=joins[raw['uuid']]
            pf='proj_'+raw['uuid']
            spawns=[z['t'] for z in take['events'] if z.get('projectileId')==pf and z['type']=='PROJECTILE_SPAWN']
            require(spawns and abs(spawns[0]-fire)<=12,'missing shell track')
            delta=spawns[0]-fire
            fire+=delta
            hit+=delta
            where=_point(raw['pos'])
            muzzle=_point(src['pos'])
            damage=next(z for z in breaks if raw['uuid'] in z['detail'])
            require(abs(damage['t']-hit)<=5,'unmatched limb hit')
            hit=damage['t']
            where=damage['pos']
            a=max(min(pairs)+3,fire-99)
            end=min(max(pairs),hit+26)
            ranges=[pairs[i] for i in range(a,end)]
            proof.update(hitTick=hit,fireTick=fire,impact=where,muzzle=muzzle,shot=src,contact=raw,
                         partBreaks=breaks,eligible=[a,end],minRange=min(ranges),maxRange=max(ranges),
                         atImpact=pairs[hit],atFire=pairs[fire],shellToJoint=_distance(where,muzzle),
                         rangeExcludedFrom=next((i for i,d in pairs.items() if d<100),None))
            require(min(ranges)>=100 and _distance(where,muzzle)>100,'range too short')
            base=xyz(fire,oid)
            groups=[[shot('tracks',a,fire-64,48,shift(base,26,0,-11),shift(base,19,-1,9),oid,2),
                     shot('standoff',fire-64,fire-17,45,shift(base,-36,18,36),shift(base,-16,12,34),shift(base,1,3,-48),-1),
                     shot('cannon',fire-17,fire+6,45,shift(muzzle,17,2,-13),shift(muzzle,11,-1,-9),shift(muzzle,0,0,4),-2),
                     shot('armor',fire+6,end,48,shift(where,17,-2,14),shift(where,11,2,5),where,2)]]
        else:raise ValueError(mode)
    else:
        raise ValueError(mode)
    proof['ok']=True
    write(root/'audit.json',proof)
    (root/'gate.txt').write_text(json.dumps(proof,ensure_ascii=False)+'\nPASS\n',encoding='utf8')
    issue(root,file,proof,groups)
if __name__=='__main__':approve(Path(sys.argv[1]).resolve())
