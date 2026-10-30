"""Offline R11 import contracts; does not install or start Minecraft."""
from pathlib import Path
import argparse,hashlib,json,subprocess
ROOT=Path(__file__).resolve().parents[1]
p=argparse.ArgumentParser();p.add_argument('--baseline-commit',default='d64602b66169537b1ccee8673f0086ef8db6b4c3');args=p.parse_args()
def old(path):return subprocess.check_output(['git','show',args.baseline_commit+':'+path],cwd=ROOT)
path='src/main/resources/data/interstice/eitan/vehicle.json';before=json.loads(old(path));after=json.loads((ROOT/path).read_bytes());accept=json.loads((ROOT/'docs/verification/EITAN_CABIN_R11.json').read_text());assert accept['passed'] and not accept['native_accepted']
assert after['revision']=='E01-R11' and after['geometry_sha256']==accept['geometry_sha256'] and after['assembly_sha256']==accept['assembly_sha256']
assert [(x['id'],x['pos']) for x in before['cells']]==[(x['id'],x['pos']) for x in after['cells']]
assert before['mounts']==after['mounts']
assert [s['id'] for s in before['seats']]==[s['id'] for s in after['seats']]
assert [g['name'] for g in before['collision_groups']]==[g['name'] for g in after['collision_groups']]
assert [b['name'] for b in before['bones']]==[b['name'] for b in after['bones']]
camera='src/main/java/pro/erez/interstice/client/EitanCameras.java';assert old(camera)==(ROOT/camera).read_bytes(),'Camera renderer changed; reassess pass count'
video=lambda d:sum(m.get('video_sector',-1)>=0 for m in d['monitors']);assert video(before)==video(after)==7
report=dict(passed=True,revision=after['revision'],geometry_sha256=after['geometry_sha256'],assembly_sha256=after['assembly_sha256'],baseline_commit=args.baseline_commit,persistent_storage_ids_unchanged=True,cells=len(after['cells']),bones=len(after['bones']),physical_mounts=len(after['mounts']),seats=len(after['seats']),display_surfaces=len(after['monitors']),video_surfaces=video(after),previous_runtime_triangles=before['render_triangles_all_models'],runtime_triangles=after['render_triangles_all_models'],triangle_delta=after['render_triangles_all_models']-before['render_triangles_all_models'],new_camera_render_passes=0,camera_renderer_unchanged=True,native_performance_accepted=False,scope='Registry/resource comparison only; not in-world persistence or FPS acceptance.')
(ROOT/'docs/verification/EITAN_R11_IMPORT.json').write_text(json.dumps(report,indent=2)+'\n');print('EITAN_R11_IMPORT_PASS',json.dumps(report))
