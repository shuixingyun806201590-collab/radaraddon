"""Assemble an already gated real capture. Original frames, in-game audio and the supplied BGM only."""
import argparse,json,subprocess,sys
from pathlib import Path
from release import prepare,require
from shoot_v3 import BASE,HERE,fingerprint

def finish(label,destination):
    game=BASE/('run-promo'+label)/'game'
    require(game.resolve().parent.parent==BASE and (game/'play-v3m').is_file(),'require an isolated v3m projection')
    checks=(game/'checks.txt').read_text(encoding='utf8').splitlines()
    require(checks[-1].endswith('PASS promo') and all(' FAIL ' not in row for row in checks),'incomplete projection')
    require(any('projection terrain resident 225/225' in r for r in checks),'missing terrain')
    require(any('homeConnected=192 enemyConnected=192 gapMin=82' in r and 'gapMax=95' in r for r in checks),'bad survey')
    require(fingerprint(game/'original.bin')=='1da01870d91c9ce8c09a63df94e8df13803b98dc3540d8e3c5439d2cd65ffbe2','packet archive mismatch')
    prepare(game,edit=True)
    root=game/'config/radaraddon/director'
    dest=destination.resolve()
    subprocess.run([sys.executable,'-B',str(HERE/'mix_v3.py'),str(root/'edit.json'),str(dest)],check=True)
    report=json.loads((dest/'review_v3.json').read_text(encoding='utf8'))
    report['projection']=label
    report['artifacts']={}
    for name in ['director_plan.json','approved.txt','gate.txt','wing_evidence.json','batch1.json','batch2.json','edit.json','audit.json','march_evidence.json']:
        path=root/name
        if name=='march_evidence.json' and not path.exists():continue
        require(not (dest/name).exists(),'proof exists')
        (dest/name).write_bytes(path.read_bytes())
        report['artifacts'][name]=fingerprint(path)
    export=root/'exports'/json.loads((root/'director_plan.json').read_text())['takeId']
    for file in [game/'checks.txt', *sorted(export.glob('pass_*.json'))]:
        target=dest/('projection.txt' if file.name=='checks.txt' else file.name)
        require(not target.exists(),'manifest exists')
        target.write_bytes(file.read_bytes())
        report['artifacts'][target.name]=fingerprint(file)
    report['artifacts'][report['file']]=fingerprint(dest/report['file'])
    (dest/'review_v3.json').write_text(json.dumps(report,ensure_ascii=False,indent=2),encoding='utf8')

if __name__=='__main__':
    p=argparse.ArgumentParser()
    p.add_argument('label')
    p.add_argument('output',type=Path)
    args=p.parse_args()
    finish(args.label,args.output)
