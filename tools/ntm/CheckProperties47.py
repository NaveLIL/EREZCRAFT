"""Prove an automatic Properties timestamp is the only byte change; never edit it."""
from pathlib import Path
import json,subprocess
R=Path(__file__).resolve().parents[2];S=R/'.verification/ntm-r1'
old=json.loads((S/'tsarfull5-recovered.json').read_text())['production_running_since']
code='old_start='+repr(old)+'\n'+r'''from pathlib import Path
import datetime,hashlib,json,re
root=Path('/opt/minecraft/erezcraft');stage=root/'staging/ntm-alpha47';p=root/'data/server.properties'
assert (stage/'.owned-ntm-release').is_file()
before=json.loads((stage/'before.json').read_text());expected=before['preserve']['data/server.properties'];raw=p.read_bytes()
headers=[l for l in raw.splitlines() if re.match(rb'^#[A-Za-z]{3} [A-Za-z]{3} \d{2} \d{2}:\d{2}:\d{2} ',l)]
assert len(headers)==1,headers
current=headers[0];zone=current.decode().split()[-2];assert zone in ['UTC','YEKT'],zone
tz=datetime.timezone(datetime.timedelta(hours=5 if zone=='YEKT' else 0))
start=datetime.datetime.fromisoformat(old_start.replace('Z','+00:00')).astimezone(tz).replace(microsecond=0)
matched=None
for delta in range(-120,1801):
 old=('#'+(start+datetime.timedelta(seconds=delta)).strftime('%a %b %d %H:%M:%S ')+zone+' '+str(start.year)).encode()
 candidate=raw.replace(current,old,1)
 if hashlib.sha256(candidate).hexdigest()==expected:matched=old;break
assert matched is not None,'Byte change extends beyond the automatic timestamp, or original timestamp is outside window'
proof=dict(passed=True,original_sha256=expected,current_sha256=hashlib.sha256(raw).hexdigest(),original_header=matched.decode(),current_header=current.decode(),all_other_bytes_identical=True,actual_file_edited=False,verification='Exact original SHA-256 recovered by replacing only the generated timestamp header')
(stage/'properties-header-proof.json').write_text(json.dumps(proof,indent=2));print(json.dumps(proof))
'''
r=subprocess.run(['ssh.exe','-T','-o','BatchMode=yes','minecraft','python3','-'],input=code,text=True,encoding='utf-8',capture_output=True,timeout=30);assert r.returncode==0,r.stderr[-1800:]
d=json.loads(r.stdout);(S/'server-properties-header47.json').write_text(json.dumps(d,indent=2)+'\n');print(json.dumps(d))
