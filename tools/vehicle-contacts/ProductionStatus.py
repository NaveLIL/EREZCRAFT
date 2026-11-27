from pathlib import Path
import subprocess,json
ROOT=Path(__file__).resolve().parents[2];STAGE=ROOT/'.verification/vehicle-contacts-r1'
code='''from pathlib import Path
import subprocess,json,hashlib
r=lambda a:subprocess.check_output(a,text=True).strip()
ids=r(['docker','ps','-aq']).split();containers=json.loads(r(['docker','inspect',*ids]));main=[c for c in containers if c['Name']=='/erezcraft-minecraft-1' and any(m.get('Source')=='/opt/minecraft/erezcraft/data' and m.get('Destination')=='/data' for m in c['Mounts'])];assert len(main)==1
c=main[0];mods=Path('/opt/minecraft/erezcraft/data/mods');core=list(mods.glob('interstice-*.jar'));assert len(core)==1
print(json.dumps(dict(name=c['Name'],state=c['State']['Status'],health=c['State'].get('Health',{}).get('Status'),game_jars=len(list(mods.glob('*.jar'))),core_sha256=hashlib.sha256(core[0].read_bytes()).hexdigest(),mutated=False)))
'''
r=subprocess.run(['ssh.exe','-o','BatchMode=yes','minecraft','python3','-'],input=code,encoding='utf-8',capture_output=True,timeout=30);assert r.returncode==0,r.stderr
d=json.loads(r.stdout);assert d['state']=='running' and d['health']=='healthy' and d['game_jars']==69 and d['core_sha256']=='1e2d540f2e5a57f8b282f3b824837f5c46de20079a109939a84fe9370275a6cf';(STAGE/'production-status.json').write_text(json.dumps(d,indent=2)+'\n','utf-8');print(json.dumps(d))
