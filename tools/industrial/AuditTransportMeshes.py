"""Offline draw-submission inventory; this is deliberately not an FPS benchmark."""
from pathlib import Path
import json,hashlib,zipfile
ROOT=Path(__file__).resolve().parents[2];STAGE=ROOT/'.verification/industrial-bootstrap-r1'
base=ROOT/'.verification/vehicle-contacts-r1/interstice-0.7.0-preview.149-vehicle-contacts-1fa3ac98f4.jar'
report={'scope':'Exact shipped mesh inventory and renderer path; no FPS/GPU measurements','production_changed':False,'vehicles':[]}
with zipfile.ZipFile(base) as z:
 for name in ['hummer','rd01']:
  source=json.loads(z.read(f'data/interstice/{name}/vehicle.json'));bones=[]
  for bone in source['bones']:
   if name=='hummer' and bone['name']=='SOFT_TOP_INSTALLED':continue
   namespace,path=bone['model'].split(':');model=json.loads(z.read(f'assets/{namespace}/models/{path}_0.json'))
   counts={}
   for quad in model.get('quads',[]):counts[quad['material']]=counts.get(quad['material'],0)+1
   bones.append(dict(name=bone['name'],quads=sum(counts.values()),materials=counts))
  renderer=z.read(f'pro/erez/interstice/client/{"Hummer" if name=="hummer" else "Rd01"}Renderer.class')
  report['vehicles'].append(dict(type=name,animated_bones=len(bones),animated_quads=sum(b['quads'] for b in bones),submitted_vertices_per_visible_frame=sum(b['quads'] for b in bones)*4,largest_bones=sorted(bones,key=lambda b:b['quads'],reverse=True)[:6],cpu_quad_submission=b'putBulkData' in renderer,source_geometry_sha256=source.get('geometry_sha256'),renderer_class_sha256=hashlib.sha256(renderer).hexdigest()))
(STAGE/'transport-mesh-audit.json').write_text(json.dumps(report,indent=2)+'\n',encoding='utf8');print(json.dumps(report))
