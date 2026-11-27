from pathlib import Path
import subprocess,json
ROOT=Path(__file__).resolve().parents[1]
target=json.loads((ROOT/'.verification/vehicle-contacts-release/owner-rd01.json').read_text())['target']
code='target='+repr(target)+'\n'+'''import subprocess,json,re
C='erezcraft-minecraft-1'
def rcon(s):
 r=subprocess.run(['docker','exec',C,'rcon-cli',s],text=True,capture_output=True,timeout=25);assert r.returncode==0,r.stderr
 return re.sub(r'\\x1b\\[[0-9;]*m','',r.stdout).strip()
def fleet():
 raw=rcon('erezvehicle admin list');return json.loads(raw[raw.index('['):raw.rindex(']')+1])
before=fleet();matches=[v for v in before if v['body']==target['body']]
assert len(matches)==1,(target,before)
v=matches[0];assert v['type']=='rd01' and v['owner']==target['owner']
other={v['body'] for v in before if v['body']!=target['body']}
result=rcon('execute in '+v['dimension']+' run sable remove '+v['body'])
after=fleet();ids={v['body'] for v in after}
assert target['body'] not in ids and other<=ids,(result,after)
absence=rcon('execute in '+v['dimension']+' run sable info '+v['body'])
rcon('save-all flush')
health=subprocess.check_output(['docker','inspect','--format','{{.State.Health.Status}}',C],text=True).strip()
assert health=='healthy'
print(json.dumps(dict(removed=True,body=target['body'],result=result,absence=absence,other_vehicles_preserved=sorted(other),health=health)))
'''
r=subprocess.run(['ssh.exe','-T','-o','BatchMode=yes','minecraft','python3','-'],input=code,text=True,capture_output=True,encoding='utf8',timeout=55);assert r.returncode==0,r.stderr[-2500:]
(ROOT/'.verification/vehicle-contacts-release/owner-rd01-removed.json').write_text(r.stdout,encoding='utf8');print(r.stdout)
