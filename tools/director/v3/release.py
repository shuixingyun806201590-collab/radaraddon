"""Verify on disk, release hashed take/plan references to the running private game, then bind manifests."""
import argparse,json,math
from pathlib import Path
from audit_take import gate,fingerprint

def require(cond,why):
    if not cond: raise ValueError(why)

def write(path,obj):
    path.write_text(json.dumps(obj,indent=2,ensure_ascii=False,allow_nan=False),encoding='utf8')

def prepare(game,edit=False):
    root=game/'config/radaraddon/director'
    replay=(game/'play-v3m').exists()
    require(' sealed ' in (game/('capture-checks.txt' if replay else 'checks.txt')).read_text(encoding='utf8'),'capture still open')
    proof=gate(game)
    require(proof['ok'],'native gate failed: no export')
    take=root/'takes'/proof['take']
    sha=proof['sha256']
    if replay:
        from wing_replay import supplement
        supplement(game)
        wing=json.loads((root/'wing_evidence.json').read_text(encoding='utf8'))
        take=root/'takes'/wing['take']
        require(wing['sourceSha256']==sha and wing['sha256']==fingerprint(take),'inconsistent flight')
        sha=wing['sha256']
        if (game/'column').exists():
            from march_replay import march
            column=march(game,wing)
            take=root/'takes'/column['take']
            sha=column['sha256']
    shots=json.loads((root/'director_plan.json').read_text(encoding='utf8'))
    require(shots['takeId']==take.stem,'wrong source')
    cuts=shots['timeline']
    cams={item['camId']:item for item in shots['cameras']}
    marks=set()
    duration=0
    groups={}
    for row in cuts:
        marks.add(duration)
        cid=row['camId']
        lens=cams[cid]
        require(cid not in groups.setdefault(row['pass'],{}),'duplicate cut')
        groups[row['pass']][cid]=row
        a,b=row['startTick'],row['endTick']
        require(0<=a<b<=proof['durationTicks'] and row['frames']>0,'shot time')
        if 'dollyStart' in lens:
            require(math.dist(lens['dollyStart'],lens['dollyEnd'])>1,'static camera')
        elif not lens.get('followEntity'):raise ValueError('missing follow')
        if duration==0:require(75<=lens['fov']<=80,'opening lens')
        if duration==615:require(42<=lens['fov']<=50,'long lens')
        if duration==765:require(.8<=math.ceil((b-a)*1.5)/row['frames']<=.85,'muzzle retiming')
        duration+=row['frames']
    require(duration==1134 and {255,450,615,765,900,960,1035}<=marks,'beat sheet')
    require(len(cuts)==len(cams)==len({s['camId'] for s in cuts}),'ambiguous lenses')
    require(1<=len(groups)<=12 and set(groups)==set(range(1,len(groups)+1)),'passes')
    signatures=['NATIVE_V3_PASS',take.stem,sha,proof['notesSha256'],fingerprint(root/'gate.txt')]
    segments={}
    for idx,group in sorted(groups.items()):
        timeline=[]
        total=prev=0
        for row in sorted(group.values(),key=lambda s:s['startTick']):
            a,b=row['startTick'],row['endTick']
            require(prev<=a,'overlapping shots on the same pass')
            prev=b
            speed=row.get('speed',1)
            total+=(b-a)/(20*speed)
            timeline.append(dict(camId=row['camId'],startTick=a,endTick=b,speed=speed))
        require(18-1e-8<=total<=32+1e-8,f'pass {idx} duration {total}')
        plan=dict(schemaVersion=2,takeId=take.stem,output=dict(width=1920,height=1080,fps=30,audio=True,subtitles=False),
                  cameras=[cams[k] for k in group],timeline=timeline)
        batch=root/f'batch{idx}.json'
        if not edit:write(batch,plan)
        require(json.loads(batch.read_text(encoding='utf8'))==plan,'plan changed')
        signatures.append(fingerprint(batch))
        if not edit:continue
        export=root/'exports'/take.stem
        result=json.loads((export/f'pass_{idx}.json').read_text(encoding='utf8'))
        require(result['complete'] and result['takeId']==take.stem and not result['missingModels'],'incomplete pass')
        for s in result['segments']:
            cid=s['camId']
            require(cid in group and all(s[k]==group[cid][k] for k in ('startTick','endTick')),'manifest disagreement')
            segments[cid]=dict(dir=str((export/s['frames']).parent),count=s['frameCount'],frames=group[cid]['frames'])
    approval=root/'approved.txt'
    if edit:
        require(approval.read_text(encoding='utf8').splitlines()==signatures,'changed evidence')
        write(root/'edit.json',dict(bgm=str(game.parents[1]/'bgm.wav'),cuts=[segments[t['camId']] for t in cuts],
                                screenshots=shots['screenshots']))
    else:
        require(not approval.exists() and not (game/'quit').exists(),'closed or already armed')
        scratch=root/'approval.tmp'
        scratch.write_text('\n'.join(signatures)+'\n',encoding='utf8')
        scratch.rename(approval)

if __name__=='__main__':
    p=argparse.ArgumentParser()
    p.add_argument('game',type=Path)
    p.add_argument('--edit',action='store_true')
    a=p.parse_args()
    prepare(a.game.resolve(),a.edit)
