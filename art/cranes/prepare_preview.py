"""Fetch the pinned preview renderer, then serve this art folder locally."""
from pathlib import Path
from urllib.request import urlretrieve
import argparse
import http.server
import functools

p=Path(__file__).resolve().parent
vendor=p/"preview/vendor"
vendor.mkdir(parents=True,exist_ok=True)
base="https://cdn.jsdelivr.net/npm/three@0.169.0/"
files={
    "three.module.js":"build/three.module.js",
    "GLTFLoader.js":"examples/jsm/loaders/GLTFLoader.js",
    "OrbitControls.js":"examples/jsm/controls/OrbitControls.js",
    "BufferGeometryUtils.js":"examples/jsm/utils/BufferGeometryUtils.js",
    "LICENSE.txt":"LICENSE",
}
for name,remote in files.items():
    target=vendor/name
    if not target.exists():
        urlretrieve(base+remote,target)
        if name=="GLTFLoader.js":
            target.write_text(target.read_text(encoding="utf8").replace("../utils/BufferGeometryUtils.js","./BufferGeometryUtils.js"),encoding="utf8")
parser=argparse.ArgumentParser()
parser.add_argument("--port",type=int,default=8783)
args=parser.parse_args()
print(f"Open http://127.0.0.1:{args.port}/preview/")
http.server.ThreadingHTTPServer(("127.0.0.1",args.port),
    functools.partial(http.server.SimpleHTTPRequestHandler,directory=str(p))).serve_forever()
