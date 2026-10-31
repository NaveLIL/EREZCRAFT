"""Publish exact screenshots from accepted native clients, with full-size phone links."""
from pathlib import Path
import base64,hashlib,json,subprocess,urllib.request
root=Path(__file__).resolve().parents[2];stage=root/'.verification/fleet-radio-release';proof=json.loads((stage/'native.json').read_text('utf8'));assert proof['passed'] and proof['skat']['passed']
gallery=stage/'gallery';gallery.mkdir(exist_ok=True)
items=[('skat-bridge.png','vehicle-native-skat-r3','skat-radio-bridge-narrow.png','Панель мостика: кнопка радио'),('skat-radio.png','vehicle-native-skat-r3','skat-shared-radio.png','Общий эфир на «Скате»'),('eitan-radio.png','vehicle-native-svc-r5','svc-radio-playing.png','Общий эфир на «Эйтане»')]
html='''<!doctype html><html lang="ru"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>EREZCRAFT · Радио техники · alpha.39</title><style>body{margin:0;background:#10151a;color:#e8edf1;font:16px/1.6 system-ui}main{max-width:1280px;margin:auto;padding:24px}a{color:#9cbfca}img{width:100%;height:auto;border:1px solid #45515d}article{margin:36px 0}h1{font-size:28px}p{color:#adb9c3}table{border-collapse:collapse}td,th{padding:10px 20px;border:1px solid #45515d;text-align:left}</style><main><h1>EREZCRAFT · EREZ Dev</h1><p>Alpha.39: общее радио через Simple Voice Chat и более отзывчивый поворот «Ската» на ходу. Обычный голосовой чат остаётся независимым. Настоящие кадры Minecraft с DH, без дорисовки; нажмите изображение, чтобы открыть оригинал.</p><table><tr><th>Финальный прогон</th><th>Результат</th></tr><tr><td>Газ непрерывно + вправо / влево,12с</td><td>72° / 68°</td></tr><tr><td>Пиковая скорость / крен</td><td>50,05км/ч / 7,51°</td></tr></table><p>Конкретная Creative-проверка в нижнем токсине V6; это не Survival и не нагрузочный тест10 игроков.</p>'''
for dest,profile,source,title in items:
 b=(root/'.verification'/profile/'screenshots'/source).read_bytes();(gallery/dest).write_bytes(b);html+=f'<article><h2>{title}</h2><a href="{dest}"><img src="{dest}" alt="{title}" loading="lazy"></a><a href="{dest}">Открыть полный PNG</a></article>'
(gallery/'index.html').write_text(html+'</main></html>','utf8')
files={p.name:p.read_bytes() for p in gallery.iterdir() if p.is_file()};assert sum(map(len,files.values()))<8*1024**2
rows={n:dict(data=base64.b64encode(b).decode(),sha256=hashlib.sha256(b).hexdigest()) for n,b in files.items()}
code='''from pathlib import Path
import base64,hashlib,os,shutil
root=Path('/var/www/erezcraft/public/verification/fleet-radio-alpha39');assert root.parent==Path('/var/www/erezcraft/public/verification') and not root.is_symlink()
rows=ROWS;assert shutil.disk_usage(root.parent).free>2*1024**3+sum(len(base64.b64decode(r['data'])) for r in rows.values())
root.mkdir(exist_ok=True)
for name,r in rows.items():
 assert '/' not in name and name.endswith(('.png','.html'));b=base64.b64decode(r['data']);assert hashlib.sha256(b).hexdigest()==r['sha256'];p=root/name;assert not p.is_symlink()
 if p.exists():assert p.read_bytes()==b
 else:p.write_bytes(b);os.chmod(p,0o644)
print('Exact native fleet screenshots published')
'''.replace('ROWS',repr(rows))
transport=['-i','C:/Users/Dimon/.ssh/erez_vps_193_148_59_26_ed25519','-o','IdentitiesOnly=yes','-o','UserKnownHostsFile=C:/Users/Dimon/.ssh/known_hosts_erez_vps','-o','HostKeyAlias=193.148.59.26','-o','StrictHostKeyChecking=yes','-o','BatchMode=yes','-o','ConnectTimeout=8']
p=subprocess.run(['ssh','-T',*transport,'root@193.148.59.26','python3','-'],input=code.encode(),capture_output=True,timeout=60);assert p.returncode==0,p.stderr.decode();print(p.stdout.decode())
url='https://files.erezcraft.com/verification/fleet-radio-alpha39/'
for n,b in files.items():assert urllib.request.urlopen(url+n,timeout=30).read()==b
(stage/'gallery.json').write_text(json.dumps(dict(https_verified=True,url=url+'index.html',files={n:hashlib.sha256(b).hexdigest() for n,b in files.items()}),indent=2)+'\n','utf8');print(url+'index.html')
