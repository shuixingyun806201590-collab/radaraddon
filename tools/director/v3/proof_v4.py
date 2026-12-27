"""Collect the original on-disk receipts for all used takes, without touching the masters."""
import json,sys,shutil,re,subprocess
from pathlib import Path
from release import require,write
from audit_take import fingerprint

def traces(game,dest):
    log=game.parent/'bootstrap.log'
    helper=Path(__file__).resolve().parents[2]/'ai/workspace.py'
    subprocess.run([sys.executable,str(helper),'log',str(log),'--groups','1','--frames','1'],
                   check=True,stdout=subprocess.DEVNULL)
    keep=re.compile(r'\[DirectorTrace\].* loaded=|\[DirectorLife\].*(tracks=|restored joint)|unavailable game effect|\[FilmV3\].*(native smoke|single assembly|particle source|projection only|exported |PASS promo)')
    with log.open(encoding='utf8',errors='replace') as stream,(dest/'render.txt').open('w',encoding='utf8') as out:
        for line,text in enumerate(stream,1):
            if keep.search(text):out.write(f'{line} {text}')

def evidence(out):
    review=json.loads((out/'review_v4.json').read_text(encoding='utf8'))
    require(fingerprint(out/review['file'])==review['sha256'],'changed master')
    seen={}
    for shot in review['cuts']:
        game=Path(shot['dir']).parents[6]
        root=game/'config/radaraddon/director'
        label=game.parent.name.removeprefix('run-promo')
        if label in seen:continue
        dest=out/'evidence'/label
        dest.mkdir(parents=True,exist_ok=True)
        proof=json.loads((root/'audit.json').read_text(encoding='utf8'))
        require(proof['ok'] and proof['notesSha256']==fingerprint(game/'field.tsv'),'changed observations')
        require(fingerprint(root/'takes'/proof['take'])==proof['sha256'],'changed original')
        checks=(game/'checks.txt').read_text(encoding='utf8')
        require('PASS promo' in checks and ' FAIL ' not in checks,'unfinished game')
        scripts=[root/name for name in ('audit.json','approved.txt','gate.txt','march_evidence.json','wing_evidence.json')]
        for f in [*scripts,*root.glob('batch*.json'),*(root/'exports'/shot['takeId']).glob('pass_*.json'),game/'checks.txt']:
            if f.is_file():shutil.copyfile(f,dest/f.name)
        if 'mode' in proof:
            shutil.copyfile(game/'field.tsv',dest/'field.tsv')
            shutil.copyfile(root/'takes'/proof['take'],dest/proof['take'])
        traces(game,dest)
        seen[label]=dict(source=str(game),take=proof['take'],sha256=proof['sha256'],fieldSha256=proof['notesSha256'],
                         mode=proof.get('mode','front'),evidence=str(dest.relative_to(out)))
    write(out/'sources.json',seen)
if __name__=='__main__':evidence(Path(sys.argv[1]).resolve())
