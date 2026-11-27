"""Write a candid intermediate acceptance snapshot; never authorizes publication."""
from pathlib import Path
import datetime,hashlib,json
R=Path(__file__).resolve().parents[2];S=R/'.verification/ntm-r1'
def read(p):return json.loads(p.read_text(encoding='utf-8')) if p.exists() else None
def sha(p):return hashlib.sha256(p.read_bytes()).hexdigest()
native={}
for p in sorted((R/'.verification').glob('ntm-native-r*')):
    if not (p/'.owned-ntm-native').is_file():continue
    native[p.name]={'fixture':read(p/'ntm-fixture.json'),'report':read(p/'ntm-native-validation.json'),'guard':read(p/'owned-memory-guard.json'),'diagnostic_gc':read(p/'diagnostic-gc.json'),'memory_samples':read(p/'private-memory-samples.json'),'warm_report':read(p/'ntm-fleet-warm.json') or read(p/'ntm-native-warm.json'),'warm_guard':read(p/'warm-owned-memory-guard.json'),'cold_guard':read(p/'cold-owned-memory-guard.json')}
server={}
for name in ['runtime12','runtime13','sable2','sable3','v6base','v6candidate','stress1','stress2','stress3','stress5','stress6','stress7','stress8','tsar1','tsarfull1','tsarfull2','ray1','ray2','ray3','ray4']:
    for suffix in ['warm','cold','status','guard']:
        f=S/(name+'-'+suffix+'.json')
        if f.exists():server[name+'-'+suffix]=read(f)
d={'schema':2,'updated_utc':datetime.datetime.now(datetime.timezone.utc).isoformat(),'release_ready':False,'published':False,'production_sequence':46,
   'current_compat':read(S/'compat-candidate.json'),'current_core':read(S/'vehicle-core-candidate.json'),'native':native,'server':server,
   'fma_exact':read(S/'fma-exact-check.json'),'fma_actual_host':read(S/'fma-real-host.json'),'decay_exact':read(S/'decay-exact-check.json'),'decay_actual_host':read(S/'decay-real-host.json'),'v6_comparison':read(S/'v6-comparison.json'),
   'launcher':{name:read(S/'launcher-release'/name) for name in ['source-checks.json','native-memory-policy.json','native-boot.json']},
   'open':['Complete real Create + NTM Flywheel native warm/cold','Complete radius-500 radiation and fallout workload within safe host reserve; first ZGC run stopped by memory guard at 1495 seconds, not PASS','Signed HTTPS delivery and empty-server deployment only after acceptance','Capacity10 and complete Survival production chains remain unmeasured'],
   'source_sha256':{f.relative_to(R).as_posix():sha(f) for folder in ['integrations/ntm-compat/src','tools/ntm'] for f in (R/folder).rglob('*') if f.is_file() and f.suffix in ['.java','.py']}}
(R/'docs/verification/NTM_ACCEPTANCE.json').write_text(json.dumps(d,indent=2)+'\n',encoding='utf-8')
print(json.dumps({'checkpoint_written':True,'release_ready':False,'native_profiles':len(native),'server_evidence_files':len(server)}))
