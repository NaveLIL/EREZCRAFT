"""Write final receipts and a small public verification page. Never publishes audio."""
from pathlib import Path
import json,hashlib,base64
from relay import remote
root=Path(__file__).resolve().parents[2];stage=root/'.verification/radio-continuity-release';probe=root/'.verification/radio-continuity-r1'
load=lambda p:json.loads(p.read_text('utf8'))
report=load(stage/'acceptance.json')
for key,name in [('delivery','delivery.json'),('publication','published.json'),('deployment','server-deployed.json')]:
 report[key]=load(stage/name);assert report[key].get('passed',report[key].get('public_https_verified'))
report['relay']=load(probe/'relay.json');report['dns_refresh_check']=load(probe/'dns-refresh-station2.json')
assert report['dns_refresh_check']['steadyUnderflows']==0 and report['dns_refresh_check']['connections']==1
(root/'docs/verification/RADIO_CONTINUITY.json').write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n','utf8')
note='> 31.10.2026: опубликована **alpha.40 / sequence40**, core **preview.145-radio-continuity**, UI0.4.1 прежний. Заикание радио воспроизведено внутри основного контейнера: прямой CDN зависал после короткого фрагмента. Два фиксированных эфира идут через VPS сайта; обе станции по120с: 1 соединение, 0 недозаполнений. Буфер/повторные подключения, cold dedicated с DH и HTTPS Installer39→40/ремонт/повтор PASS. Основной сервер штатно сохранён/перезапущен: healthy/69JAR/20TPS; клиент81JAR/91файл/89 прежних. Миры и настройки не заменялись, резервных копий нет. Круг VPS→дом→VPS обозначен и принят для этой проверки; субъективное прослушивание владельцем остаётся открытым. Следующая публикация sequence>40. [Отчёт](LINK), [публичная проверка](https://files.erezcraft.com/verification/radio-continuity-alpha40/index.html).\n\n'
for name,link in [('README.md','docs/RADIO_CONTINUITY.md'),('docs/HANDOFF.md','RADIO_CONTINUITY.md'),('docs/progress/AUTONOMOUS.md','../RADIO_CONTINUITY.md')]:
 p=root/name;text=p.read_text('utf8');n=note.replace('LINK',link)
 if not text.startswith(n):p.write_text(n+text,'utf8')
html='''<!doctype html><html lang="ru"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>EREZCRAFT · Радио alpha.40</title>
<style>body{margin:0;background:#10161b;color:#dce5e9;font:17px/1.6 system-ui}main{max-width:850px;margin:6vh auto;padding:24px}h1{font-size:clamp(28px,6vw,46px);line-height:1.15}small{color:#9cc3cf}table{border-collapse:collapse;width:100%;font-size:15px}td,th{text-align:left;border-bottom:1px solid #33444e;padding:12px 8px}a{color:#9cc3cf}strong{color:#e4d09a}.card{padding:22px;border:1px solid #40525e;background:#182127;margin:24px 0}</style>
<main><small>EREZ Dev · 31.10.2026</small><h1>Непрерывный радиоэфир</h1><p><strong>Alpha.40 установлена на основной сервер.</strong> Исправлено получение эфира для «Эйтана» и «Ската» через Simple Voice Chat.</p>
<div class="card"><table><tr><th>Проверка на игровом сервере</th><th>Результат</th></tr><tr><td>Прежний прямой маршрут, 20 с</td><td>5 соединений, 775 пустых/неполных кадров из 1000</td></tr><tr><td>Galgalatz, новый маршрут, 120 с</td><td>1 соединение, 0 недозаполнений</td></tr><tr><td>Galei Tzahal, новый маршрут, 120 с</td><td>1 соединение, 0 недозаполнений</td></tr><tr><td>Запуск основного сервера</td><td>Healthy · DH · 20 TPS</td></tr></table></div>
<p>Поток передаёт VPS сайта <b>files.erezcraft.com</b>. Полный маршрут: станция → VPS → домашний Minecraft/SVC → VPS → игроки. Общих источников максимум два; музыка на диск не записывается.</p><p>Есть секундный стартовый запас звука и ограниченный трёхсекундный буфер. Закрытие радио не ждёт сеть. Управление магнитолой, личная громкость и обычный голосовой чат сохранены.</p>
<p>Проверены запуск с прежними машинами, сохранение станций и настоящая HTTPS-установка 39→40, ремонт и повтор. Геометрия, движение, камеры, SVC-пакеты и интерфейс побайтно прежние. Пользовательские миры и настройки не перезаписывались.</p><p><strong>Остаётся: прослушивание владельцем на основном сервере.</strong> Числа выше относятся к получению и декодированию эфира с частотой 50 кадров/с; повторного графического клиента и теста десяти игроков здесь не было.</p>
<p><a href="RADIO_CONTINUITY.md">Подробный отчёт</a> · <a href="RADIO_CONTINUITY.json">Машинные квитанции</a></p></main></html>'''
files={'index.html':html.encode(),'RADIO_CONTINUITY.md':(root/'docs/RADIO_CONTINUITY.md').read_bytes(),'RADIO_CONTINUITY.json':(root/'docs/verification/RADIO_CONTINUITY.json').read_bytes()}
rows={n:dict(data=base64.b64encode(b).decode(),sha256=hashlib.sha256(b).hexdigest()) for n,b in files.items()}
code=r'''from pathlib import Path
import base64,hashlib,json,os
root=Path('/var/www/erezcraft/public/verification/radio-continuity-alpha40');assert root.parent==Path('/var/www/erezcraft/public/verification') and not root.is_symlink()
root.mkdir(exist_ok=True)
for name,row in ROWS.items():
 p=root/name;assert p.parent==root and not p.is_symlink();b=base64.b64decode(row['data']);assert hashlib.sha256(b).hexdigest()==row['sha256']
 if p.exists():assert p.read_bytes()==b,'Verification receipt is immutable'
 else:p.write_bytes(b);p.chmod(0o644)
print('RADIO_CONTINUITY_PUBLIC_RECEIPTS_READY')
'''.replace('ROWS',repr(rows))
print(remote(code))
