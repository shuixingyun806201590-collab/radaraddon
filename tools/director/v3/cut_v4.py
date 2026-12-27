"""Bind approved shots to the zero-based, measured beat grid. Never alter source frames."""
from pathlib import Path
import argparse,json,shutil
from release import require,write,fingerprint
from audit_take import read

BASE=Path(__file__).resolve().parents[3]/'build/promo38-v3'
def validate(scene):
    """Read the unaltered take again at final cut, including server-only callbacks."""
    game=BASE/('run-promov3'+scene)/'game'
    root=game/'config/radaraddon/director'
    evidence=json.loads((root/'audit.json').read_text(encoding='utf8'))
    file=root/'takes'/evidence['take']
    require(evidence['ok'] and evidence['sha256']==fingerprint(file) and
            evidence['notesSha256']==fingerprint(game/'field.tsv'),'source changed')
    require('PASS promo' in (game/'checks.txt').read_text(encoding='utf8'),'export incomplete')
    if scene in ('q','x','y','z'):
        require(evidence['sha256']=='5e9034ede55d563b4733574303c09e80314627fe05f1a0ffcb497b1f81ff2f53','unapproved front')
        return evidence
    rows=read(game/'field.tsv')
    events=json.loads(file.read_text(encoding='utf8'))['events']
    by_server={int(v.split()[1]):int(v.split()[0]) for _,_,k,v in rows if k=='CLOCK'}
    if scene=='vc':
        pierce=[(a,r) for a,r,k,v in rows if k=='S50_PIERCE' and 'ship=6 target=7' in v]
        tips=[(a,r) for a,r,k,v in rows if k=='STING_CONTACT' and v.startswith('6 7 ')]
        require(len(tips)==evidence['contacts'] and tips==pierce and tips,'no same-tick tail contact')
        evidence['contactFrames']=[by_server[int(v.split()[0].split('=')[1])] for _,_,k,v in rows
                                   if k=='S50_PIERCE' and 'ship=6 target=7' in v]
    if scene=='s':
        shells=[v.split() for _,_,k,v in rows if k=='CBC_JOIN' and 'launch=6 ' in v and 'target=7 ' in v]
        evidence['burstFrames']=[by_server[tick] for fields in shells if (tick:=int(fields[0].split('=')[1])) in by_server]
        require(evidence['autocannon']>0 and any(e['type']=='COOKOFF' and e['t']==evidence['cookoff']
                for e in events),'no S50 fire')
    if scene=='w':
        require(evidence['height']>4 and {'HIGH_LEAP','GLIDE_DESCENT','LAND_IMPACT'}<=evidence['phases'].keys(),'no jump')
    if scene=='t':
        uid=evidence['shot']['uuid']
        require(evidence['minRange']>=100 and evidence['shellToJoint']>=100 and
                any(e['type']=='PART_BREAK' and uid in e['detail'] and e['t']==evidence['hitTick'] for e in events) and
                any(e['type']=='PART_DETACH' and e['t']==evidence['hitTick'] for e in events),'no long range break')
    return evidence

def coverage(cam,proof,segment,first,count):
    # Check the selected interval, not just the presence of the action elsewhere in the take.
    if cam=='cannon':ticks=[proof['fireTick']]
    elif cam=='armor':ticks=[proof['hitTick']]
    elif cam=='ascent':ticks=[proof['phases']['HIGH_LEAP']]
    elif cam=='plunge':ticks=[proof['phases']['LAND_IMPACT']]
    elif cam=='burst':ticks=proof['burstFrames']
    elif cam=='sting':ticks=proof['contactFrames'][:1]
    elif cam in ('tubes','ignition','impactSide'):
        death,=proof['armor']['cookoffs']
        require(death['t']==death['turretT']==death['hullT'] and death['shot']==death['contact']['uuid'],
                'unpaired shell and turret')
        ticks=[death['fire'] if cam=='tubes' else death['t']]
    else:return []
    selected=[t for t in ticks if 2*first <= 3*(t-segment['startTick']) < 2*(first+count)]
    require(selected,f'{cam} misses its action')
    return selected

def edit(out):
    grid=json.loads((BASE/'beats.json').read_text(encoding='utf8'))
    marks={r["frame"] for r in grid["cuts"]+grid["secondary"]}|{0,1134}
    chosen=[]
    validated={}
    def add(start,scene,cam,first=0,count=None,kick=None):
        root=BASE/('run-promov3'+scene)/'game/config/radaraddon/director'
        plans=[(p.parent,s) for p in root.glob('exports/*/pass_*.json')
               for s in json.loads(p.read_text(encoding='utf8'))['segments'] if s['camId']==cam]
        (folder,s),=plans
        if scene not in validated:validated[scene]=validate(scene)
        if scene=='t':
            a,b=validated[scene]['eligible']
            require(a<=s['startTick']<s['endTick']<=b,'below 100m')
        require(start in marks and (not chosen or chosen[-1][0]<start),'off beat')
        duration=s['frameCount']-first if count is None else count
        source=dict(dir=str((folder/s['frames']).parent),camId=cam,first=first,count=duration)
        witnessed=coverage(cam,validated[scene],s,first,duration)
        if witnessed:source['eventTicks']=witnessed
        if kick is not None:source['kickTick']=kick
        chosen.append((start,source))
    add(0,'x','high')
    add(101,'x','trench')
    add(265,'z','squad',18,76)
    add(324,'x','shoulder',20,42)
    add(362,'t','tracks',0,39)
    add(400,'w','ascent',4,63)
    add(455,'x','strafe')
    add(490,'q','flight')
    add(525,'x','bomb',38,48)
    add(560,'x','strike',1,39,646)
    add(592,'t','standoff',29,42)
    add(628,'t','cannon',19,16,206)
    add(659,'t','armor',3,41,217)
    add(692,'s','burst',0,17)
    add(708,'vc','strikeWide',91,21)
    add(725,'vc','sting',20,26,207)
    add(757,'y','tubes',24,29,2601)
    add(792,'q','bridge')
    add(809,'z','impactSide',14,75,2606)
    add(897,'y','plume')
    add(963,'q','pair',12,33)
    add(997,'w','plunge',57,40)
    add(1031,'x','pull',0,116)
    for (i,s),j in zip(chosen,[i for i,_ in chosen[1:]]+[1134]):
        s['frames']=j-i
    out.mkdir(exist_ok=True,parents=True)
    shutil.copyfile(BASE/'beats.json',out/'beats.json')
    write(out/'director_plan.json',dict(bgm=str(BASE/'bgm.wav'),beats=str(out/'beats.json'),cuts=[s for _,s in chosen],
          screenshots=[32,135,243,301,331,366,408,425,455,492,532,568,581,600,628,645,649,652,655,661,670,674,
                       680,689,698,711,725,733,734,740,741,742,743,746,747,751,786,789,804,817,824,830,838,846,861,892,
                       906,924,947,970,1005,1045,1091]))
if __name__=='__main__':
    p=argparse.ArgumentParser()
    p.add_argument('out',type=Path)
    edit(p.parse_args().out.resolve())
