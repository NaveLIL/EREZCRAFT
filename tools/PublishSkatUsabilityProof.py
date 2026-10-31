"""Publish original accepted Minecraft captures and mobile crew instructions."""
from pathlib import Path
import base64,hashlib,json,subprocess,urllib.request,html
ROOT=Path(__file__).resolve().parents[1];STAGE=ROOT/'.verification/skat-usability-release';proof=json.loads((STAGE/'native.json').read_text());delivery=json.loads((STAGE/'published.json').read_text())
assert proof['passed'] and proof['visual_gate_passed'] and delivery['sequence']==34 and delivery['public_https_verified']
sha=lambda b:hashlib.sha256(b).hexdigest();files={};sections=[]
titles={'workshop':'Носовая мастерская','fuel-location':'Уголь — рядом с дверями рубки','fuel-bunker':'Общий бункер обоих двигателей','cargo-loading':'Погрузочный люк: выбор ящика','workbench':'Верстак','stonecutter':'Камнерез','grindstone':'Ремонтное точило'}
for row in proof['screenshots']:
    data=Path(row['path']).read_bytes();assert sha(data)==row['sha256'];name=row['name']+'-'+row['sha256'][:16]+'.png';files[name]=data
    sections.append('<section><h2>'+html.escape(titles[row['name']])+'</h2><a href="'+name+'"><img src="'+name+'" loading="lazy"></a></section>')
page='''<!doctype html><html lang="ru"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Скат SK05 · alpha.34</title><style>body{background:#142029;color:#d7e2de;font:17px/1.6 system-ui,sans-serif;margin:auto;padding:24px;max-width:1120px}h1,h2{color:#e3c889}section{margin:32px 0}img{width:100%;height:auto;border:1px solid #86734c}a{color:#91d4c9}li{margin:12px 0}</style>
<h1>«Скат» SK05 · alpha.34</h1><p>Настоящие игровые кадры без ночного зрения. Изображение открывается в полном размере по нажатию.</p>
<ul><li>Уголь загружается через табличку «УГОЛЬ» на задней наружной стенке рубки. Оба двигателя получают топливо из этого общего бункера.</li>
<li>Четыре палубных люка открывают выбор ящиков трюма. Спуск людей — через кормовой люк с кнопкой «ТРЮМ».</li>
<li>Два палубных ящика тоже работают. У дверей есть кнопки с обеих сторон. При наведении появляется подсказка ПКМ.</li>
<li>В носу работают верстак, точило и камнерез. Между ними оставлен проход.</li></ul>
<p>Проверены крафт, ремонт, камнерез, перенос угля, загрузочные порты, двери и люк. После полного перезапуска сохранены судно, UUID всех 26 хранилищ и контрольный груз. Это изолированная игровая проверка с DH; ёмкость сервера на десять экипажей этим не измерялась.</p>
'''+''.join(sections)+'</html>'
files['index.html']=page.encode('utf8');remote='/var/www/erezcraft/public/verification/skat-sk05-alpha34'
rows={n:dict(sha256=sha(b),data=base64.b64encode(b).decode()) for n,b in files.items()}
code="""from pathlib import Path
import base64,hashlib,json,os
root=Path(REMOTE);root.mkdir(parents=True,exist_ok=True)
for name,row in ROWS.items():
 p=root/name;assert p.parent==root and not p.is_symlink();data=base64.b64decode(row['data']);assert hashlib.sha256(data).hexdigest()==row['sha256']
 if p.exists():assert p.read_bytes()==data,'Immutable proof differs'
 else:p.write_bytes(data);p.chmod(0o644)
print(json.dumps(dict(passed=True,files=len(ROWS))))
""".replace('REMOTE',repr(remote)).replace('ROWS',repr(rows))
transport=['-i','C:/Users/Dimon/.ssh/erez_vps_193_148_59_26_ed25519','-o','IdentitiesOnly=yes','-o','UserKnownHostsFile=C:/Users/Dimon/.ssh/known_hosts_erez_vps','-o','HostKeyAlias=193.148.59.26','-o','StrictHostKeyChecking=yes','-o','BatchMode=yes']
r=subprocess.run(['ssh','-T',*transport,'root@193.148.59.26','python3','-'],input=code.encode(),capture_output=True,timeout=60);assert r.returncode==0,r.stderr[-1000:]
url='https://files.erezcraft.com/verification/skat-sk05-alpha34/'
for name,data in files.items():assert urllib.request.urlopen(url+name,timeout=30).read()==data
report=dict(passed=True,url=url+'index.html',files=len(files),unmodified_native_captures=True)
(STAGE/'public-proof.json').write_text(json.dumps(report,indent=2)+'\n');print(json.dumps(report))
