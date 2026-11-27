from pathlib import Path
import subprocess,json,re,time
ROOT=Path(__file__).resolve().parents[2]
code='''import subprocess,json,re,time
def rcon(s):
 r=subprocess.run(['docker','exec','erezcraft-minecraft-1','rcon-cli',s],text=True,capture_output=True,timeout=20);assert r.returncode==0,r.stderr
 return re.sub(r'\\x1b\\[[0-9;]*m','',r.stdout).strip()
def fleet():
 s=rcon('erezvehicle admin list');return json.loads(s[s.index('['):s.rindex(']')+1])
before=fleet();ids={v['body'] for v in before}
result=rcon('execute as _NaveL_IL at @s run erezvehicle admin spawn rd01')
for i in range(8):
 time.sleep(1);new=[v for v in fleet() if v['body'] not in ids and v['type']=='rd01']
 if new:break
assert len(new)==1,(result,new)
target=new[0];print(json.dumps(dict(spawn=result,target=target)))
'''
r=subprocess.run(['ssh.exe','-T','-o','BatchMode=yes','minecraft','python3','-'],input=code,text=True,capture_output=True,encoding='utf8',timeout=50);assert r.returncode==0,r.stderr
d=json.loads(r.stdout);(ROOT/'.verification/vehicle-contacts-release/owner-rd01.json').write_text(json.dumps(d,indent=2),encoding='utf8');print(json.dumps(d))
