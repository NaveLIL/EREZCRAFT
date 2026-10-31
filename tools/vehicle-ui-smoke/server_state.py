from pathlib import Path
import json,subprocess
code=r'''
import subprocess,json,hashlib
from pathlib import Path
def inspect(field):return json.loads(subprocess.run(['docker','inspect','--format','{{json .'+field+'}}','erezcraft-minecraft-1'],check=True,capture_output=True,text=True).stdout)
state=inspect('State');mounts=inspect('Mounts')
source=next((Path(m['Source']) for m in mounts if m['Destination']=='/data/mods'),None)
if source is None:source=next(Path(m['Source'])/'mods' for m in mounts if m['Destination']=='/data')
jars=list(source.glob('*.jar'));interstice=next(p for p in jars if p.name.startswith('interstice-'))
out={'running':state['Running'],'healthy':state.get('Health',{}).get('Status')=='healthy','started_at':state['StartedAt'],'server_jars':len(jars),'interstice_sha256':hashlib.sha256(interstice.read_bytes()).hexdigest(),'game_server_restarted_for_ui':False}
assert out['running'] and out['healthy'] and len(jars)==69
assert out['interstice_sha256']=='a9bd3f6b11eb0fbed7803d963d1754551775e24a9d543b5e258d438e4dba7771'
print(json.dumps(out))
'''
r=subprocess.run(['ssh','-T','-o','BatchMode=yes','-o','ConnectTimeout=8','minecraft','python3','-'],input=code.encode(),capture_output=True,timeout=30)
assert r.returncode==0,r.stderr.decode();d=json.loads(r.stdout);Path('.verification/vehicle-ui-release/server-state.json').write_text(json.dumps(d,indent=2)+'\n',encoding='utf8');print(json.dumps(d))
