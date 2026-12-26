"""Build a 1134-frame edit and two playable director v2 batches from the resident take."""
import json, math, sys
from pathlib import Path
sys.path.insert(0,str(Path(__file__).resolve().parents[1]))
from validate_director_plan import read_json, validate

def shotlist(root):
    take=read_json(next((root/'takes').glob('take_*_promo.json')))
    X,Y,Z=map(int,(root/'stage.txt').read_text().split())
    def w(x,y,z):return [X+x,Y+y,Z+z]
    ships={}
    for f in take['frames']:
        for a in f['actors']:
            if a['kind']=='ship':
                ships.setdefault(a['id'],[]).append((f['t'],a))
    def closest(x,z):
        return min(ships,key=lambda k:math.dist(ships[k][0][1]['pos'],w(x,4,z)))
    s,g,t=closest(44,5),closest(-57,-10),closest(-47,46)
    assert len({s,g,t})==3,ships.keys()
    def at(k,time):
        return min(ships[k],key=lambda pair:abs(time-pair[0]))[1]['pos']
    arrows=[e for e in take['events'] if e['type']=='PROJECTILE_SPAWN']
    arrow=min(arrows,key=lambda e:abs(e['t']-555))
    a=arrow['t']
    assert a>470 and a+200<take['durationTicks'],a
    print("tracks",s,g,t,"launch",a,arrow['projectileId'])
    out=dict(width=1920,height=1080,fps=30,audio=True,subtitles=False)
    cams=[];cuts=[]
    def add(name,kind,duration,lo,hi,fov,tag="whip_cut",**kw):
        assert hi>lo and (not cuts or lo>=cuts[-1]['endTick'])
        cams.append(dict(camId=name,archetype=kind,fov=fov,avoidOcclusion=False,**kw))
        cuts.append(dict(camId=name,startTick=lo,endTick=hi,speed=(hi-lo)/(20*duration),
                         fadeInSec=0,fadeOutSec=0,pacingTag=tag))
    def track(name,k,duration,lo,hi,offset,fov,roll=0):
        add(name,'lead_chase_dutch' if roll else 'intent_closeup',duration,lo,hi,fov,
            followEntity=k,localOffset=offset,lookAtEntity=k,smoothTauSec=.095,rollDeg=roll)
    def fly(name,duration,lo,hi,p,q,target,fov,roll=0):
        focus={'lookAtEntity':target} if isinstance(target,str) else {'lookAt':target}
        add(name,'lineup_flyby',duration,lo,hi,fov,'quiet_build',dollyStart=p,dollyEnd=q,
            rollDeg=roll,smoothTauSec=.075,**focus)
    opening=w(-35,35,-42)
    # Prime the actual game frustum before the first visible frame.
    fly('preroll',1.5,0,30,opening,opening,w(2,1,1),64,-1.4)
    fly('ridge',4,30,102,opening,w(-16,8,-19),w(2,1,1),64,-1.4)
    fly('trench',4.5,102,183,w(-18,3.9,-13),w(13,2.6,-11),w(2,1,-5),67,-2)
    track('stalker',s,3.6,183,247,[14,-5,29],64,2)
    fly('joints',3.0,247,307,[v+d for v,d in zip(at(s,247),[-15,-2,20])],
        [v+d for v,d in zip(at(s,307),[5,-2,17])],s,55)
    track('claw',s,3.4,307,375,[-23,6,-15],65,-3.5)
    split=len(cams)
    end=a-40
    mid=375+round((end-375)*.52)
    track('fortress',g,3.6,375,mid,[23,8,24],59,-2)
    fly('rush',2.1,mid,end-22,w(-36,6,-17),w(-41,3,14),g,72,-4)
    add('crossing','cpa_whip_pass',1.3,end-22,end,68,anchor=w(-39,3,13),lookAtEntity=g,smoothTauSec=.09)
    track('breech',g,2.5,end,a,[20,5,-12],54)
    add('tracer','projectile_bridge',1.5,a,a+24,68,followEntity=arrow['projectileId'],
        lookAtEntity=arrow['projectileId'],lookAt=arrow['pos'],localOffset=[.68,.42,-1.95],smoothTauSec=.045)
    fly('strike',.5,a+24,a+34,w(-4,4,8),w(2,3,11),w(14,2,22),63)
    fly('opposition',2,a+34,a+74,w(-12,16,4),w(-15,11,21),w(-52,4,18),73)
    track('gun',s,2.5,a+74,a+124,[-13.25,.55,1.42],34)
    add('front','aftermath_pullback',3.3,a+124,a+190,66,'impact_hold',
        dollyStart=w(-13,30,-42),dollyEnd=w(-10,63,-75),lookAt=w(-10,4,13),smoothTauSec=.12)
    cuts[-1]['fadeOutSec']=.8
    def save(name,p):
        validate(p,take)
        (root/name).write_text(json.dumps(p,ensure_ascii=False,indent=2),'utf8')
    doc=dict(schemaVersion=2,takeId=take['takeId'],output=out)
    for i,sl in enumerate((slice(0,split),slice(split,None)),1):
        save('batch%d.json'%i,dict(doc,cameras=cams[sl],timeline=cuts[sl]))
    save('director_plan.json',dict(doc,cameras=cams[1:],timeline=cuts[1:],profile='promo38',targetDurationSec=37.8))
    flag=root/'go.tmp'
    flag.write_text(take['takeId'],'utf8')
    flag.replace(root/'go.txt')
    return doc

if __name__=='__main__':shotlist(Path(sys.argv[1]))
