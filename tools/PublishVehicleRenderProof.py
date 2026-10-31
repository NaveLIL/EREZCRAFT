"""Publish only accepted synthetic native screenshots and a small mobile report."""
from pathlib import Path
import base64,hashlib,json,subprocess,urllib.request,html

ROOT=Path(__file__).resolve().parents[1]
stage=ROOT/'.verification/vehicle-render-final'
proof=json.loads((stage/'native.json').read_text(encoding='utf-8'))
delivery=json.loads((stage/'published.json').read_text(encoding='utf-8'))
assert proof['passed'] and proof['visual_gate_passed'] and delivery['sequence']==33
assert delivery['public_https_verified'] and delivery['signatures_verified']
sha=lambda b:hashlib.sha256(b).hexdigest()
files={};sections=[]
for mode,label in [('off','Без шейдеров'),('on','Complementary r5.9.3')]:
    run=proof['native'][mode];image=run['driver_image'];data=Path(image['path']).read_bytes()
    assert image['passed'] and sha(data)==image['sha256']
    name='driver-'+mode+'-'+sha(data)[:16]+'.png';files[name]=data
    stats=run['render_probe']
    sections.append(f'<section><h2>{html.escape(label)}</h2><p>Поездка водителем: {run["driver_distance_m"]:.2f} м. '
        f'Скрытые экраны: {stats["hidden_monitor_captures"]} захватов за контрольный интервал. '
        f'Увеличенная панель: {stats["enlarged_panel_captures"]}; после возврата в кабину: {stats["resumed_driver_captures"]}.</p>'
        f'<a href="{name}"><img src="{name}" alt="Настоящий кадр из кабины Эйтана"></a></section>')
page='''<!doctype html><html lang="ru"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>EREZCRAFT · alpha.33 · проверка транспорта</title><style>
body{background:#142029;color:#d7e2de;font:17px/1.55 system-ui,sans-serif;margin:0 auto;padding:24px;max-width:1120px}h1,h2{color:#e3c889}section{margin:32px 0}img{width:100%;height:auto;border:1px solid #86734c}a{color:#91d4c9}p{max-width:900px}</style>
<h1>Транспорт · alpha.33</h1><p>31 октября 2026. Настоящие кадры Minecraft с DH, без обработки и генерации изображений.
Два отдельных сетевых запуска: TCP, активный UDP Sable, один водитель. Проверены езда, торможение, свет,
остановка фоновой съёмки скрытых экранов, увеличенная панель и возобновление изображения.</p>
<p>Детализация, текстуры, разрешение камер и физика сохранены. Проверка изображения отдельно подтверждает,
что непрозрачная панель кабины закрывает землю. Это контролируемые сцены, не испытание десяти реальных игроков.</p>
'''+''.join(sections)+'</html>'
files['index.html']=page.encode('utf-8')
remote='/var/www/erezcraft/public/verification/vehicle-render-alpha33'
rows={n:{'sha256':sha(b),'data':base64.b64encode(b).decode()} for n,b in files.items()}
code='''from pathlib import Path
import base64,hashlib,json,os
root=Path(REMOTE);assert root.parent==Path('/var/www/erezcraft/public/verification')
root.mkdir(exist_ok=True)
for name,row in ROWS.items():
 p=root/name;assert p.parent==root and not p.is_symlink()
 data=base64.b64decode(row['data']);assert hashlib.sha256(data).hexdigest()==row['sha256']
 if p.exists():assert p.read_bytes()==data,'Immutable verification media differs'
 else:
  with p.open('xb') as f:f.write(data)
  os.chmod(p,0o644)
print(json.dumps(dict(passed=True,files=len(ROWS))))
'''.replace('REMOTE',repr(remote)).replace('ROWS',repr(rows))
transport=['-i','C:/Users/Dimon/.ssh/erez_vps_193_148_59_26_ed25519','-o','IdentitiesOnly=yes',
    '-o','UserKnownHostsFile=C:/Users/Dimon/.ssh/known_hosts_erez_vps','-o','HostKeyAlias=193.148.59.26',
    '-o','StrictHostKeyChecking=yes','-o','BatchMode=yes','-o','ConnectTimeout=8']
r=subprocess.run(['ssh','-T',*transport,'root@193.148.59.26','python3','-'],input=code.encode(),capture_output=True,timeout=45)
assert r.returncode==0,r.stderr.decode(errors='replace')
url='https://files.erezcraft.com/verification/vehicle-render-alpha33/'
for name,data in files.items():
    with urllib.request.urlopen(url+name,timeout=30) as response:
        received=response.read();assert received==data
        if name.endswith('.png'):assert response.headers.get_content_type()=='image/png'
d=dict(passed=True,url=url+'index.html',sha256={n:sha(b) for n,b in files.items()},https_exact_bytes_verified=True,generated_images=False)
(stage/'public-proof.json').write_text(json.dumps(d,indent=2)+'\n',encoding='utf-8')
print(json.dumps(d))
