"""Read-only fine-grained progress trace, including the last chunks before cleanup."""
from pathlib import Path
import argparse,json,subprocess
R=Path(__file__).resolve().parents[2];S=R/'.verification/ntm-r1'
p=argparse.ArgumentParser();p.add_argument('run');a=p.parse_args();assert a.run.isalnum()
code='run='+repr(a.run)+'\n'+'''from pathlib import Path
import json,time,subprocess
data=Path('/opt/minecraft/erezcraft/staging/ntm-20261105-'+run+'/data');assert (data/'.owned-ntm-probe').is_file()
name='erezcraft-ntm-20261105-'+run;rows=[];seen=set();started=time.monotonic()
while True:
 try:
  d=json.loads((data/'ntm-stress.json').read_text());elapsed=d.get('elapsed_seconds')
  if elapsed is not None and elapsed not in seen:
   seen.add(elapsed);rows.append(dict(elapsed_seconds=elapsed,fallout=d.get('fallout_progress',[]),passed=d.get('passed'),error=d.get('error')))
 except (FileNotFoundError,json.JSONDecodeError):pass
 if subprocess.check_output(['docker','inspect','--format','{{.State.Running}}',name],text=True).strip()!='true':break
 if time.monotonic()-started>3900:raise TimeoutError('Progress trace deadline')
 time.sleep(3)
print(json.dumps(dict(run=run,read_only=True,samples=rows)))
'''
r=subprocess.run(['ssh.exe','-T','-o','BatchMode=yes','minecraft','python3','-'],input=code,text=True,encoding='utf-8',capture_output=True,timeout=3950);assert r.returncode==0,r.stderr[-1800:]
d=json.loads(r.stdout);(S/(a.run+'-progress-trace.json')).write_text(json.dumps(d,indent=2)+'\n');print(json.dumps(dict(run=a.run,samples=len(d['samples']),read_only=True)))
