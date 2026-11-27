"""Stop only an owned high-load fixture if players join production or host reserve runs low."""
from pathlib import Path
import argparse,json,subprocess
ROOT=Path(__file__).resolve().parents[2];OUT=ROOT/'.verification/ntm-r1'
p=argparse.ArgumentParser();p.add_argument('run');a=p.parse_args();assert a.run.isalnum()
code="from pathlib import Path\nimport subprocess,json,re,time\nname="+repr('erezcraft-ntm-20261105-'+a.run)+"\ndata=Path("+repr('/opt/minecraft/erezcraft/staging/ntm-20261105-'+a.run+'/data')+")\n"
code+='''
assert name.startswith('erezcraft-ntm-20261105-') and (data/'.owned-ntm-probe').is_file()
reason=None;minimum=2**64;checks=0
while subprocess.check_output(['docker','inspect','--format','{{.State.Running}}',name],text=True).strip()=='true':
 available=int(next(l.split()[1] for l in Path('/proc/meminfo').read_text().splitlines() if l.startswith('MemAvailable:')))*1024
 minimum=min(minimum,available);checks+=1
 try:
  r=subprocess.run(['docker','exec','erezcraft-minecraft-1','rcon-cli','list'],capture_output=True,text=True,timeout=8)
  m=re.search(r'There are (\\d+) of ',r.stdout)
  if r.returncode or not m:reason='production player count unavailable'
  elif int(m[1])>0:reason='players joined production'
 except subprocess.TimeoutExpired:reason='production RCON timeout'
 if available<2500*1024**2:reason='host memory reserve below 2500 MiB'
 if reason:
  subprocess.run(['docker','stop','--time','30',name],check=True,stdout=subprocess.DEVNULL);break
 time.sleep(15)
print(json.dumps({'owned_fixture':name,'checks':checks,'minimum_available_bytes':minimum,'stopped_owned_fixture':reason is not None,'reason':reason,'production_stopped':False}))
'''
r=subprocess.run(['ssh.exe','-T','-o','BatchMode=yes','minecraft','python3','-'],input=code,encoding='utf-8',capture_output=True,timeout=4000);assert r.returncode==0,r.stderr[-2000:]
proof=json.loads(r.stdout);(OUT/(a.run+'-guard.json')).write_text(json.dumps(proof,indent=2)+'\n');print(json.dumps(proof))
