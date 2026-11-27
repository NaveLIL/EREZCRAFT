"""Asset integrity gates independent of native acceptance and physics claims."""
from pathlib import Path
import json,math,hashlib,struct
from PIL import Image
ROOT=Path(__file__).resolve().parents[2];AS=ROOT/'src/main/resources/assets/interstice'
sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
source=Path('D:/repos/Blender/creations/34_hummer_h1')
data=json.loads((ROOT/'src/main/resources/data/interstice/hummer/vehicle.json').read_text())
assert sha(source/'assembly/EREZ_H01.blend')=='fe06e24ba5ed73fa23c97a1cbd8db4ccb607319496419bc19b03ac129dc6c28b'
assert len(data['seats'])==4 and len(data['mounts'])==4 and data['monitors']==[]
assert all(len(c['groups'])<=6 for c in data['cells'])
assert len(data['groups'])==6 and all(g['pose_max_matrix_error']<1e-5 for g in data['groups'])
assert data['groups'][4]['angle_deg']<0 and data['groups'][5]['angle_deg']>0
for c in data['cells']:
    for g in c['groups']:assert len(g['states'])==33
    for boxes in [c['boxes']]+[state for g in c['groups'] for state in g['states']]:
        for b in boxes:assert len(b)==6 and all(math.isfinite(n) and 0<=n<=1 for n in b) and all(b[k]<b[k+3] for k in range(3))
faces=0;degenerate=0;materials=set()
f32=lambda n:struct.unpack('f',struct.pack('f',n))[0]
for f in (AS/'models/block/hummer_vehicle').glob('*.json'):
    d=json.loads(f.read_text());assert d['loader']=='interstice:hummer_vehicle'
    for q in d['quads']:
        faces+=1;materials.add(q['material']);v=[[f32(x) for x in p] for p in q['vertices']]
        assert all(math.isfinite(n) for p in v for n in p)
        a=[v[1][i]-v[0][i] for i in range(3)];b=[v[2][i]-v[0][i] for i in range(3)];cross=[a[1]*b[2]-a[2]*b[1],a[2]*b[0]-a[0]*b[2],a[0]*b[1]-a[1]*b[0]]
        degenerate+=sum(x*x for x in cross)<1e-16
        assert all(0<=n<=1 and math.isfinite(n) for p in q['uv'] for n in p)
for m in materials:
    im=Image.open(AS/f'textures/block/hummer/{m}.png');assert im.size==(256,256)
for motion in data['kinematics']:
    assert len(motion['matrices'])==17 and all(len(m)==16 and all(math.isfinite(v) for v in m) for m in motion['matrices'])
report=dict(passed=True,source_unchanged=True,source_sha256=data['assembly_sha256'],materials=len(materials),cells=len(data['cells']),bones=len(data['bones']),kinematic_tracks=len(data['kinematics']),stored_faces_both_light_states=faces,float32_zero_area_fragments_skipped_by_loader=degenerate,display='Live telemetry, no camera capture',texture_origin='Original generated material atlas; Blender swatch bake; no wool',gameplay_acceptance=False)
(ROOT/'.verification/hummer-r1/asset-audit.json').write_text(json.dumps(report,indent=2)+'\n');print(json.dumps(report))
