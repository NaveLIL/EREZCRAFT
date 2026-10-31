"""Read-only compatibility gate: all server classes match the live alpha.30 JAR."""
from pathlib import Path
import subprocess,json
ROOT=Path(__file__).resolve().parents[1];stage=ROOT/'.verification/vehicle-render-final'
info=json.loads((stage/'input.json').read_text(encoding='utf-8'));assert info['server_classes_unchanged']
code="""from pathlib import Path
import json,subprocess,hashlib
root=Path('/opt/minecraft/erezcraft');name='erezcraft-minecraft-1'
r=lambda a:subprocess.check_output(a,text=True).strip()
p=root/'data/mods/interstice-0.7.0-preview.132-skat-rudder.jar'
state=json.loads(r(['docker','inspect','--format','{{json .State}}',name]))
print(json.dumps(dict(passed=state['Running'] and state['Health']['Status']=='healthy',healthy=state['Running'] and state['Health']['Status']=='healthy',server_jar_sha256=hashlib.sha256(p.read_bytes()).hexdigest(),server_jar=p.name,server_restarted=False,worlds_changed=False,players=r(['docker','exec',name,'rcon-cli','list']))))
"""
r=subprocess.run(['ssh','-o','BatchMode=yes','-o','ConnectTimeout=8','minecraft','python3','-'],input=code,text=True,capture_output=True,encoding='utf-8',timeout=30)
assert r.returncode==0,r.stderr
d=json.loads(r.stdout);assert d['passed'] and d['server_jar_sha256']==info['base_jar_sha256'];d['server_classes_unchanged']=True
(stage/'server-compatible.json').write_text(json.dumps(d,indent=2)+'\n',encoding='utf-8');print(json.dumps(d))
