from pathlib import Path
import hashlib,json,struct,zlib
ROOT=Path(__file__).resolve().parents[1];AS=ROOT/'src/main/resources/assets/interstice';p=AS/'provenance'
sha=lambda f:hashlib.sha256(f.read_bytes()).hexdigest()
r=json.loads((p/'eitan-materials-r10.json').read_text());old=json.loads((p/'eitan-materials-r9.json').read_text())
for item in r['outputs']:
 f=AS/'textures/block/eitan'/(item['material']+'.png');assert sha(f)==item['sha256'],f
# The already accepted original camouflage stays byte-identical.
camo=next(i for i in old['outputs'] if i['material']=='exterior_camo');assert sha(AS/'textures/block/eitan/exterior_camo.png')==camo['output_sha256']
vehicle=json.loads((ROOT/'src/main/resources/data/interstice/eitan/vehicle.json').read_text());revision=vehicle['revision'];assert revision in ['E01-R10','E01-R11','E01-R12','E01-R13','E01-R14']
assert len(vehicle['suspension_links'])==16 and len(vehicle['monitors'])==8
assert sum(m.get('video_sector',-1)>=0 for m in vehicle['monitors'])==7
ramp=[c for c in vehicle['cells'] if c['ramp_light']];assert ramp and all(c['light']==15 for c in ramp)
manifest=dict(passed=True,revision=revision,geometry_sha256=vehicle['geometry_sha256'],assembly_sha256=vehicle['assembly_sha256'],textures=r['outputs'],exterior_sha256=camo['output_sha256'],exterior_unchanged=True,shared_camera_displays=7,instruments=1,ramp_light_cells=[c['pos'] for c in ramp],scope='Imported asset contracts; actual display pixels and world light require native checks.')
(ROOT/f'docs/verification/EITAN_{revision.split("-")[-1]}_ASSETS.json').write_text(json.dumps(manifest,indent=2)+'\n');print('EITAN_ASSETS_PASS',revision)
