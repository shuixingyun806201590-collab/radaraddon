#!/usr/bin/env python3
"""Materialize exact immutable Git blob content in run_behavior.py's baseline-root layout."""
from pathlib import Path
import argparse,hashlib,json,subprocess
HERE=Path(__file__).resolve().parent
REF='863789e6b86a354ce432184222c224ae12f94d29'
p=argparse.ArgumentParser();p.add_argument('--output',type=Path,required=True);p.add_argument('--git-root',type=Path);args=p.parse_args()
for record in json.loads((HERE/'baseline-reference.json').read_text()):
 data=subprocess.check_output(['git','-C',str(args.git_root),'show',REF+':'+record['path']]) if args.git_root else record['content'].encode()
 blob=hashlib.sha1(('blob '+str(len(data))+'\0').encode()+data).hexdigest()
 if blob!=record['sha']:raise SystemExit('Immutable Git blob mismatch: '+record['path'])
 out=args.output/record['path'].removeprefix('src/main/java/com/yourname/radaraddon/');out.parent.mkdir(parents=True,exist_ok=True);out.write_bytes(data)
 print(blob,out)
