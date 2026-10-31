from pathlib import Path
import subprocess,json,re,collections,hashlib,sys
root=Path('/workspace/campaign-node-villages');base=Path('/workspace/campaign-battery-baseline');out=Path('/workspace/campaign-battery-validation')
cp=Path('/workspace/fab-umpk-build/full-classpath.txt').read_text();jdk='/workspace/java-tools/jdk-17.0.21+9/bin/javac'
changed=subprocess.check_output(['git','diff','--name-only','8c7e9488'],cwd=root,text=True).splitlines()+subprocess.check_output(['git','ls-files','--others','--exclude-standard','src/main/java'],cwd=root,text=True).splitlines();changed=sorted(set(p for p in changed if p.startswith('src/main/java/') and p.endswith('.java')))
report={'sources':changed,'source_hashes':{p:hashlib.sha256((root/p).read_bytes()).hexdigest() for p in changed}}
pairs=[('baseline',base)] if '--baseline-only' in sys.argv else [('baseline',base),('candidate',root)]
for label,tree in pairs:
 dest=out/(label+'-classes');dest.mkdir(exist_ok=True);files=[str(tree/p) for p in changed if (tree/p).exists()]
 signature=hashlib.sha256((cp+'\n'+'\n'.join(files)).encode()).hexdigest()
 cache=out/'baseline-cache.json'
 if label=='baseline' and cache.exists():
  cached=json.loads(cache.read_text())
  if cached['signature']==signature:
   report[label]=cached['result'];print(label,'cached',report[label]['errors'],flush=True);continue
 r=subprocess.run([jdk,'--release','17','-encoding','UTF-8','-proc:none','-implicit:none','-Xmaxerrs','10000','-cp',cp,'-sourcepath',str(tree/'src/main/java'),'-d',str(dest),*files],capture_output=True,text=True,timeout=240)
 (out/(label+'-compile.log')).write_text(r.stdout+r.stderr)
 errors=re.findall(r'([^\n]+\.java):\d+: error: ([^\n]+)',r.stderr);groups=collections.Counter((str(Path(p).relative_to(tree)),m) for p,m in errors)
 report[label]={'exit':r.returncode,'errors':len(errors),'groups':[{'file':p,'message':m,'count':n} for (p,m),n in sorted(groups.items())]};print(label,r.returncode,len(errors),flush=True)
 if label=='baseline':cache.write_text(json.dumps({'signature':signature,'result':report[label]}))
if '--baseline-only' in sys.argv:sys.exit(0)
old={(e['file'],e['message']):e['count'] for e in report['baseline']['groups']};report['added']=[e for e in report['candidate']['groups'] if e['count']>old.get((e['file'],e['message']),0)]
assert all(hashlib.sha256((root/p).read_bytes()).hexdigest()==h for p,h in report['source_hashes'].items()),'source changed during compile'
(out/'compile.json').write_text(json.dumps(report,ensure_ascii=False,indent=2));print('added',report['added'],flush=True)
