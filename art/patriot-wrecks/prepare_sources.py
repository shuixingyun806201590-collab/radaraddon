"""Restore original project assets from this repository, never modify the originals."""
from pathlib import Path
import json,hashlib,shutil
P=Path(__file__).resolve().parent
def restore():
 manifest=json.loads((P/'source_manifest.json').read_text());root=P.parents[1]
 (P/'source').mkdir(exist_ok=True)
 for f in manifest['files']:
  target=P/'source'/f['name']
  if not target.exists():
   original=root/f['path']
   if not original.exists():raise FileNotFoundError('Download the complete asset ZIP or run inside radaraddon: '+f['path'])
   shutil.copyfile(original,target)
  data=target.read_bytes();actual=hashlib.sha1(b'blob '+str(len(data)).encode()+b'\0'+data).hexdigest()
  if actual!=f['sha']:raise ValueError('Source hash differs from the recorded baseline: '+f['name'])
 return len(manifest['files'])
if __name__=='__main__':print('Verified original assets:',restore())
