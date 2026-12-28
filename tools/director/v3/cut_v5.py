"""Build the V5 edit only from released passes with action in the selected frames."""
import argparse
import json
import re
import shutil
import numpy as np
from PIL import Image
from pathlib import Path
from cut_v4 import BASE, validate, coverage
from release import require, write, fingerprint
import mix_v4
from front_v5 import line, duel, claw
from audit_take import read, gate
from reproject import PACKETS, TAKE, FIELD

# All INs are zero-based decoded frames, taken from the provided stereo master.
# No inserts from the old tank armour test. Only jump and native S50 burst are reused.
GRID = [
    (0, 'air', 'approach', 14, 70), (101, 'air', 'trench', 0, 164),
    (265, 'air', 'squad', 5, 55), (324, 'air', 'shoulder', 20, 42),
    (362, 's', 'burst', 0, 27), (400, 'w', 'ascent', 4, 63),
    (455, 'air', 'strafe', 0, 41), (490, 'air', 'bomb', 0, 50),
    (525, 'air', 'strike', 18, 118), (592, 'air', 'tubes', 26, 27),
    (611, 'air', 'bridge', 0, 6), (628, 'air', 'impactSide', 0, 136),
    (725, 'duel', 'front', 12, 8), (741, 'duel', 'sight', 27, 17),
    (757, 'duel', 'breech', 0, 29),
    (792, 'duel', 'round', 0, None), (861, 'duel', 'fracture', 0, None),
    (897, 'claw', 'grab', None, None), (963, 'air', 'pair', 6, 39),
    (997, 'w', 'plunge', 57, 40), (1031, 'air', 'pull', 0, 111),
]
END = 1134
BOMBS = [642,647,655,658,669,674]
# Width, initial top, initial left, final top, final left, first and last pan frames.
# Keep the older infantry pass on its own lane, with the two-shots reserved
# for the long-range take. No compositing or retouching.
FRAMING = {
    'approach': [960,520,202,216,202,57,98],
    'trench': [1248,192,0,192,672,45,106],
    'squad': [864,310,0,310,0,0,1],
}


def flash_coverage(folder,seg,first,count,ticks=BOMBS):
    """Audit decoded PNGs, without touching the images or the native particle system.
    A colour count alone cannot certify a blast. Reject the specific V4 dropout,
    then require the original packet receipts and visual review separately.
    """
    births=[round((t-seg['startTick'])*1.5) for t in ticks]
    require(first<=births[0] and births[-1]+10<first+count,'truncated bomb coverage')
    pixels=[]
    start=births[0]
    for i in range(start,first+count):
        with Image.open(folder/f'{i:06d}.png') as frame:
            r,g,b=np.asarray(frame.convert('RGB').resize((480,270)),dtype=np.int16).transpose(2,0,1)
        n=int(((r>168)&(r-g>20)&(g-b>17)).sum())
        if pixels and pixels[-1]>=1200:
            require(n>=min(64,pixels[-1]*.035),f'blast vanished at source frames {i-1} → {i}')
        pixels.append(n)
    for t,i in zip(ticks,births):
        require(sum(p>=64 for p in pixels[i-start:i-start+8])>=3,f'no sustained burst at tick {t}')
    return dict(firstFrame=start,orangePixels480x270=pixels,ticks=ticks)


def check_grid():
    grid = mix_v4.beat_grid.build(BASE/'bgm.wav')
    rows = [dict(frames=b-a[0]) for a,b in zip(GRID, [g[0] for g in GRID[1:]]+[END])]
    times = mix_v4.schedule(rows, grid)
    for (start,_,cam,_,count),t in zip(GRID,times):
        require(start == t['start'], 'beat drift')
        if count is not None:
            require((1/3 if cam=='bridge' else .5)<=count/t['frames']<=2, 'rate '+cam)
    print('Measured master',len(times),'cuts',END,'frames, max error ms',max(abs(t['errorMs']) for t in times))
    return times


def source(mode, label, sha):
    require(re.fullmatch('v3[a-z][a-z0-9]{0,14}',label),'invalid session')
    game = BASE/('run-promo'+label)/'game'
    root = game/'config/radaraddon/director'
    release = (root/'approved.txt').read_text(encoding='utf8').splitlines()
    require(re.fullmatch('take_[a-zA-Z0-9_]+',release[1]),'bad take')
    folder = root/'exports'/release[1]
    segments = mix_v4.segments(folder)
    shots = {s['camId']:(f,s) for f,s in segments.items()}
    require(len(shots)==len(segments),'duplicate camera')
    if mode in ('w','s'):
        return validate(mode),shots
    require(not (root/'rejected.txt').exists(),'rejected production')
    checks = (game/'checks.txt').read_text(encoding='utf8')
    require('PASS promo' in checks and ' FAIL ' not in checks,'incomplete export')
    playback=fingerprint(game/'mods/early-warning-0.1.7.0.jar')
    if mode=='air':
        require(playback==sha,'wrong installed version')
        proof = gate(game,sha,read_only=True)
        require(proof['ok'] and proof['sha256']==TAKE and proof['notesSha256']==FIELD
                and fingerprint(game/'original.bin')==PACKETS,'unverified archive')
        counts = [tuple(map(int,row)) for row in re.findall(
            r'original packet deliveries=(\d+).*?spectacle deliveries=(\d+) warium deliveries=(\d+)',checks)]
        require(counts==[(14,0,0),(2458,4,4),(11618,10,10)],'missing original FX '+str(counts))
        require(any(int(v)>0 for v in re.findall(r'peakAlive=(\d+)',checks)),'no native smoke')
        return proof,shots
    proof = mix_v4.read(root/'audit.json')
    require(playback==proof.get('playbackJar',sha) and 'PRECHECK PASS' in checks,'unverified replay')
    signed = json.loads((root/'gate.txt').read_text(encoding='utf8').splitlines()[0])
    require({k:v for k,v in proof.items() if k!='flight'}==signed,'proof disagrees with gate')
    require(proof['ok'] and proof['mode']==mode and proof['jar']==sha and
            proof['sha256']==fingerprint(root/'takes'/proof['take'])
            and proof['notesSha256']==fingerprint(game/'field.tsv'),'source changed')
    take = mix_v4.read(root/'takes'/proof['take'])
    rows = read(game/'field.tsv')
    require(proof['trench']==line(rows),'trench proof mismatch')
    result = {'hulls':proof['hulls']}
    if mode=='duel':
        duel(take,rows,result,proof['ship'])
        require(result['flight']==proof['flight'],'wrong AP track')
        times = [float(v) for v in re.findall(r'CBC_MODEL proj_'+result['shot']['uuid']+r' source=([\d.]+)',checks)]
        require(len(times)>3 and min(times)<=result['fireTick']+3 and max(times)>=result['hitTick']-4,
                'no CBC model coverage')
    else:
        claw(take,rows,result,proof['ship'])
    require(proof['projectionSha256']==release[2]==fingerprint(root/'takes'/(release[1]+'.json')),'projection hash')
    take['takeId']=release[1]
    require(take==mix_v4.read(root/'takes'/(release[1]+'.json')),'trajectory differs from witnesses')
    require(all(result[k]==proof[k] for k in result),'action evidence changed')
    return proof,shots


def build(labels,sha,out,reverse):
    times=check_grid()
    require(len(set(labels.values()))==len(labels),'each action needs its own shoot')
    sources={mode:source(mode,label,sha) for mode,label in labels.items()}
    cuts=[]
    stills={34,143,250,300,333,380,412,443,469,512,573,585,600,609,622,629,650,673,713,
            728,746,767,787,791,793,815,850,860,862,865,878,902,945,968,1003,1080}
    other={'breech':'barrels','round':'flightSide','fracture':'impact','grab':'claw'}
    for (start,mode,cam,first,count),time in zip(GRID,times):
        proof,shots=sources[mode]
        use=other.get(cam,cam) if mode in reverse else cam
        folder,seg=shots[use]
        n=seg['frameCount']
        if cam=='grab':
            grip=int(1.5*(proof['hold']-seg['startTick']))
            slam=int(1.5*(proof['impactTick']-seg['startTick']))
            count=min(2*time['frames'],n,max(time['frames'],slam-grip+20))
            first=max(0,min(n-count,grip-max(8,(count-(slam-grip))//2)))
            require(first<=grip<slam<first+count-3,'cropped infantry slam')
        if count is None:count=n-first
        if cam=='breech' and use=='barrels':
            # Both angles must have the same original firing window.
            require(n>=count,'short reverse firing shot')
            first=n-count
        require(0<=first<first+count<=n,'trim '+cam)
        row=dict(dir=str(folder),first=first,count=count,frames=time['frames'],camId=use)
        if cam in FRAMING:row['framing']=FRAMING[cam]
        ticks=coverage(cam,proof,seg,first,count)
        if cam=='grab':ticks=[proof['hold'],proof['impactTick']]
        if cam=='breech':ticks=[proof['fireTick']]
        if cam=='fracture':ticks=[proof['hitTick']]
        if cam=='strike':
            ticks=BOMBS
            proof['blastReview']=flash_coverage(folder,seg,first,count)
        if cam=='round':ticks=[proof['fireTick']+2,proof['hitTick']-3]
        if cam=='bridge':ticks=[2601,2604]
        if ticks:
            row['eventTicks']=ticks
            for tick in ticks:
                offset=(tick-seg['startTick'])*1.5-first
                require(0<=offset<count,'action cropped '+cam)
                stills.add(start+min(row['frames']-1,round(offset*row['frames']/count)))
            if cam in ('strike','impactSide','breech','fracture','grab'):
                row['kickTick']=ticks[-1] if cam=='grab' else ticks[0]
        cuts.append(row)
    out.mkdir(parents=True,exist_ok=True)
    require(not any((out/name).exists() for name in ('director_plan.json','final_cut_38s_v5.mp4')),
            'choose a new output')
    shutil.copyfile(BASE/'beats.json',out/'beats.json')
    plan=dict(edition='v5',bgm=str(BASE/'bgm.wav'),beats=str(out/'beats.json'),cuts=cuts,
              screenshots=sorted(stills),shoots=labels,releaseSha256=sha)
    mix_v4.preflight(plan)
    write(out/'director_plan.json',plan)
    write(out/'evidence_v5.json',{mode:data[0] for mode,data in sources.items()})


if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('--grid-only',action='store_true')
    for key in ('air','duel','claw','sha','out'):p.add_argument('--'+key)
    p.add_argument('--reverse',nargs='*',choices=['duel','claw'],default=[])
    a=p.parse_args()
    if a.grid_only:check_grid()
    else:
        require(all([a.air,a.duel,a.claw,a.sha,a.out]),'missing production references')
        build(dict(s='v3s',w='v3w',air=a.air,duel=a.duel,claw=a.claw),a.sha.lower(),Path(a.out).resolve(),a.reverse)
