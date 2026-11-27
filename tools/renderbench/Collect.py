"""Record immutable candidate and raw native evidence; never changes a deployment."""
from pathlib import Path
import argparse,hashlib,json
ROOT=Path(__file__).resolve().parents[2]
p=argparse.ArgumentParser();p.add_argument('--fleet',required=True);a=p.parse_args()
read=lambda p:json.loads(p.read_text(encoding='utf-8'))
sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
stage=ROOT/'.verification/renderbench-r1';candidate=read(stage/'mesh-candidate.json');batch=read(stage/'optimized-candidate.json')
assert sha(Path(candidate['jar']))==candidate['sha256']
profiles=['renderbench-native-base-r1','renderbench-native-batch-r5',a.fleet]
evidence=[]
for name in profiles:
 profile=ROOT/'.verification'/name;report=profile/'renderbench-validation.json'
 assert report.is_file(),name
 fixture=read(profile/'industrial-fixture.json');data=read(report)
 if name!='renderbench-native-base-r1':assert fixture['core']['sha256']==(candidate if name==a.fleet else batch)['sha256']
 evidence.append(dict(profile=name,report_sha256=sha(report),core_sha256=fixture['core']['sha256'],result=data))
patch=read(stage/'patch-check.json');assert patch['passed']
owner=Path(read(ROOT/'.verification/settings-audio-r1/owner-path.json')['instance'])/'options.txt'
settings=[]
for name in profiles:
 receipt=read(ROOT/'.verification'/name/'inherited-settings.json')
 assert receipt['owner_options_sha256']==sha(owner),'Owner options changed since test preparation'
 assert not receipt['owner_options_written'] and not receipt['worlds_or_credentials_copied']
 settings.append(dict(profile=name,receipt=receipt))
comparisons=[]
for name in ['hummer','rd01']:
 before=next(x for x in evidence[0]['result']['samples'] if x['stage']==name)
 after=next(x for x in evidence[1]['result']['samples'] if x['stage']==name)
 comparisons.append(dict(vehicle=name,before=before,after=after,p50_reduction_percent=100*(1-after['frame_p50_ms']/before['frame_p50_ms']),p95_reduction_percent=100*(1-after['frame_p95_ms']/before['frame_p95_ms']),caveat='Separate JVM launches; same-session fleet A/B is stronger evidence. Fleet addon compilation overlapped part of optimized run.'))
fleet={r['stage']:r for r in evidence[-1]['result']['samples']};target=[]
for name in ('hummer3_batch','rd013_batch'):
 row=fleet[name];reference=fleet['eitan3'];target.append(dict(stage=name,p50_ms=row['frame_p50_ms'],p95_ms=row['frame_p95_ms'],eitan_p50_ms=reference['frame_p50_ms'],eitan_p95_ms=reference['frame_p95_ms'],no_slower_than_eitan=row['frame_p50_ms']<=reference['frame_p50_ms'] and row['frame_p95_ms']<=reference['frame_p95_ms']))
mesh=read(stage/'mesh-check.json');assert mesh['passed'] and mesh['candidate_sha256']==candidate['sha256']
result=dict(date='2026-11-01',candidate=candidate,batch_candidate=batch,passed=all(e['result'].get('passed') for e in evidence) and all(r['no_slower_than_eitan'] for r in target),performance_target_passed=all(r['no_slower_than_eitan'] for r in target),native_gate_complete=all(e['result'].get('passed') for e in evidence),native=evidence,patch=patch,mesh_check=mesh,same_session_eitan_target=target,settings=settings,comparisons=comparisons,production_changed=False,published=False,worlds_replaced=False,backups_created=False,
 limitations=['Local integrated server and client; no production server capacity measurement.','Shader rendering intentionally keeps the original path; no shader FPS improvement claimed.','The mesh fleet fixture stopped before activating Complementary: Iris.reload reloads configuration from disk. The fixture now saves its isolated config before reload; this correction has not been run.','Owner suspended all Minecraft/UI tests while using the PC; no more game launches until a later authorization.','I0 remains open for Eitan/Skat, real-server capacity10, cold world reload and broader terrain.','I1 bootstrap candidate150 is included unchanged; no natural Survival completion.'])
dest=ROOT/'docs/verification/VEHICLE_RENDER_BATCH.json';dest.write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
print(json.dumps(dict(passed=result['passed'],candidate_sha256=candidate['sha256'],profiles=profiles,comparisons=comparisons),ensure_ascii=False))
