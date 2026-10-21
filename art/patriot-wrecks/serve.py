from http.server import ThreadingHTTPServer, SimpleHTTPRequestHandler
from pathlib import Path
import os, webbrowser, urllib.request
root=Path(__file__).resolve().parent
os.chdir(root)
files={'three.module.js':'build/three.module.js','GLTFLoader.js':'examples/jsm/loaders/GLTFLoader.js','OrbitControls.js':'examples/jsm/controls/OrbitControls.js','BufferGeometryUtils.js':'examples/jsm/utils/BufferGeometryUtils.js'}
(root/'viewer').mkdir(exist_ok=True)
for name,remote in files.items():
 p=root/'viewer'/name
 if not p.exists():
  data=urllib.request.urlopen('https://cdn.jsdelivr.net/npm/three@0.170.0/'+remote).read()
  if name=='GLTFLoader.js': data=data.replace(b'../utils/BufferGeometryUtils.js',b'./BufferGeometryUtils.js')
  p.write_bytes(data)
print('Open http://localhost:8788/preview.html — Ctrl+C to stop')
webbrowser.open('http://localhost:8788/preview.html')
ThreadingHTTPServer(('127.0.0.1',8788),SimpleHTTPRequestHandler).serve_forever()
