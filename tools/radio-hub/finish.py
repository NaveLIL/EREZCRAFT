"""Final live health, signed-delivery receipts and public verification page."""
from pathlib import Path
import json,hashlib,subprocess,sys,base64
root=Path(__file__).resolve().parents[2];stage=root/'.verification/direct-radio-release';sys.path.insert(0,str(root/'tools/vehicle-audio'));from relay import remote
load=lambda p:json.loads(p.read_text('utf8'))
report=load(stage/'acceptance.json');report['publication']=load(stage/'published.json');report['delivery']=load(stage/'delivery.json')
assert report['passed'] and report['delivery']['passed'] and report['publication']['sequence']==41 and report['publication']['public_https_verified']
code=r'''from pathlib import Path
import subprocess,json,hashlib,re
root=Path('/opt/minecraft/erezcraft');name='erezcraft-minecraft-1';mods=root/'data/mods'
r=lambda s:re.sub(r'\x1b\[[0-9;]*m','',subprocess.check_output(['docker','exec',name,'rcon-cli',s],text=True)).strip()
state=json.loads(subprocess.check_output(['docker','inspect','--format','{{json .State}}',name],text=True));assert state['Running'] and state['Health']['Status']=='healthy'
cores=list(mods.glob('interstice-*.jar'));assert len(cores)==1 and hashlib.sha256(cores[0].read_bytes()).hexdigest()=='021b494829adf04e7c2e287b34108d048973e945ac87e068b1efc12b05d11b01'
assert len(list(mods.glob('*.jar')))==69
print(json.dumps(dict(passed=True,healthy=True,core145_unchanged=True,server_jars=69,started_at=state['StartedAt'],players_online=int(re.search(r'There are (\d+)',r('list')).group(1)),tps=r('neoforge tps'),radio=json.loads(r('erezradio')),minecraft_restart_by_this_release=False)))
'''
r=subprocess.run(['ssh','-T','-o','BatchMode=yes','-o','ConnectTimeout=8','minecraft','python3','-'],input=code,text=True,capture_output=True,timeout=30);assert r.returncode==0,r.stderr;report['main_server']=json.loads(r.stdout)
hub=load(root/'.verification/direct-radio-r1/hub.json');report['radio_service_revision']=hub.get('revision',1)
report['jitter_recovery']=load(root/'.verification/direct-radio-r1/jitter-r2.json')
code=r'''from pathlib import Path
import subprocess,json,urllib.request,shutil,hashlib
assert subprocess.check_output(['systemctl','is-active','erezcraft-radio'],text=True).strip()=='active'
assert hashlib.sha256(Path('/opt/erezcraft-radio/rREV/erez-radio-hub-rREV.jar').read_bytes()).hexdigest()==EXPECTED
free=shutil.disk_usage('/var/www/erezcraft/public').free;assert free>2*1024**3
print(json.dumps(dict(passed=True,service_active=True,service_sha256=EXPECTED,disk_free_bytes=free,health=json.loads(urllib.request.urlopen('http://127.0.0.1:8766/health').read()),audio_recorded=False)))
'''.replace('rREV','r'+str(hub.get('revision',1))).replace('EXPECTED',repr(hub['sha256']))
report['vps_final']=json.loads(remote(code));report['owner_listening_after_update']='open'
(root/'docs/verification/DIRECT_RADIO.json').write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n','utf8')
note='> 31.10.2026: опубликована **alpha.41 / sequence41**, UI **0.5.0**. Общий эфир идёт **станция → VPS сайта → игрок**, через клиентские аудиоканалы SVC; домашний сервер синхронизирует только управление. Два120с TLS-прогона без пропусков/поздних кадров; парные слушатели синхронны. На VPS10 слушателей/2 кодера: около134МБ/11,81% одного ядра. Два полных native-клиента с DH: Эйтан/Скат, станции/громкость/радиус/reload/ход PASS, домашних декодеров0. Installer40→41/ремонт/повтор PASS; основной сервер healthy/69JAR/core145 **без перезапуска**,89 файлов прежние. Миры/настройки сохранены, резервных копий нет. Для новой доставки нужен полный перезапуск Minecraft через лаунчер. Субъективное прослушивание владельцем открыто; это не capacity10 Minecraft. Следующая публикация sequence>41. [Отчёт](LINK), [публичная проверка](https://files.erezcraft.com/verification/direct-radio-alpha41-r2/index.html).\n\n'
for name,link in [('README.md','docs/DIRECT_RADIO.md'),('docs/HANDOFF.md','DIRECT_RADIO.md'),('docs/progress/AUTONOMOUS.md','../DIRECT_RADIO.md')]:
 p=root/name;s=p.read_text('utf8');n=note.replace('LINK',link)
 if not s.startswith(n):
  if 'alpha.41 / sequence41' in s.split('\n\n',1)[0]:s=s.split('\n\n',1)[1]
  p.write_text(n+s,'utf8')
html='''<!doctype html><html lang="ru"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>EREZCRAFT · Прямой радиоэфир alpha.41</title>
<style>body{margin:0;background:#10161b;color:#dce5e9;font:17px/1.6 system-ui}main{max-width:850px;margin:6vh auto;padding:24px}h1{font-size:clamp(28px,6vw,46px);line-height:1.15}small,a{color:#9cc3cf}strong{color:#e4d09a}table{border-collapse:collapse;width:100%;font-size:15px}td,th{text-align:left;border-bottom:1px solid #33444e;padding:12px 8px}.card{padding:22px;border:1px solid #40525e;background:#182127;margin:24px 0}</style><main><small>EREZ Dev · 31.10.2026</small><h1>Общий эфир напрямую с VPS</h1><p><strong>Alpha.41 опубликована.</strong> Полностью закрой Minecraft и запусти его через лаунчер с обновлением. В радио появится подпись «Общий эфир — напрямую с VPS».</p><div class="card"><b>Станция → VPS сайта → игрок</b><p>Домашний Minecraft управляет магнитолой, аудио через него не проходит. Обычная речь и микрофон продолжают работать через Simple Voice Chat. Радио использует его клиентские аудиоканалы.</p></div>
<table><tr><th>Проверка</th><th>Результат</th></tr><tr><td>Обе станции, по120 секунд</td><td>0 пропусков · 0 поздних кадров · по1 соединению</td></tr><tr><td>Два слушателя одной станции</td><td>Одинаковый источник, синхронные кадры</td></tr><tr><td>10 слушателей на VPS</td><td>2 общих кодера · около134МБ · 12% одного ядра</td></tr><tr><td>Полные клиенты с DH</td><td>Эйтан и Скат: станции, громкость, выключение, ход</td></tr><tr><td>Пауза сервиса350мс, revision2</td><td>2 слушателя · 0 пропусков · синхронность сохранена</td></tr><tr><td>Основной игровой сервер</td><td>Healthy · core145 прежний · без перезапуска</td></tr><tr><td>Лаунчер40→41</td><td>Установка, ремонт и повтор проверены</td></tr></table>
<p>Внутри звук по центру; снаружи — от машины, в пределах24м. Включение занимает около2–3 секунд для соединения и запаса звука. Миры и пользовательские настройки не заменялись.</p><p><strong>Окончательная проверка слухом владельца остаётся открытой.</strong> Это результаты конкретных испытаний, не гарантия для любых сетевых пауз и не нагрузочный тест десяти игроков Minecraft.</p><p><a href="DIRECT_RADIO.md">Подробный отчёт</a> · <a href="DIRECT_RADIO.json">Машинные квитанции</a></p></main></html>'''
files={'index.html':html.encode(),'DIRECT_RADIO.md':(root/'docs/DIRECT_RADIO.md').read_bytes(),'DIRECT_RADIO.json':(root/'docs/verification/DIRECT_RADIO.json').read_bytes()}
rows={n:dict(data=base64.b64encode(b).decode(),sha256=hashlib.sha256(b).hexdigest()) for n,b in files.items()}
code=r'''from pathlib import Path
import base64,hashlib,shutil
root=Path('/var/www/erezcraft/public/verification/direct-radio-alpha41-r2');assert root.parent==Path('/var/www/erezcraft/public/verification') and not root.is_symlink();root.mkdir(exist_ok=True)
assert shutil.disk_usage(root).free>2*1024**3+sum(len(base64.b64decode(r['data'])) for r in ROWS.values())
for name,row in ROWS.items():
 p=root/name;assert p.parent==root and not p.is_symlink();b=base64.b64decode(row['data']);assert hashlib.sha256(b).hexdigest()==row['sha256']
 if p.exists():assert p.read_bytes()==b,'Verification receipt is immutable'
 else:p.write_bytes(b);p.chmod(0o644)
print('DIRECT_RADIO_PUBLIC_RECEIPTS_READY')
'''.replace('ROWS',repr(rows))
print(remote(code));print(json.dumps(report['main_server']))
