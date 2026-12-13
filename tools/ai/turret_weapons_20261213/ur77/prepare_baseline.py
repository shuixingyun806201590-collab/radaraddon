#!/usr/bin/env python3
"""Verify the three immutable old UR77 sources, optionally retrieving them with git show from a real clone."""
from pathlib import Path
import argparse,hashlib,json,subprocess
HERE=Path(__file__).resolve().parent
REF='863789e6b86a354ce432184222c224ae12f94d29'
p=argparse.ArgumentParser();p.add_argument('--output',type=Path,required=True);p.add_argument('--git-root',type=Path);a=p.parse_args()
records=json.loads((HERE/'baseline-reference.json').read_text())
for r in records:
 data=subprocess.check_output(['git','-C',str(a.git_root),'show',REF+':'+r['path']]) if a.git_root else r['content'].encode()
 blob=hashlib.sha1(('blob '+str(len(data))+'\0').encode()+data).hexdigest()
 if blob!=r['sha']:raise SystemExit('Immutable Git blob mismatch: '+r['path'])
 r['content']=data.decode();print(blob,r['path'])
a.output.parent.mkdir(parents=True,exist_ok=True);a.output.write_text(json.dumps(records,ensure_ascii=False,indent=2)+'\n')
