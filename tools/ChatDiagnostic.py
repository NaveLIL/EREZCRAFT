import subprocess,json
code='''from pathlib import Path
import subprocess,json
root=Path('/opt/minecraft/erezcraft/data')
props=[l for l in (root/'server.properties').read_text().splitlines() if any(k in l.lower() for k in ['chat','secure','online-mode'])]
lines=(root/'logs/latest.log').read_text(errors='replace').splitlines()
terms=['chat','signature','signed','public key','validation','message','disconnect']
selected=[l[:700] for l in lines if any(t in l.lower() for t in terms)]
compose=json.loads((root.parent/'compose.json').read_text())
safe={name:{k:v for k,v in service.get('environment',{}).items() if any(t in k for t in ['SECURE_PROFILE','ONLINE_MODE','WHITELIST'])} for name,service in compose['services'].items()}
print(json.dumps(dict(properties=props,compose=safe,log=selected[-10:])))
'''
r=subprocess.run(['ssh.exe','-T','-o','BatchMode=yes','minecraft','python3','-'],input=code,text=True,capture_output=True,encoding='utf8',timeout=40);assert r.returncode==0,r.stderr
print(r.stdout)
