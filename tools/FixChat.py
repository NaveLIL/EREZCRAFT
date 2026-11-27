from pathlib import Path
import subprocess,json,sys
ROOT=Path(__file__).resolve().parents[1]
common='''from pathlib import Path
import subprocess,json,hashlib
root=Path('/opt/minecraft/erezcraft');C='erezcraft-minecraft-1'
def run(a):return subprocess.check_output(a,text=True,timeout=55).strip()
sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
'''
if '--apply' in sys.argv:
 code=common+'''
p=root/'compose.json';d=json.loads(p.read_text());env=d['services']['minecraft']['environment']
assert env['ONLINE_MODE']=='TRUE' and env['ENFORCE_SECURE_PROFILE']=='TRUE'
preserve={str(p):sha(p) for p in [root/'data/ops.json',root/'data/whitelist.json']}
mods={p.name:sha(p) for p in (root/'data/mods').glob('*.jar')}
run(['docker','exec',C,'rcon-cli','save-all flush'])
env['ENFORCE_SECURE_PROFILE']='FALSE'
p.write_text(json.dumps(d,indent=2)+'\\n')
run(['docker','compose','-f',str(p),'up','-d','--no-deps','minecraft'])
assert all(sha(Path(p))==h for p,h in preserve.items())
assert mods=={p.name:sha(p) for p in (root/'data/mods').glob('*.jar')}
print(json.dumps(dict(applied=True,online_mode=True,auth_gate_unchanged=True,mods_ops_preserved=True,backups_created=False)))
'''
else:
 code=common+'''
state=json.loads(run(['docker','inspect','--format','{{json .State}}',C]))
props=dict(l.split('=',1) for l in (root/'data/server.properties').read_text().splitlines() if '=' in l and not l.startswith('#'))
assert props['online-mode']=='true' and props['enforce-secure-profile']=='false'
print(json.dumps(dict(health=state.get('Health',{}).get('Status'),running=state['Running'],online_mode=props['online-mode'],enforce_secure_profile=props['enforce-secure-profile'])))
'''
r=subprocess.run(['ssh.exe','-T','-o','BatchMode=yes','minecraft','python3','-'],input=code,text=True,capture_output=True,encoding='utf8',timeout=65);assert r.returncode==0,r.stderr[-2000:]
print(r.stdout)
stage=ROOT/'.verification/vehicle-contacts-release';(stage/('chat-fix-applied.json' if '--apply' in sys.argv else 'chat-fix-health.json')).write_text(r.stdout,encoding='utf8')
