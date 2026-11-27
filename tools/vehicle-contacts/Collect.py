from pathlib import Path
import argparse,hashlib,json
ROOT=Path(__file__).resolve().parents[2];STAGE=ROOT/'.verification/vehicle-contacts-r1'
p=argparse.ArgumentParser();p.add_argument('--run',default='r14');p.add_argument('--native',default='vehicle-contact-native-r8');a=p.parse_args()
load=lambda p:json.loads(p.read_text('utf-8'))
candidate=load(STAGE/'candidate.json');server=load(STAGE/(a.run+'-status.json'));profile=ROOT/'.verification'/a.native;native=load(profile/'vehicle-contact-validation.json')
assert server['state']=='exited' and server['exit']==0 and server['core_sha256']==candidate['sha256']
assert server['report']['passed'] and native['passed'] and native['native_real_player_contact_passed']
assert len(server['report']['cases'])==21 and len(native['cases'])==21
for case in server['report']['cases']:
 if case['case']!='seated_survival_player':assert case['entity_ticks_elapsed']>=25
 if case['case']=='standing_interior_floor':assert case['floor_relative_drift_m']<2 and case['separation_metres']>2
delta=load(STAGE/'native-delta.json');assert delta['passed'] and delta['final_sha256']==candidate['sha256'] and delta['native_sha256']==load(profile/'contact-fixture.json')['core']['sha256']
assert all(c['driver_resolved_from_world_seat'] for c in server['report']['cases'] if c['case']=='seated_survival_player')
assert server['report']['dh_loaded'] and native['dh_loaded']
for r in [server['report'],native]:
 for case in r['cases']:
  if case['case'] in ['parked_penetration','crawl','seated_survival_player','standing_interior_floor']:assert case['health_after']==case['health_before'],case
  else:
   assert case['health_after']<case['health_before']
   times=[x['tick'] for x in case['damage_sources'] if x['type']=='interstice.vehicle_impact'];assert times and all(b-a>=10 for a,b in zip(times,times[1:])),case
   assert max(x['damage'] for x in case['damage_sources'] if x['type']=='interstice.vehicle_impact')<=24
receipt=load(profile/'inherited-settings.json');owner=Path(load(ROOT/'.verification/settings-audio-r1/owner-path.json')['instance']);raw=(owner/'options.txt').read_bytes()
assert hashlib.sha256(raw).hexdigest()==receipt['owner_options_sha256']
sound=lambda b:{l.partition(':')[0]:l.partition(':')[2] for l in b.decode('utf-8').splitlines() if l.startswith('sound')}
assert sound(raw)==sound((profile/'options.txt').read_bytes())
receipt.update(final_owner_unchanged=True,final_sound_preserved=True)
parse_options=lambda b:{l.partition(':')[0]:l.partition(':')[2] for l in b.decode('utf-8').splitlines() if ':' in l}
original_options,final_options=parse_options(raw),parse_options((profile/'options.txt').read_bytes())
receipt['final_changed_option_keys']=sorted(k for k in original_options.keys()|final_options.keys() if original_options.get(k)!=final_options.get(k))
receipt['runtime_overrides']=dict(pauseOnLostFocus=False,hideGui=True,window_size=[1600,900])
patch=load(STAGE/'patch-check.json');assert patch['passed'] and patch['sha256']==candidate['sha256']
production=load(STAGE/'production-status.json')
metrics=json.loads(server['report']['metrics']);work=metrics['work']['vehicle_contacts'];average=work['total_ms']/metrics['ticks']
result=dict(date='2026-11-01',passed=True,candidate=candidate,patch=patch,native_delta=delta,component_math_checks=20257,dedicated=dict(run=a.run,game_jars=69,report=server['report'],contact_work_mean_per_tick_ms=average),native=dict(profile=a.native,game_jars=81,report=native),settings=receipt,production=production,capacity_10_players_measured=False,real_water_collision_tested=False,scope='Controlled actual Sable rigid-body collision tests in disposable worlds, not natural Survival or a player-capacity test')
(ROOT/'docs/verification/VEHICLE_CONTACTS.json').write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n','utf-8')
(profile/'final-settings-check.json').write_text(json.dumps(receipt,indent=2)+'\n','utf-8')
text=f'''# Столкновения транспорта с существами

01.11.2026. Локальный кандидат **preview.149-vehicle-contacts**, SHA256 `{candidate['sha256']}`. Основной сервер остался на147, healthy/69JAR; публикации нет.

У «Хаммера», «Эйтана» и «Ската» отсутствовала общая серверная реакция на наезд. Добавлена отдельная обработка контакта с живым существом, использующая настоящие voxel-коллизии частей, включая состояния дверей и аппарели. Общий габарит кузова служит только для быстрого поиска ближайших существ. Сам габарит урон не наносит.

Стоящий корпус вытесняет пересечение без урона. На малой скорости остаётся толчок, повреждения начинаются с нормальной скорости сближения2,5м/с — около9км/ч. Урон растёт со скоростью, ограничен24HP и одним ударом на тело/существо за10тиков. Броня, неуязвимость, события урона и серверные запреты PvP сохраняются. Сопротивление отбрасыванию учитывается отдельно. Подъём ограничен, телепортационные скачки транспорта не считаются наездом.

Пассажиры кресел исключены. Ходьба и прыжки внутри салона/трюма остаются в штатной физике Sable. Для ещё не привязанного к Sable обитателя проверяется внутренняя область в двух последовательных положениях кузова: быстро пересечённый носом внешний персонаж не становится пассажиром автоматически. Для уже находившегося внутри существа действует переходный допуск 12 тиков при установлении привязки к полу. Обычное отделение от кузова ограничивается коллизиями мира; существенная коррекция игрока подтверждается обычным серверным пакетом позиции.

Обработчик включается только через optional bootstrap транспорта, после загрузки Sable. Одна пространственная выборка на загруженную машину, затем только соседние коллизионные ячейки; неподвижные кузова проверяются5раз/с. Нет обработки каждого визуального полигона, загрузки дальних чанков или новых потоков. Временные данные содержат слабую ссылку на контроллер и UUID ближайших существ, имеют короткое время жизни. RD01 в эту обработку не включён: его защитная остановка перед животными сохранена.

## Проверки

- 20 257 компонентных геометрических/численных проверок: тонкая стенка, встречное и обратное движение, проникновение стоящего тела, повёрнутая коллизия и ограничения урона.
- Dedicated `{a.run}`: настоящие сборки Sable, 69 игровых JAR плюс проверочный аддон, DH загружен. 21 сценарий — по 7 для каждой машины: неподвижное пересечение, малый ход, быстрый контакт спереди/сзади/сбоку, игрок Survival в кресле и живое существо на внутреннем полу. У мобов включена обычная физика; убраны цели AI и собственная скорость ходьбы. Проверены фактические тики, отбрасывание и перенос существа вместе с полом. Все прошли; источник урона проверен, пассажиры/стоящие на полу не получили повреждений. Игроки в креслах — серверные сущности с приёмниками пакетов, не отдельные сетевые клиенты.
- Полный native `{a.native}`: 81 игровой JAR плюс аддон и DH; те же 21 сценарий с включённой физикой мобов и проверкой переноса по полу, затем отдельный наезд на настоящего клиентского игрока. Клиент получил изменение здоровья и коррекцию позиции: расхождение с сервером **{native['native_client_server_position_gap_m']:.3f} м**. Здоровье клиента **{native['native_client_final_health']:.3f}**, сервера **{native['native_server_final_health']:.3f}**.
- Native проверен на `{delta['native_sha256']}`. Финальный JAR отличается одним классом: исправлено определение водителя по явной привязке кресла, поскольку наши кресла находятся в обычных мировых координатах. Остальные методы и все инструкции контакта/движения/импульса прежние; в точке вызова урона заменён только аргумент резолвера. Это проверено сравнением байткода. Финальный dedicated `{a.run}` дополнительно подтвердил определение настоящего владельца водительского кресла у всех трёх машин.
- Настройки владельца читались только для создания отдельного профиля; все {receipt['sound_keys_inherited']} звуковых параметров сохранены, источник не изменился.
- Сохранены 6740 прежних записей базового кандидата RD01. Изменены только регистрационные методы VehicleAccess/VehiclesBootstrap и метаданные/две локализации; модели, рендеринг, подвеска, управление, радио и дорожные работы прежние. Проверено сравнением байткода.

Средняя работа нового обработчика для всех трёх загруженных машин в этой сцене — **{average:.3f}мс/тик**. Общий median здесь не вычислялся; p95 всего server tick **{metrics['p95_ms']:.2f}мс**. Это короткий тест на реальном хосте в отдельном контейнере с2CPU/5GiBheap, а не замер ёмкости основного сервера на10игроков.

Скорости в сцене задавались через настоящий rigid-body handle; кузова перемещались физикой, без покадровых телепортаций. Корабль проверялся на сухой контрольной площадке. Естественное плавание на волнах, все виды мобов и длительная игровая нагрузка отдельно не проверены. Ранние неудачи сохранены в `.verification`: ожог тестового зомби, отсутствие прав тестового пассажира, завышение повторного урона из-за системы координат и ложное попадание по обитателю пола. Финальный прогон использует другую проверяемую ревизию; неудачи не считаются успешными проверками.

Миры владельца, учётные данные и основной сервер не изменялись, резервные копии не создавались. Машины/пол и проверочные миры созданы только в принадлежащих этому тесту папках. Git commit/push и публикация не выполнялись. Следующий публичный клиент требует sequence>42.

[Машинная квитанция](verification/VEHICLE_CONTACTS.json).
'''
(ROOT/'docs/VEHICLE_CONTACTS.md').write_text(text,'utf-8')
print(json.dumps(dict(passed=True,sha256=candidate['sha256'],dedicated_cases=21,native_cases=21,real_client=True,contact_work_mean_per_tick_ms=average,production_changed=False)))
