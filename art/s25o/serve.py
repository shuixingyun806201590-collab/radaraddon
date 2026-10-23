from http.server import ThreadingHTTPServer, SimpleHTTPRequestHandler
from pathlib import Path
import os,webbrowser
P=Path(__file__).resolve().parent;os.chdir(P)
print('Open http://localhost:8789/preview.html',flush=True)
webbrowser.open('http://localhost:8789/preview.html')
ThreadingHTTPServer(('127.0.0.1',8789),SimpleHTTPRequestHandler).serve_forever()
