"""Recover final server evidence after an interrupted Windows observer session.

Does not invent a missing progress trace or continuous host-memory minimum.
"""
from pathlib import Path
import json,subprocess
R=Path(__file__).resolve().parents[2];S=R/'.verification/ntm-r1'
code=r'''from pathlib import Path
import json,subprocess,hashlib,gzip,re,datetime
data=Path('/opt/minecraft/erezcraft/staging/ntm-20261105-tsarfull5/data');assert (data/'.owned-ntm-probe').is_file()
r=lambda a:subprocess.check_output(a,text=True).strip()
sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
fixture=json.loads(r(['docker','inspect','erezcraft-ntm-20261105-tsarfull5']))[0]
main=json.loads(r(['docker','inspect','erezcraft-minecraft-1']))[0]
d=json.loads((data/'ntm-stress.json').read_text());assert d['passed'] and d['completed_fallout_chunks']==19476 and d['completed_fallout_jobs']==1 and d['worker_refs']==0 and d['nukes_alive']==0 and d['fallout_alive']==0 and d['peak_observed_nuclear_dose']>0
state=fixture['State'];assert state['Status']=='exited' and state['ExitCode']==0 and not state['OOMKilled']
assert main['State']['Running'] and main['State']['Health']['Status']=='healthy' and main['State']['StartedAt']<state['StartedAt']
before=json.loads((data/'production-mod-hashes.json').read_text());actual={p.name:sha(p) for p in Path('/opt/minecraft/erezcraft/data/mods').glob('*.jar')};assert before==actual
start=datetime.datetime.fromisoformat(d['started_at'].replace('Z','+00:00'));finish=start+datetime.timedelta(seconds=d['elapsed_seconds']+15)
logs=Path('/opt/minecraft/erezcraft/data/logs');files=[logs/'latest.log',*logs.glob('2026-11-05-*.log.gz'),*logs.glob('2026-11-06-*.log.gz')]
oldest=None;newest=None;covered=0;joins=0;used={}
for p in files:
 if not p.is_file():continue
 raw=gzip.open(p,'rt',errors='replace').read() if p.suffix=='.gz' else p.read_text(errors='replace');hits=0
 for line in raw.splitlines():
  m=re.match(r'^\[(\d{2}[A-Za-z]{3}\d{4} \d{2}:\d{2}:\d{2})(?:\.\d+)?\]',line)
  if not m:continue
  t=datetime.datetime.strptime(m[1],'%d%b%Y %H:%M:%S').replace(tzinfo=datetime.timezone.utc)
  oldest=t if oldest is None else min(oldest,t);newest=t if newest is None else max(newest,t)
  if start<=t<=finish:
   covered+=1;hits+=1
   if 'logged in with entity id' in line or 'joined the game' in line:joins+=1
 if hits:used[p.name]={'sha256':sha(p),'covered_lines':hits}
assert oldest is not None and oldest<=start and newest>=finish and covered>0,(oldest,newest,covered)
assert joins==0,'Players logged into production during recovered stress interval'
proof=dict(passed=True,source='Read-only final container state, immutable artifacts and production log coverage',fixture_state={k:state[k] for k in ['Status','ExitCode','OOMKilled','StartedAt','FinishedAt']},completed_fallout_chunks=d['completed_fallout_chunks'],completed_fallout_jobs=d['completed_fallout_jobs'],worker_refs=d['worker_refs'],peak_observed_nuclear_dose=d['peak_observed_nuclear_dose'],report_sha256=sha(data/'ntm-stress.json'),fixture_sha256=sha(data/'mods/erez-ntm-stress.jar'),production_jars_unchanged=before==actual,production_running_since=main['State']['StartedAt'],production_not_restarted_during_fixture=True,production_player_joins_during_interval=joins,production_log_lines_in_interval=covered,production_logs=used,missing_observer_receipts=True,continuous_minimum_host_memory_not_recovered=True,progress_trace_not_reconstructed=True)
print(json.dumps(proof))
'''
r=subprocess.run(['ssh.exe','-T','-o','BatchMode=yes','minecraft','python3','-'],input=code,text=True,encoding='utf-8',capture_output=True,timeout=90)
assert r.returncode==0,r.stderr[-3000:]
d=json.loads(r.stdout);(S/'tsarfull5-recovered.json').write_text(json.dumps(d,indent=2)+'\n');print(json.dumps(d))
