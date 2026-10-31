"""Bind the narrow client artifact to actual driver/monitor native acceptance."""
from pathlib import Path
import json,zipfile,hashlib
from VerifyVehicleCabinImage import check
ROOT=Path(__file__).resolve().parents[1];stage=ROOT/'.verification/vehicle-render-final'
info=json.loads((stage/'input.json').read_text(encoding='utf-8'));sha=lambda b:hashlib.sha256(b).hexdigest()
assert sha(Path(info['jar']).read_bytes())==info['jar_sha256']
with zipfile.ZipFile(info['jar']) as jar:
 classes={n:sha(jar.read(n)) for n in info['changed_entries'] if n.endswith('.class')}
 for n,h in classes.items():assert sha((ROOT/'build/classes/java/main'/n).read_bytes())==h
results={}
for mode,name,shaders in [('off','eitan-drive-network-render-off-r4',False),('on','eitan-drive-network-render-on-r2',True)]:
 root=ROOT/'.verification'/name;p=root/'result.json';data=json.loads(p.read_text(encoding='utf-8'))
 assert data['passed'] and all(data[k]['process_exit_code']==0 for k in ['client','server'])
 c=data['client'];r=c['render_probe'];image=check(root/'studioEitanNetwork/screenshots/eitan-network-driver.png');assert image['passed'],image
 assert c['dh_loaded'] and c['sable_udp_channel_active'] and c['complementary_enabled']==shaders and c['forward_distance_m']>12 and c['lights_roundtrip']
 assert r.get('visible_monitor_checks',r.get('visible_main_draws',0))>=10 and r['hidden_monitor_captures']==0 and r['resumed_driver_captures']>=3 and r['enlarged_panel_captures']>=3
 results[mode]=dict(path=str(p.relative_to(ROOT)),sha256=sha(p.read_bytes()),driver_distance_m=c['forward_distance_m'],peak_m_s=c['peak_m_s'],dh_loaded=True,sable_udp=True,complementary=shaders,render_probe=r,driver_image=image)
d={**info,'native':results,'visual_gate_passed':True,'changed_class_sha256':classes,'visible_camera_resolution':[1920,480],'maximum_visible_capture_fps':30,'textures_and_graphics_options_changed':False,'physics_and_gameplay_changed':False,'scope':'One real driver over TCP/UDP per run; controlled monitor visibility, not ten-player capacity.'}
(stage/'native.json').write_text(json.dumps(d,indent=2)+'\n',encoding='utf-8')
(ROOT/'docs/verification/VEHICLE_RENDER_ARTIFACT.json').write_text(json.dumps(d,indent=2)+'\n',encoding='utf-8')
print(json.dumps(dict(passed=True,jar_sha256=info['jar_sha256'],native=results)))
