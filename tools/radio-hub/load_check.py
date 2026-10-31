"""Ten TLS listeners, two shared encoders. Audio is read and discarded, never recorded."""
from pathlib import Path
import urllib.request,struct,time,concurrent.futures,json,sys
root=Path(__file__).resolve().parents[2];out=root/'.verification/direct-radio-r1'
def listener(index):
 start=time.monotonic();frames=0;previous=-1
 with urllib.request.urlopen('https://files.erezcraft.com/radio/live/'+str(1+index%2),timeout=12) as r:
  h=r.read(40);assert len(h)==40 and struct.unpack('>4i',h[:16])==(0x45524144,1,48000,960)
  end=time.monotonic()+30
  while time.monotonic()<end:
   b=r.read(18);assert len(b)==18;n,t,length=struct.unpack('>qqH',b);assert 0<length<=1400 and (previous<0 or n==previous+1);previous=n
   assert len(r.read(length))==length;frames+=1
 assert frames>=1400
 return dict(listener=index,station=1+index%2,frames=frames,seconds=time.monotonic()-start)
with concurrent.futures.ThreadPoolExecutor(max_workers=10) as pool:
 futures=[pool.submit(listener,n) for n in range(10)];time.sleep(5)
 sys.path.insert(0,str(root/'tools/vehicle-audio'));from relay import remote
 metrics=json.loads(remote(r'''import subprocess,json,time,urllib.request
def props():
 s=subprocess.check_output(['systemctl','show','erezcraft-radio','--property=MemoryCurrent','--property=CPUUsageNSec','--property=TasksCurrent'],text=True)
 return {k:int(v) for k,v in (l.split('=',1) for l in s.splitlines())}
a=props();start=time.monotonic();time.sleep(5);b=props();elapsed=time.monotonic()-start
print(json.dumps(dict(resources=b,cpu_core_percent=(b['CPUUsageNSec']-a['CPUUsageNSec'])/(elapsed*1e7),health=json.loads(urllib.request.urlopen('http://127.0.0.1:8766/health').read()))))
'''));assert metrics['health']['clients']>=10 and len(metrics['health']['stations'])==2
 (out/'load-vps.json').write_text(json.dumps(metrics,indent=2)+'\n','utf8');rows=[f.result() for f in futures]
(out/'load-listeners.json').write_text(json.dumps(dict(passed=True,listeners=rows,audio_recorded=False),indent=2)+'\n','utf8');print('TEN_DIRECT_TLS_LISTENERS_PASSED')
