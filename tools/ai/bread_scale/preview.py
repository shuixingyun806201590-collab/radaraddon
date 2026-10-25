"""Export a same-camera before/after viewer using repository textures (not a game screenshot)."""
import json, shutil
from inventory import ROOT, A, OUT, bundle

def main():
    report=json.loads((ROOT/'docs/ai/reference/bread-mounted-scale.json').read_text(encoding='utf8'))
    entries=[]; children={}
    for folder in ('item','block'):
        for p in (A/'models'/folder).glob('*.json'):
            m=json.loads(p.read_text(encoding='utf-8-sig'))
            children.setdefault(m.get('parent'),[]).append(folder+'/'+p.stem)
    for change in report['models']:
        key=change['path'].split('/models/')[1][:-5]
        # Use a real child to preserve its texture and display inheritance.
        candidates=children.get('radaraddon:'+key,[])
        assert candidates,key
        s=bundle(candidates[0]);s['id']=key
        s['profiles']=[next(p for p in report['profiles'] if p['id']==d['profile']) for d in change['parts']]
        entries.append(s)
    (OUT/'comparison.json').write_text(json.dumps(entries,ensure_ascii=False),encoding='utf8')
    shutil.copyfile(ROOT/'tools/ai/bread_scale/preview.html',OUT/'comparison.html')
    (OUT/'vendor').mkdir(exist_ok=True)
    shutil.copyfile(ROOT/'art/s25o/viewer/three.module.js',OUT/'vendor/three.module.js')
    print(f'Exported {len(entries)} before/after pairs to {OUT}')

if __name__=='__main__':main()
