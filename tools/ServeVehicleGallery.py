"""Loopback-only viewer for three vehicle galleries; no directory listing or repo access."""
from pathlib import Path
from http.server import BaseHTTPRequestHandler,ThreadingHTTPServer
from urllib.parse import unquote,urlsplit
import argparse,json,mimetypes,os

ROOT=Path(__file__).resolve().parents[1]
DOCS=ROOT/'docs'
GALLERIES={'eitan-r4','eitan-drive','eitan-r8'}
REPORTS={'EITAN_R4.md','EITAN_DRIVE.md','EITAN_WORKSTATION_R8.md'}
p=argparse.ArgumentParser()
p.add_argument('--state',type=Path,required=True)
p.add_argument('--port',type=int,default=0)
a=p.parse_args()

class Handler(BaseHTTPRequestHandler):
    def do_GET(self):self.serve(False)
    def do_HEAD(self):self.serve(True)
    def serve(self,head):
        route=unquote(urlsplit(self.path).path)
        if route=='/':
            self.send_response(302);self.send_header('Location','/eitan-r8/gallery.html');self.end_headers();return
        if route=='/__gallery_health':
            data=json.dumps({'application':'erezcraft-vehicle-gallery','pid':os.getpid(),'galleries':sorted(GALLERIES)}).encode()
            self.send_response(200);self.send_header('Content-Type','application/json');self.send_header('Content-Length',str(len(data)));self.end_headers()
            if not head:self.wfile.write(data)
            return
        parts=route.strip('/').split('/')
        file=None;allowed_parent=None
        if len(parts)==2 and parts[0] in GALLERIES and parts[1] not in {'.','..'} and not any(c in parts[1] for c in ('\\',':')):
            if parts[1]=='gallery.html' or Path(parts[1]).suffix.lower() in {'.png','.jpg','.jpeg'}:
                allowed_parent=DOCS/'verification'/parts[0];file=allowed_parent/parts[1]
        elif len(parts)==1 and parts[0] in REPORTS:allowed_parent=DOCS;file=DOCS/parts[0]
        if file is None or not file.is_file():self.send_error(404);return
        # Resolved path must stay within the explicitly selected gallery/report.
        resolved=file.resolve()
        if allowed_parent.resolve()!=resolved.parent:self.send_error(404);return
        data=resolved.read_bytes()
        kind='text/plain; charset=utf-8' if file.suffix=='.md' else (mimetypes.guess_type(file.name)[0] or 'application/octet-stream')
        self.send_response(200);self.send_header('Content-Type',kind);self.send_header('Content-Length',str(len(data)))
        self.send_header('Cache-Control','no-cache');self.send_header('X-Content-Type-Options','nosniff');self.end_headers()
        if not head:
            try:self.wfile.write(data)
            except (BrokenPipeError,ConnectionResetError):pass

server=ThreadingHTTPServer(('127.0.0.1',a.port),Handler)
a.state.parent.mkdir(parents=True,exist_ok=True)
a.state.write_text(json.dumps({'pid':os.getpid(),'port':server.server_port,'url':f'http://127.0.0.1:{server.server_port}/eitan-r8/gallery.html'},indent=2)+'\n',encoding='utf-8')
print(f'VEHICLE_GALLERY_READY http://127.0.0.1:{server.server_port}/eitan-r8/gallery.html',flush=True)
server.serve_forever()
