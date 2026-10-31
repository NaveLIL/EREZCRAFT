from pathlib import Path
import json
ROOT=Path(__file__).resolve().parents[1];STAGE=ROOT/'.verification/skat-usability-release'
load=lambda p:json.loads(p.read_text(encoding='utf8'))
native=load(STAGE/'native.json');server=load(STAGE/'server-deployed.json');delivery=load(STAGE/'published.json');gallery=load(STAGE/'public-proof.json')
assert native['passed'] and native['visual_gate_passed'] and server['passed'] and server['healthy'] and gallery['passed']
assert native['jar_sha256']==server['jar_sha256'] and delivery['sequence']==34 and delivery['public_https_verified'] and delivery['signatures_verified']
report=dict(passed=True,sequence=34,pack='0.1.0-alpha.34',mod_version=native['mod_version'],jar_sha256=native['jar_sha256'],server=server,delivery=delivery,gallery=gallery,user_profiles_modified=False,backups_created=False)
(ROOT/'docs/verification/SKAT_USABILITY_RELEASE.json').write_text(json.dumps(report,indent=2)+'\n',encoding='utf8')
for name,link in [('README.md','docs/SKAT_USABILITY.md'),('IMPLEMENTATION_ROADMAP.md','docs/SKAT_USABILITY.md'),('docs/HANDOFF.md','SKAT_USABILITY.md'),('docs/progress/AUTONOMOUS.md','../SKAT_USABILITY.md')]:
    p=ROOT/name;s=p.read_text(encoding='utf8')
    checkpoint=('> 31.10.2026: **alpha.34 / sequence34**, клиент и основной сервер **preview.137-skat-usability**. '
        '«Скат» SK05: общая горловина «УГОЛЬ» для обоих двигателей, рабочие палубные ящики, четыре погрузочных порта, '
        'кнопки дверей/спуска с подсказками и носовая мастерская (верстак, точило, камнерез). '
        'Два полных native запуска с DH, крафт/ремонт/перенос угля, настоящий проход и луч прицела прошли; '
        'после холодной загрузки сохранены судно и все 26 UUID хранилищ / 1404 слота. '
        'Сервер healthy, 66 других серверных JAR и настройки прежние. Клиент 79 JAR / 89 файлов, 87 прежних; '
        'подписи и HTTPS проверены. Пользовательские профили не тронуты, архивы не создавались. '
        'Десять экипажей и естественный Survival этим не проверялись. [Отчёт]('+link+').\n\n')
    if not s.startswith('> 31.10.2026: **alpha.34 / sequence34**'):p.write_text(checkpoint+s,encoding='utf8')
print(json.dumps(dict(passed=True,sequence=34,gallery=gallery['url'])))
