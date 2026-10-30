"""Publish only the authorized synthetic in-game recordings and their original posters."""
from pathlib import Path
import json,hashlib,base64,subprocess,urllib.request
ROOT=Path(__file__).resolve().parents[1];stage=ROOT/'.verification/skat-rudder-release'
items=[('eitan',ROOT/'.verification/eitan-drive-motion-shader/studioEitanDrive/driver-motion.mp4',ROOT/'.verification/eitan-drive-motion-shader/studioEitanDrive/driver-underway.png'),('skat',ROOT/'.verification/skat-motion-torque/studioSkat/driver-motion.mp4',ROOT/'.verification/skat-motion-torque/studioSkat/driver-underway.png')]
files={};records=[];base='https://files.erezcraft.com/verification/vehicle-motion-20261031/'
for name,video,poster in items:
 assert video.is_relative_to(ROOT/'.verification') and poster.is_relative_to(ROOT/'.verification')
 b=video.read_bytes();assert len(b)>100000
 digest=hashlib.sha256(b).hexdigest();filename=name+'-'+digest[:16]+'.mp4';files[filename]=b
 image=poster.read_bytes();png=name+'-'+hashlib.sha256(image).hexdigest()[:16]+'.png';files[png]=image
 records.append(dict(name=name,url=base+filename,poster=base+png,sha256=digest,bytes=len(b),original_source=str(video)))
html='<!doctype html><html lang="ru"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>EREZCRAFT — проверка техники</title><style>body{margin:24px auto;max-width:1200px;padding:0 16px;background:#12191c;color:#e8e0c7;font:17px system-ui}h1{font-size:26px}section{margin:28px 0;padding:16px;border:1px solid #927d54;border-radius:12px}video{display:block;width:100%;margin:12px 0}a{color:#80ccc5}p{line-height:1.5}</style><h1>Техника · alpha.30</h1><p>Настоящие записи из водительских кабин. Тестовые сцены с DH; запись до 30 кадров/с с реальными временами кадров.</p>'
for row in records:
 title='Эйтан · Complementary r5.9.3' if row['name']=='eitan' else 'Скат · нижнее море V6 · газ и повороты'
 html+='<section><h2>'+title+'</h2><video controls playsinline preload="metadata" poster="'+row['poster']+'" src="'+row['url']+'"></video><a href="'+row['url']+'">Открыть полную запись MP4</a></section>'
html+='<p>Физическое движение и управление проверены отдельно от частоты записи. Эти сцены не являются тестом нагрузки на десять игроков.</p></html>'
files['index.html']=html.encode('utf8')
payload={n:dict(sha256=hashlib.sha256(b).hexdigest(),data=base64.b64encode(b).decode()) for n,b in files.items()}
code="""from pathlib import Path
import json,base64,hashlib,os,shutil
root=Path('/var/www/erezcraft/public/verification/vehicle-motion-20261031');root.mkdir(parents=True,exist_ok=True)
rows=json.loads(PAYLOAD)
assert shutil.disk_usage(root).free>2*1024**3+sum(len(base64.b64decode(x['data'])) for x in rows.values())
for name,row in rows.items():
 assert '/' not in name and '..' not in name
 p=root/name;data=base64.b64decode(row['data']);assert hashlib.sha256(data).hexdigest()==row['sha256']
 if p.exists():assert hashlib.sha256(p.read_bytes()).hexdigest()==row['sha256'];continue
 tmp=p.with_suffix(p.suffix+'.uploading');tmp.write_bytes(data);tmp.chmod(0o644);os.replace(tmp,p)
print('Native vehicle videos and gallery published')
""".replace('PAYLOAD',repr(json.dumps(payload)))
args=['ssh','-T','-i','C:/Users/Dimon/.ssh/erez_vps_193_148_59_26_ed25519','-o','IdentitiesOnly=yes','-o','UserKnownHostsFile=C:/Users/Dimon/.ssh/known_hosts_erez_vps','-o','HostKeyAlias=193.148.59.26','-o','StrictHostKeyChecking=yes','-o','BatchMode=yes','root@193.148.59.26','python3','-']
r=subprocess.run(args,input=code.encode(),capture_output=True,timeout=120);assert r.returncode==0,r.stderr.decode()[-1000:]
for n,b in files.items():assert urllib.request.urlopen(base+n,timeout=30).read()==b
receipt=dict(passed=True,gallery=base+'index.html',videos=records,https_exact_bytes_verified=True,generated_frames=False)
(stage/'videos.json').write_text(json.dumps(receipt,indent=2)+'\n');print(json.dumps(receipt))
