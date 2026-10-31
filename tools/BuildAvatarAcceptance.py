"""Bind the native acceptance to the exact production avatar artifacts."""
from pathlib import Path
import json,hashlib,zipfile
ROOT=Path(__file__).resolve().parents[1];STAGE=ROOT/'.verification/avatar-pk03-release';ART=Path('D:/repos/Blender/creations/28_kizya_skin')
read=lambda p:json.loads(Path(p).read_text(encoding='utf8'))
sha=lambda p:hashlib.sha256(Path(p).read_bytes()).hexdigest()
portrait=ROOT/'.verification/kizya-pk03-portrait-r3/studioKizya';p=read(portrait/'kizya-portrait.json')
assert p['passed'] and p['process_exit_code']==0 and p['cpm_packet_bytes']==22512 and p['model_elements']==139 and p['cpm_config_parallel_probe_calls']==8000 and p['distant_horizons_loaded']
for k in ['walking_checked','crouching_checked','realm_armor_clearance_checked','kotomyaf_vanilla_checked','per_slot_clearance_checked','elytra_backpacks_checked','swimming_checked','resource_reload_checked','unarmed_hand_checked']:assert p[k]
tcp=[]
for root,shaders in [('kizya-avatar-network-r3',False),('kizya-avatar-network-r4',True)]:
 profile=ROOT/'.verification'/root/'studioAvatarNetwork';c=read(profile/'avatar-network-client.json');s=read(profile.parent/'server-proof.json')['server']
 assert c['passed'] and c['process_exit_code']==0 and c['automatic_model_received_tcp'] and c['model_payload_bytes']==22512 and c['shaders']==shaders and c['dh_loaded'] and c['resource_reload_passed']
 assert s['passed'] and s['dedicated'] and s['actual_tcp_observer'] and s['automatic_uuid_assignment'] and not s['real_kizya_login']
 tcp.append(dict(root=root,client=c,server=s))
assert tcp[0]['server']['assignment_changed_on_boot'] and not tcp[1]['server']['assignment_changed_on_boot']
payload=ROOT/'src/avatarSupport/resources/avatars/kizya_PK03.cpmdata';assert payload.read_bytes()==(ART/'exports/Kizya_Pink_PK03.cpmdata').read_bytes()
helper=ROOT/'build/libs/erez-avatars-0.3.0.jar';cpm=Path('D:/repos/Blender/catalog/custom_player_models/CustomPlayerModels-1.21-0.6.27a.jar')
with zipfile.ZipFile(helper) as z:
 assert z.read('avatars/kizya_PK03.cpmdata')==payload.read_bytes()
 assert not any(n.startswith('pro/erez/interstice/') or 'avatarprobe' in n for n in z.namelist())
rows={f.name:sha(f) for f in [cpm,helper]};assert rows[cpm.name]=='b5d3a473998648eefdf646e10a48af95dac57add0df681ca4407e83c716d6c84'
skin=ART/'exports/Kizya_Pink_PK03_slim_64x64.png';assert sha(skin)==read(ART/'reports/PK03_VANILLA.json')['vanilla_sha256']
photos=[]
for f in sorted((portrait/'screenshots').glob('kizya-*.png')):photos.append(dict(file=f.relative_to(ROOT).as_posix(),sha256=sha(f),native_capture=True))
for t in tcp:
 for f in sorted((ROOT/'.verification'/t['root']/'studioAvatarNetwork/screenshots').glob('avatar-tcp-*.png')):photos.append(dict(file=f.relative_to(ROOT).as_posix(),sha256=sha(f),native_capture=True))
assert len(photos)==30
# The human/model visual review flag is deliberately separate from assertions.
review=read(STAGE/'visual-review.json');assert review['passed'] and review['model_sha256']==sha(payload) and review['skin_sha256']==sha(skin)
d=dict(passed=True,visual_gate_passed=True,revision='PK03',added_jars=rows,model_sha256=sha(payload),skin_sha256=sha(skin),model_packet_bytes=payload.stat().st_size,parts=139,portrait=p,tcp=tcp,cold_assignment_persistence=True,photos=photos,scope='Prepared native fixtures and real TCP observer of a canonical-UUID test actor. No real login as kizya, natural Survival or 10-player performance claim.',owner_profile_used=False,backups_created=False)
(STAGE/'native.json').write_text(json.dumps(d,indent=2)+'\n',encoding='utf8');print(json.dumps(dict(passed=True,parts=139,photos=len(photos),added_jars=rows)))
