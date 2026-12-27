"""Rehearse the V5 rejection gates with the original V4 long shot and short take."""
from pathlib import Path
import json
from audit_take import read
import air_v5
import front_v5
from release import require

def reject(fn,reason):
    try:fn()
    except ValueError as exc:
        require(reason in str(exc),str(exc))
        return
    raise AssertionError(reason)

def run(game):
    rows=read(game/'field.tsv')
    path,=(game/'config/radaraddon/director/takes').glob('*_v3.json')
    take=json.loads(path.read_text(encoding='utf8'))
    original=[e.copy() for e in take['events']]
    join,broken,points=front_v5.trajectory(rows,take,'7','6')
    uid=join['uuid']
    require(len(points)==16 and broken['t']==217,'unexpected reference')
    start,stop,actor=front_v5.restore(take,join,broken,points)
    require(all(front_v5.at(take,i,actor)==points[i-start] for i in range(start,stop+1)),'server point mismatch')
    require(take['events']==original,'recorded event changes')
    from muzzle_v5 import verify
    proof=verify(take,'7',start,points)
    require(proof['axisGap']<.1 and proof['angleDeg']<2,'recorded muzzle geometry')
    bad=[points[0][:],*points[1:]]
    bad[0][1]+=3
    reject(lambda:verify(take,'7',start,bad),'unmatched muzzle')
    print('PASS tick-aligned barrel',proof['axisGap'],'blocks',proof['angleDeg'],'degrees, rejected displaced muzzle')
    print('PASS V4 server track, 16 observed coordinates including impact, original events preserved')
    for kind in ('CBC_FLY','CBC_RAW','CBC_JOIN'):
        incomplete=[r for r in rows if not (r[2]==kind and uid in r[3] and
                    (kind!='CBC_FLY' or 'tick=209568 ' in r[3]))]
        reject(lambda:front_v5.trajectory(incomplete,take,'7','6'),'No continuous')
        print('PASS rejected missing',kind)
    reject(lambda:front_v5.duel(take,rows,{'hulls':{'6':True,'7':True}},'6'),'not a 400 m')
    reject(lambda:front_v5.claw(take,rows,{},'6'),'no held infantry')
    print('PASS rejected short duel and unproven infantry attack')
    shots=air_v5.cameras()[-1]
    start,stop,_=next(x for x in shots if x[2]['camId']=='strike')
    require(start<=642 and stop>=674+40,'bomb timing')
    print('PASS continuous shot includes the six original impact times and aftermath')
    from cut_v5 import flash_coverage, BASE
    root=BASE/'run-promov3x/game/config/radaraddon/director'
    folder,seg=next(((p.parent/s['frames']).parent,s)
        for p in root.glob('exports/*/pass_*.json')
        for s in json.loads(p.read_text(encoding='utf8'))['segments'] if s['camId']=='strike')
    reject(lambda:flash_coverage(folder,seg,0,seg['frameCount']),'28 → 29')
    print('PASS rejected original abrupt disappearance in V4 air strike at 28 -> 29')

if __name__=='__main__':
    run(Path(__file__).resolve().parents[3]/'build/promo38-v3/run-promov3t/game')
