"""Read the live Bublik lifecycle and bounded, redacted failure logs."""
from pathlib import Path
import json,sys
R=Path(__file__).resolve().parents[2];S=R/'.verification/social-economy-r1';sys.path.insert(0,str(R/'tools/social'));from BublikRemote import remote
code='''from pathlib import Path
import subprocess,json,re,shutil,datetime
def call(args):
 p=subprocess.run(args,capture_output=True,text=True,timeout=20);return p.returncode,p.stdout,p.stderr
rc,raw,error=call(['docker','inspect','bublik-bot'])
assert rc==0,error[-600:]
x=json.loads(raw)[0];state=x['State'];_,out,err=call(['docker','logs','--tail','100','--timestamps','bublik-bot'])
logs=out+'\\n'+err
logs=re.sub(r'(?i)(Bearer\\s+)[A-Za-z0-9._-]+',r'\\1[redacted]',logs)
logs=re.sub(r'(?i)(postgres(?:ql)?://)[^\\s@]+@',r'\\1[redacted]@',logs)
logs=re.sub(r'(?i)("?(?:password|token|secret|authorization)"?\\s*[:=]\\s*)"?[^\\s,}]+',r'\\1[redacted]',logs)
logs=re.sub(r'[A-Za-z0-9_-]{20,}\\.[A-Za-z0-9_-]{5,}\\.[A-Za-z0-9_-]{20,}','[redacted-token]',logs)
health=state.get('Health',{})
stats=call(['docker','stats','--no-stream','--format','{{json .}}','bublik-bot'])[1].strip()
print(json.dumps({'utc':datetime.datetime.now(datetime.timezone.utc).isoformat(),'state':{k:state.get(k) for k in ['Status','Running','Restarting','OOMKilled','Dead','Pid','ExitCode','Error','StartedAt','FinishedAt']},'health':health.get('Status'),'health_failures':health.get('FailingStreak'),'restart_count':x.get('RestartCount'),'restart_policy':x['HostConfig']['RestartPolicy'],'image':x['Image'],'image_tag':x['Config']['Image'],'memory_limit':x['HostConfig']['Memory'],'host_memory':[l for l in Path('/proc/meminfo').read_text().splitlines() if l.startswith(('MemAvailable:','SwapFree:'))],'disk_free':shutil.disk_usage('/opt/bublik-n').free,'stats':stats,'logs':logs[-14000:]}))
'''
result=json.loads(remote(code,timeout=55));(S/'bot-failure-inspection.json').write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n',encoding='utf8');print(json.dumps(result,ensure_ascii=True))
