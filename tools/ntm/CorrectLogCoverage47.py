"""Correct the recovered production-log interval for the actual YEKT timezone."""
from pathlib import Path
import json,subprocess
R=Path(__file__).resolve().parents[2];S=R/'.verification/ntm-r1'
proof=json.loads((S/'tsarfull5-recovered.json').read_text())
code='interval='+repr({k:proof['fixture_state'][k] for k in ['StartedAt','FinishedAt']})+'\n'+r'''from pathlib import Path
import datetime,gzip,hashlib,json,re,subprocess
zone=subprocess.check_output(['docker','exec','erezcraft-minecraft-1','date','+%Z %z'],text=True).strip();assert zone.split()[-1]=='+0500',zone
utc=datetime.timezone.utc;local=datetime.timezone(datetime.timedelta(hours=5))
start=datetime.datetime.fromisoformat(interval['StartedAt'].replace('Z','+00:00'));finish=datetime.datetime.fromisoformat(interval['FinishedAt'].replace('Z','+00:00'))
root=Path('/opt/minecraft/erezcraft/data/logs');covered=joins=0;oldest=None;newest=None;files={}
for p in [root/'latest.log',*root.glob('2026-11-05-*.log.gz'),*root.glob('2026-11-06-*.log.gz')]:
 if not p.is_file():continue
 raw=gzip.open(p,'rt',errors='replace').read() if p.suffix=='.gz' else p.read_text(errors='replace');hits=0
 for line in raw.splitlines():
  m=re.match(r'^\[(\d{2}[A-Za-z]{3}\d{4} \d{2}:\d{2}:\d{2})(?:\.\d+)?\]',line)
  if not m:continue
  t=datetime.datetime.strptime(m[1],'%d%b%Y %H:%M:%S').replace(tzinfo=local).astimezone(utc)
  oldest=t if oldest is None else min(oldest,t);newest=t if newest is None else max(newest,t)
  if start<=t<=finish:
   covered+=1;hits+=1
   if 'logged in with entity id' in line or 'joined the game' in line:joins+=1
 if hits:files[p.name]={'sha256':hashlib.sha256(p.read_bytes()).hexdigest(),'covered_lines':hits}
assert oldest<=start and newest>=finish and covered>0 and joins==0,(oldest,newest,covered,joins)
print(json.dumps(dict(passed=True,timezone=zone,interval_start_utc=start.isoformat(),interval_finish_utc=finish.isoformat(),production_log_lines_in_interval=covered,production_player_joins_during_interval=joins,logs=files,supersedes_prior_utc_log_interpretation=True,other_original_recovered_facts_unchanged=True)))
'''
r=subprocess.run(['ssh.exe','-T','-o','BatchMode=yes','minecraft','python3','-'],input=code,text=True,encoding='utf-8',capture_output=True,timeout=35);assert r.returncode==0,r.stderr[-1500:]
d=json.loads(r.stdout);(S/'tsarfull5-log-coverage-corrected.json').write_text(json.dumps(d,indent=2)+'\n');print(json.dumps(d))
