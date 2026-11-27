"""Bind final release gates to immutable exact-artifact evidence."""
from pathlib import Path
import hashlib,json,zipfile
ROOT=Path(__file__).resolve().parents[2];S=ROOT/'.verification/renderbench-r1'
read=lambda p:json.loads(p.read_text(encoding='utf-8'))
sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
core=read(S/'final-candidate.json');assert sha(Path(core['jar']))==core['sha256']
def native(name,file='renderbench-validation.json'):
 p=ROOT/'.verification'/name;d=read(p/file);assert d['passed'],(name,d.get('error'));return dict(profile=name,report_sha256=sha(p/file),core_sha256=read(p/'industrial-fixture.json')['core']['sha256'],result=d)
warm=native('renderbench-native-final-r3','warm-renderbench-validation.json');cold=native('renderbench-native-final-r3');shader=native('renderbench-native-shader-r2');fleet=native('renderbench-native-mesh-fleet-r2')
assert warm['core_sha256']==cold['core_sha256']==core['sha256']
assert shader['core_sha256']==core['base_sha256'] and shader['result']['shader_vertex_parity']['passed'] and shader['result']['vertex_parity']['passed']
assert cold['result']['all_four_cold_state_checked'] and cold['result']['cold_reload_passed']
assert warm['result']['reload_hummer3_reload'] and warm['result']['reload_rd013_reload']
rows={r['stage']:r for r in warm['result']['samples']};comparisons=[]
for n in ['hummer3_batch','rd013_batch']:
 ref=rows['eitan3'];v=rows[n];assert v['frame_p50_ms']<=ref['frame_p50_ms'] and v['frame_p95_ms']<=ref['frame_p95_ms'];comparisons.append(dict(stage=n,shaders=False,p50_ms=v['frame_p50_ms'],p95_ms=v['frame_p95_ms'],eitan_p50_ms=ref['frame_p50_ms'],eitan_p95_ms=ref['frame_p95_ms']))
for n in ['hummer_driver','rd01_driver']:assert rows[n]['driven_metres']>40
sr={r['stage']:r for r in shader['result']['samples']}
for n in ['hummer3_shaders','rd013_shaders']:
 ref=sr['eitan3_shaders'];v=sr[n];assert v['frame_p50_ms']<=ref['frame_p50_ms'] and v['frame_p95_ms']<=ref['frame_p95_ms'];comparisons.append(dict(stage=n,shaders=True,p50_ms=v['frame_p50_ms'],p95_ms=v['frame_p95_ms'],eitan_p50_ms=ref['frame_p50_ms'],eitan_p95_ms=ref['frame_p95_ms']))
mesh=read(S/'mesh-check.json');patch=read(S/'patch-check.json');assert mesh['passed'] and patch['passed']
blender=[]
for project in ['34_hummer_h1','33_road_builder']:
 p=Path('D:/repos/Blender/creations')/project/'verification/runtime153/inspection.json';d=read(p);assert d['passed'] and not d['assembly_written'] and d['candidate_sha256']==core['base_sha256'];blender.append(dict(path=str(p),sha256=sha(p),result=d))
industrial=read(ROOT/'docs/verification/INDUSTRIAL_BOOTSTRAP.json');assert industrial['passed']
batch_desc=read(S/'optimized-candidate.json');mesh_desc=read(S/'mesh-candidate.json');shader_desc=read(S/'shader-candidate.json')
assert batch_desc['base_sha256']==industrial['candidate']['sha256'] and mesh_desc['base_sha256']==batch_desc['sha256'] and shader_desc['base_sha256']==mesh_desc['sha256']
for value in [batch_desc,mesh_desc,shader_desc]:assert sha(Path(value['jar']))==value['sha256']
published=ROOT/'.verification/vehicle-contacts-release/client/mods/interstice-0.7.0-preview.149-vehicle-contacts.jar'
assert sha(published)=='1fa3ac98f42845e0ad36077c93fc879cf48bfd65b1bc532a7255498832133d5a'
with zipfile.ZipFile(published) as old,zipfile.ZipFile(core['jar']) as final:
 changed_old=[n for n in old.namelist() if old.read(n)!=final.read(n)]
 allowed_classes={'pro/erez/interstice/gear/FieldJournal.class','pro/erez/interstice/client/HummerRenderer.class','pro/erez/interstice/client/Rd01Renderer.class'}
 assert {n for n in changed_old if n.endswith('.class')}==allowed_classes
 assert not any(n.endswith('.png') or n.startswith('data/') for n in changed_old)
 assert all(n in allowed_classes or n=='META-INF/neoforge.mods.toml' or n in ['assets/interstice/lang/en_us.json','assets/interstice/lang/ru_ru.json'] or n.startswith('assets/interstice/models/block/hummer_vehicle/bone') or n.startswith('assets/interstice/models/block/rd01_vehicle/bone') for n in changed_old)
line=[]
for state in ['warm','cold']:
 p=ROOT/f'.verification/industrial-line-r1/r4-{state}.json';d=read(p);assert d['report']['passed'] and d['core_sha256']==core['sha256'] and d['state']=='exited' and d['exit']==0
 if state=='cold':assert d['report']['cold_passed']
 line.append(dict(state=state,report_sha256=sha(p),result=d))
owner=Path(read(ROOT/'.verification/settings-audio-r1/owner-path.json')['instance'])/'options.txt';settings=read(ROOT/'.verification/renderbench-native-final-r3/inherited-settings.json');assert settings['owner_options_sha256']==sha(owner) and not settings['owner_options_written'] and settings['sound_keys_inherited']==11
# The only final154 change over the shader-measured153 is version and two guide texts.
with zipfile.ZipFile(core['jar']) as z,zipfile.ZipFile(read(S/'shader-candidate.json')['jar']) as b:
 changes=[n for n in b.namelist() if z.read(n)!=b.read(n)]
 assert set(changes)==set(core['changed_existing'])
report=dict(date='2026-11-02',passed=True,candidate=core,comparisons= comparisons,native_warm=warm,native_cold=cold,native_shaders=shader,native_mesh_fleet=fleet,mesh=mesh,patch=patch,blender=blender,industrial_baseline=industrial,connected_line=line,settings=settings,worlds_copied=False,backups_created=False,production_changed=False,limits=['Measured on RX6800XT/i7-10700 with three vehicles; not a universal FPS guarantee.','No ten-player production capacity or natural Survival acceptance.','I0 broad Eitan/Skat terrain and long-term capacity remain follow-up work.','Historical unused eitan_preview model-loader errors remain identical to core149; active Eitan vehicle renderer was loaded and measured.'])
dest=ROOT/'docs/verification/INDUSTRIAL_PERFORMANCE_RELEASE_ACCEPTANCE.json';dest.write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
(ROOT/'docs/verification/VEHICLE_RENDER_BATCH.json').write_text(json.dumps(dict(date=report['date'],passed=True,candidate=core,comparisons=comparisons,native_warm=warm,native_cold=cold,native_shaders=shader,mesh=mesh,patch=patch,blender=blender,settings=settings,production_changed=False,limits=report['limits']),ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
print(json.dumps(dict(passed=True,core_sha256=core['sha256'],comparisons=comparisons)))
