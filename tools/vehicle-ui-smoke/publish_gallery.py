"""Publish unmodified native screenshots from the accepted disposable scene."""
from pathlib import Path
import base64,hashlib,json,subprocess,urllib.request
root=Path(__file__).resolve().parents[2];profile=root/'.verification/vehicle-native-r5';stage=root/'.verification/vehicle-ui-release'
proof=json.loads((profile/'vehicle-validation.json').read_text(encoding='utf8'));assert proof['passed']
items=[('eitan-powered-dashboard.png','Эйтан: настоящая панорама и состояния'),('eitan-narrow.png','Эйтан: компактное окно'),('eitan-hud.png','Компактный HUD справа внизу'),('vehicle-access.png','Доступ к технике'),('skat-dashboard.png','Скат: мостик, топливо и освещение'),('skat-narrow.png','Скат: компактное окно'),('skat-cargo-selector.png','Доступ к грузовым ящикам'),('skat-fuel-inventory.png','Настоящий топливный бункер')]
gallery=stage/'gallery';gallery.mkdir(parents=True,exist_ok=True)
html='''<!doctype html><html lang="ru"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>EREZCRAFT · транспорт · alpha.37</title><style>body{margin:0;background:#10151a;color:#e8edf1;font:16px/1.6 system-ui}main{max-width:1280px;margin:auto;padding:24px}a{color:#9cbfca}img{width:100%;height:auto;border:1px solid #45515d}article{margin:36px 0}h1{font-size:26px}p{color:#adb9c3}</style><main><h1>EREZCRAFT · EREZ Dev</h1><p>Нативные кадры транспортного интерфейса alpha.37. Полная сборка с DH, отдельный плоский Creative-мир, настоящие машины Sable. Это проверка интерфейсов, а не Survival или нагрузочная приёмка сервера.</p>'''
for name,title in items:
 b=(profile/'screenshots'/name).read_bytes();(gallery/name).write_bytes(b);html+=f'<article><h2>{title}</h2><a href="{name}"><img src="{name}" alt="{title}" loading="lazy"></a><a href="{name}">Открыть PNG в полном размере</a></article>'
(gallery/'index.html').write_text(html+'</main></html>',encoding='utf8')
files={p.name:p.read_bytes() for p in gallery.iterdir() if p.is_file()};rows={n:{'data':base64.b64encode(b).decode(),'sha256':hashlib.sha256(b).hexdigest()} for n,b in files.items()}
code='''from pathlib import Path
import base64,hashlib,os
root=Path('/var/www/erezcraft/public/verification/vehicle-ui-alpha37')
assert root.parent==Path('/var/www/erezcraft/public/verification') and not root.is_symlink()
root.mkdir(parents=True,exist_ok=True)
for name,row in ROWS.items():
 assert '/' not in name and name.endswith(('.html','.png'))
 b=base64.b64decode(row['data']);assert hashlib.sha256(b).hexdigest()==row['sha256'];p=root/name;assert not p.is_symlink()
 if p.exists():assert p.read_bytes()==b
 else:p.write_bytes(b);os.chmod(p,0o644)
print('Native transport gallery uploaded')
'''.replace('ROWS',repr(rows))
transport=['-i','C:/Users/Dimon/.ssh/erez_vps_193_148_59_26_ed25519','-o','IdentitiesOnly=yes','-o','UserKnownHostsFile=C:/Users/Dimon/.ssh/known_hosts_erez_vps','-o','HostKeyAlias=193.148.59.26','-o','StrictHostKeyChecking=yes','-o','BatchMode=yes','-o','ConnectTimeout=8']
r=subprocess.run(['ssh','-T',*transport,'root@193.148.59.26','python3','-'],input=code.encode(),capture_output=True,timeout=60);assert r.returncode==0,r.stderr.decode();print(r.stdout.decode())
url='https://files.erezcraft.com/verification/vehicle-ui-alpha37/'
for n,b in files.items():assert urllib.request.urlopen(url+n,timeout=30).read()==b
(stage/'gallery.json').write_text(json.dumps({'https_verified':True,'url':url+'index.html','files':{n:hashlib.sha256(b).hexdigest() for n,b in files.items()}},indent=2)+'\n',encoding='utf8');print(url+'index.html')
