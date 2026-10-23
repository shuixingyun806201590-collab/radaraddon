from http.server import ThreadingHTTPServer,SimpleHTTPRequestHandler
from pathlib import Path
import os
os.chdir(Path(__file__).resolve().parent)
print('Open http://localhost:8791/preview.html',flush=True)
ThreadingHTTPServer(('127.0.0.1',8791),SimpleHTTPRequestHandler).serve_forever()
