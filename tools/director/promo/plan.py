"""Plan two sequential native passes only after the joined, on-disk take passes its gates."""
import sys,math,json,traceback,hashlib
from pathlib import Path
from preflight import join,verify,dump,lerp,xz
sys.path.insert(0,str(Path(__file__).resolve().parents[1]))
from validate_director_plan import validate,duration

def clearance(root,take,cams,cuts):
    """Test rails in recorded hull-local coordinates, including pitch, roll and ship scale."""
    bodies={'ship_'+str(h[0]):h[1:7] for h in take['hulls']}
    walker=take['fieldSurvey']['ships']['s50']
    if not set(take['fieldSurvey']['ships'].values())<=bodies.keys():raise ValueError('missing hull extents')
    def cross(a,b):return [a[1]*b[2]-a[2]*b[1],a[2]*b[0]-a[0]*b[2],a[0]*b[1]-a[1]*b[0]]
    result={}
    for cam,clip in zip(cams,cuts):
        if 'dollyStart' not in cam:continue
        minimum=1e9;radius=1e9
        a,b=clip['startTick'],clip['endTick']
        for frame in take['frames']:
            if not a<=frame['t']<=b:continue
            u=(frame['t']-a)/(b-a)
            if cam['archetype']=='aftermath_pullback':u=u*u*(3-2*u)
            eye=[p+(q-p)*u for p,q in zip(cam['dollyStart'],cam['dollyEnd'])]
            for actor in frame['actors']:
                if actor['id'] not in bodies:continue
                h=bodies[actor['id']]
                v=[p-q for p,q in zip(eye,actor['pos'])]
                if actor['id']==walker:radius=min(radius,math.hypot(*v))
                axis=[-x for x in actor['quat'][:3]]
                c=cross(axis,v);d=cross(axis,c)
                local=[(v[i]+2*(actor['quat'][3]*c[i]+d[i]))/actor['scale'][i]+actor['pivot'][i]-h[i] for i in range(3)]
                gap=math.hypot(*(max(0,-local[i],local[i]-h[i+3]) for i in range(3)))
                minimum=min(minimum,gap)
        result[cam['camId']]=dict(closestHull=round(minimum,3),walkerCenter=round(radius,3))
        if not 2.5<=minimum<1e9 or not 21<=radius<1e9:raise ValueError(('unsafe camera rail',cam['camId'],minimum,radius))
    dump(root/'clearance.json',result)

def schedule(root,take,rounds):
    s=take['fieldSurvey']
    X,Y,Z=s['origin']
    def w(x,y,z):return [X+x,Y+y,Z+z]
    def plus(p,x,y,z):return [p[0]+x,p[1]+y,p[2]+z]
    ids=s['ships'];spider=ids['s50'];g=ids['n1000'];opp=ids['n90m']
    tracks={k:[[f['t'],*a['pos']] for f in take['frames'] for a in f['actors'] if a['id']==k] for k in ids.values()}
    def at(k,t):return lerp(tracks[k],t)
    clock=[[int(b),int(a)] for a,b in (line.split() for line in (root/'clock.txt').read_text().splitlines())]
    def c(i):return round(lerp(clock,i)[0])
    out=dict(width=1920,height=1080,fps=30,audio=True,subtitles=False)
    cams=[];cuts=[]
    def fly(name,d,lo,hi,p,q,target,fov,roll=0,slow=False,kind='lineup_flyby',offset=None):
        if lo<0 or hi<=lo or cuts and lo<cuts[-1]['endTick']:raise ValueError((name,lo,hi,cuts[-1:]))
        cam=dict(camId=name,archetype=kind,fov=fov,avoidOcclusion=False,smoothTauSec=.055,rollDeg=roll)
        if kind=='projectile_bridge':
            cam.update(followEntity=target,localOffset=offset,lookAtEntity=target,smoothTauSec=.015)
        else:
            cam.update(dollyStart=p,dollyEnd=q)
            if isinstance(target,str):cam.update(lookAtEntity=target)
            else:cam.update(lookAt=target)
            if math.dist(p,q)<2:raise ValueError('static '+name)
        cams.append(cam)
        cuts.append(dict(camId=name,startTick=lo,endTick=hi,speed=(hi-lo)/(20*d),
                         fadeInSec=0,fadeOutSec=0,pacingTag='quiet_build' if slow else 'whip_cut'))
    # Keep grass, sandbags and the full moving column on screen. Unpublished warm-up uses the same entrance.
    fly('preroll',1.35,0,c(27),w(110,17,14),w(104,15,11),w(-11,1,2),78)
    fly('line',3.4,c(27),c(87),w(104,15,11),w(77,4.2,8),w(-11,1,2),78,-2)
    fly('trench',5.1,c(87),c(173),w(77,4.2,8),w(1,3.8,6),w(0,1,-5),79,-2.5)
    # Use measured formation positions to drive the runner, not the invisible operator.
    troops=s['squads']['alpha']
    routes=[]
    for uid,path in troops.items():
        for launch in range(176,196,2):
            start=c(launch);end=c(launch+40)
            p=lerp(path,start);q=lerp(path,end)
            err=max(abs(lerp(path,start+(end-start)*f)[2]-p[2]*(1-f)-q[2]*f) for f in (.2,.4,.6,.8))
            score=p[2]-q[2]-abs(p[0]-X-15)*.45-err
            routes.append((score,uid,start,end,p,q))
    _,runner,start,end,p,q=max(routes)
    if p[2]-q[2]<2:raise ValueError('no Alpha push in running shot')
    fly('charge',2.05,start,end,[p[0]-1.65,Y+1.41,p[2]+4.45],[q[0]-.95,Y+1.49,q[2]+4.15],w(17,1.36,-9),77,-2)
    fire=[e for e in take['events'] if e.get('sourceModel')=='infantry' and e['type']=='PROJECTILE_SPAWN'
          and e['sourceId'].removeprefix('soldier_') in troops and 255<=e['serverTick']<=289]
    if not fire:raise ValueError('missing over-the-shoulder fire')
    event=min(fire,key=lambda e:abs(e['serverTick']-272)+abs(e['pos'][0]-X-15)*.85)
    action=event['t']
    a,b=end,max(end+13,action-10)
    if b>action-4:raise ValueError('camera must lead the rifle')
    print('charge',runner,'net',xz(p,q),'shoulder',event['sourceId'],'fire tick',action,flush=True)
    fly('stride',2.15,a,b,plus(at(spider,a),38,-6.8,17),plus(at(spider,b),27,-6.35,32),spider,49,-2.2)
    a,b=b,min(c(296),action+19)
    foot=lerp(troops[event['sourceId'][8:]],action)
    fly('shoulder',1.55,a,b,plus(foot,-1.18,1.34,2.05),plus(foot,-.54,3.25,3.1),
        plus(event['pos'],.9,1.02,-9),66,1.8)
    fly('parapet',1.05,b,c(307),w(9,.76,-1.26),w(17.65,.87,-1.26),spider,46,-1.8)
    fly('air',1.65,c(307),c(345),w(51,9.2,23),w(-1,6.3,25),s['plane']['id'],65,4.2)
    first=sorted([r for r in rounds if r['actor']=='n1000'],key=lambda a:a['t'])
    other=sorted([r for r in rounds if r['actor']=='n90m'],key=lambda a:a['t'])
    hot=first[-1]
    if first[0]['t']<c(365):raise ValueError('early main gun')
    cut=first[0]['t']-22
    a=max(c(345),cut-110);b=cut
    fly('treads',1.55,a,b,plus(at(g,a),19,-.45,16),plus(at(g,b),17,-.8,5),g,58,-3.8)
    split=len(cams)
    one=first[0];two=next(r for r in other if r['t']>one['t']+16)
    hit=hot['hit']
    # Reserve the last half second for the moving shell and land the strike on the 30s beat.
    # Let the main gun flash develop for two source ticks before cutting away.
    bridge=hot['t']+min(2,hit-hot['t']-3)
    opening=bridge-64
    def muzzle(r,name,d,lo,hi,offset=1):
        p=r['muzzle']
        ship=ids[r['actor']]
        loc=at(ship,r['t'])
        # Offset perpendicular to the measured bore. Pass with the gun and its brake in the foreground.
        fly(name,d,lo,hi,plus(p,-offset*21,4.2,offset*9),plus(p,-offset*14,.4,-offset*7),
            [p[i]*.76+loc[i]*.24 for i in range(3)],54,-2.4)
    muzzle(one,'first_fire',2.05,cut,min(one['t']+20,two['t']-17),-1)
    muzzle(two,'counter',1.9,two['t']-16,two['t']+14,1)
    lo=two['t']+14
    if opening-lo<17:raise ValueError('short exchange')
    # Dynamic tracking pass along the outer side of both formations.
    cross=next((r for r in rounds if lo+8<r['t']<opening-5),None)
    stop=min(opening,lo+105)
    if cross:stop=min(opening,cross['t']+17)
    fly('sweep',3.05,lo,stop,w(-53,8,-43),w(-50,9.8,24),w(-24,4,4),76,4.6)
    if bridge<=hot['t']:raise ValueError('invalid shell timing')
    muzzle(hot,'salvo',4,opening,bridge,-1)
    fly('ballistic',.5,bridge,hit,None,None,hot['id'],72,0,kind='projectile_bridge',offset=[1.75,1.1,-5.15])
    fly('detonation',2,hit,hit+40,w(73,19,-8),w(59,16,9),w(-8,4,-7),60,-2)
    a=hit+40;b=hit+90
    choices=[(xz(at(k,a),at(k,b)),k) for k in (g,spider,opp)]
    moving=next((key for dist,key in choices if dist>=.9),max(choices)[1])
    if max(choices)[0]<.65:raise ValueError('no moving hero at 32 seconds')
    if moving==spider:
        start=plus(at(moving,a),32,-5,23);end=plus(at(moving,b),22,-6,34)
    elif moving==opp:
        start=plus(at(moving,a),-18,2,21);end=plus(at(moving,b),-25,-.12,7)
    else:
        start=plus(at(moving,a),-19,3,-34);end=plus(at(moving,b),-33,-.62,-15)
    fly('advance',2.5,a,b,start,end,moving,46,-3.2)
    fly('withdraw',3.3,b,b+66,w(26,42,37),w(86,82,68),w(-3,2,-3),65,-1,True,'aftermath_pullback')
    cuts[-1]['fadeOutSec']=.8
    clearance(root,take,cams,cuts)
    doc=dict(schemaVersion=2,takeId=take['takeId'],output=out)
    for i,sl in enumerate((slice(0,split),slice(split,None)),1):
        part=dict(doc,cameras=cams[sl],timeline=cuts[sl])
        validate(part,take)
        dump(root/('batch%d.json'%i),part)
    plan=dict(doc,cameras=cams[1:],timeline=cuts[1:],profile='promo38',targetDurationSec=37.8,
              treatment='frontline_v2')
    time=0
    for clip in plan['timeline']:
        lo,hi=clip['startTick'],clip['endTick']
        triggers=[(v-lo)/(clip['speed']*20) for r in rounds for v in (r['t'],r['hit']) if lo<=v<hi]
        if triggers:
            clip['shockSec']=triggers
            clip['weaponCues']=[dict(type=k,offset=(tick-lo)/(clip['speed']*20))
                                for r in rounds for k,tick in (('fire',r['t']),('hit',r['hit'])) if lo<=tick<hi]
        print(f"{time:.2f} {clip['camId']} ticks {lo}..{hi} speed={clip['speed']:.3f}",flush=True)
        time+=duration(clip)
    validate(plan,take);dump(root/'director_plan.json',plan)
    return plan

def shotlist(root):
    file=join(root)
    take,rounds=verify(root,file)
    schedule(root,take,rounds)
    if hashlib.sha256(file.read_bytes()).hexdigest() not in (root/'gate.txt').read_text():
        raise ValueError('take changed after preflight')
    flag=root/'go.tmp';flag.write_text(take['takeId'],'utf8');flag.replace(root/'go.txt')
if __name__=='__main__':
    root=Path(sys.argv[1])
    try:shotlist(root)
    except Exception:
        traceback.print_exc()
        (root/'rejected.txt').write_text(traceback.format_exc(),'utf8')
        sys.exit(1)
