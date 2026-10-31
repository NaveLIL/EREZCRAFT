"""Phone-readable native screenshots; no rendered substitutes or image edits."""
from pathlib import Path
import json,hashlib,subprocess,shutil,html,urllib.request,uuid
ROOT=Path(__file__).resolve().parents[1];STAGE=ROOT/'.verification/avatar-pk03-release';ART=Path('D:/repos/Blender/creations/28_kizya_skin')
native=json.loads((STAGE/'native.json').read_text());assert native['passed'] and native['visual_gate_passed']
assert json.loads((STAGE/'published.json').read_text())['public_https_verified']
out=STAGE/'gallery';out.mkdir(exist_ok=True)
portrait=ROOT/'.verification/kizya-pk03-portrait-r3/studioKizya/screenshots';tcp=ROOT/'.verification/kizya-avatar-network-r4/studioAvatarNetwork/screenshots'
rows=[('before-2d.png',ART/'preview/native/kizya-vanilla-64-front.png','Раньше: обычный скин PK02'),('after-2d.png',portrait/'kizya-vanilla-64-front.png','PK03: отдельный пиксельный скин 64×64'),('after-2d-back.png',portrait/'kizya-vanilla-64-back.png','PK03: обычный скин сзади'),('after-3d.png',portrait/'kizya-bare-quarter.png','PK03: объёмная модель в Minecraft'),('after-3d-front.png',portrait/'kizya-bare-front.png','PK03: лицо и одежда'),('after-3d-back.png',portrait/'kizya-bare-back.png','PK03: волосы и вид сзади'),('armor.png',portrait/'kizya-realm-armor-front.png','Броня Междуморья'),('equipment.png',portrait/'kizya-elytra-backpacks.png','Элитры и снаряжение'),('shader.png',tcp/'avatar-tcp-front.png','Отдельный сервер: модель с Complementary'),('shader-back.png',tcp/'avatar-tcp-back.png','Отдельный сервер: вид сзади с Complementary')]
cards=[]
for name,source,title in rows:
 shutil.copyfile(source,out/name);cards.append(f'<figure><a href="{name}"><img loading="lazy" src="{name}" alt="{html.escape(title)}"></a><figcaption>{html.escape(title)} · <a href="{name}">Полный размер</a></figcaption></figure>')
for n in ['Kizya_Pink_PK03_slim_64x64.png','Kizya_Pink_PK03.cpmmodel','Kizya_Pink_PK03.cpmproject']:shutil.copyfile(ART/'exports'/n,out/n)
page='''<!doctype html><html lang="ru"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>kizya · PK03</title><style>
*{box-sizing:border-box}body{margin:0;background:#18191f;color:#f6edf2;font:17px/1.5 system-ui,sans-serif}main{max-width:1400px;margin:auto;padding:24px}h1{font-size:clamp(28px,5vw,48px);margin:0;color:#f5a5c5}p{max-width:900px}a{color:#fac09c}nav{display:flex;flex-wrap:wrap;gap:14px;margin:24px 0}nav a{padding:10px 16px;background:#34303b;border-radius:8px}.grid{display:grid;grid-template-columns:repeat(auto-fit,minmax(min(100%,520px),1fr));gap:22px}figure{margin:0;background:#25242e;border:1px solid #46404d;border-radius:12px;overflow:hidden}img{display:block;width:100%;height:auto}figcaption{padding:12px 16px}.note{color:#c4b9c7;font-size:15px}</style><main><h1>kizya · PK03</h1><p>Розовые волосы, белая блузка и розовый комбинезон сохранены. У обычного скина появились отдельная пиксельная прорисовка лица, тени одежды и контрастные детали. У 3D-модели исправлены прозрачные участки текстуры и наложения прядей.</p><nav><a href="after-2d.png">Новый 2D</a><a href="after-3d.png">Новый 3D</a><a download href="Kizya_Pink_PK03_slim_64x64.png">Скачать PNG</a><a download href="Kizya_Pink_PK03.cpmmodel">Модель CPM</a><a download href="Kizya_Pink_PK03.cpmproject">Проект CPM</a></nav><p class="note">Настоящие кадры Minecraft, без ретуши. Подготовленная тестовая сцена; это не вход в аккаунт kizya. Проверены DH, обычная графика, Complementary, броня, движение, элитры, перезагрузка ресурсов и передача модели по сети после перезапуска сервера. Поддержка включена в alpha.35; модель назначена только kizya.</p><div class="grid">'''+''.join(cards)+'</div></main></html>'
(out/'index.html').write_text(page,encoding='utf8')
transport=['-i','C:/Users/Dimon/.ssh/erez_vps_193_148_59_26_ed25519','-o','IdentitiesOnly=yes','-o','UserKnownHostsFile=C:/Users/Dimon/.ssh/known_hosts_erez_vps','-o','HostKeyAlias=193.148.59.26','-o','StrictHostKeyChecking=yes','-o','BatchMode=yes'];host='root@193.148.59.26'
remote='/var/www/erezcraft/incoming/avatar-proof-'+str(uuid.uuid4());target='/var/www/erezcraft/public/verification/kizya-pk03-alpha35'
r=subprocess.run(['ssh',*transport,host,'mkdir','-m','700',remote],capture_output=True);assert r.returncode==0
subprocess.run(['scp','-q',*transport,*map(str,out.iterdir()),host+':'+remote+'/'],check=True,timeout=60)
hashes={f.name:hashlib.sha256(f.read_bytes()).hexdigest() for f in out.iterdir()}
code='''from pathlib import Path
import hashlib,os
src=Path(SRC);dst=Path(DST);rows=ROWS
assert src.parent==Path('/var/www/erezcraft/incoming') and dst.parent==Path('/var/www/erezcraft/public/verification') and not dst.is_symlink()
for n,h in rows.items():assert hashlib.sha256((src/n).read_bytes()).hexdigest()==h
dst.mkdir(exist_ok=True)
for n in sorted(rows,key=lambda n:n=='index.html'):
 p=src/n;target=dst/n
 if target.exists():assert hashlib.sha256(target.read_bytes()).hexdigest()==rows[n]
 else:os.chmod(p,0o644);os.replace(p,target)
 if p.exists():p.unlink()
src.rmdir();print('Native avatar gallery published')
'''.replace('SRC',repr(remote)).replace('DST',repr(target)).replace('ROWS',repr(hashes))
r=subprocess.run(['ssh',*transport,host,'python3','-'],input=code,text=True,capture_output=True,timeout=30);assert r.returncode==0,r.stderr
base='https://files.erezcraft.com/verification/kizya-pk03-alpha35/'
for n,h in hashes.items():assert hashlib.sha256(urllib.request.urlopen(base+n,timeout=20).read()).hexdigest()==h
(STAGE/'gallery-published.json').write_text(json.dumps(dict(passed=True,url=base+'index.html',files=hashes,unmodified_native_screenshots=True),indent=2)+'\n',encoding='utf8');print(base+'index.html')
