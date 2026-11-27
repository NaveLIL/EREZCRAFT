"""Write the final release report only after real HTTPS promotion and live repeat."""
from pathlib import Path
import datetime,json
R=Path(__file__).resolve().parents[2];S=R/'.verification/ntm-r1'
load=lambda p:json.loads(p.read_text(encoding='utf-8'))
a=load(R/'docs/verification/NTM_ACCEPTANCE.json');pub=load(S/'published47.json');delivery=load(S/'delivery47.json');server=load(S/'server47-deployed.json');launcher=load(S/'launcher-release/published.json');candidate=load(S/'release47-candidate.json')
assert a['release_ready'] and pub['passed'] and delivery['passed'] and delivery['live_catalog_verified'] and server['passed'] and launcher['passed']
auto_update=load(S/'launcher-release/auto-update.json');assert auto_update['passed'] and auto_update['from']=='0.4.11' and auto_update['to']=='0.4.12'
properties=load(S/'server-properties-header47.json');assert properties['passed'] and properties['all_other_bytes_identical']
coverage=a['evidence']['radius500_full']['corrected_production_log_coverage'];assert coverage['passed'] and coverage['timezone'].split()[-1]=='+0500'
full=a['evidence']['radius500_full']['report'];pair=a['evidence']['paired_blasts']['report'];nw=load(R/'.verification/ntm-native-r15/ntm-native-warm.json');nc=load(R/'.verification/ntm-native-r15/ntm-native-validation.json')
assert nw['passed'] and nc['passed'] and nc['cold']
blast=a['evidence']['native_repeated_bombs_profile']['report']
ms=lambda n:f'{n:.2f}'
text=f'''# NTM: интеграция и выпуск alpha.47

Опубликованы **alpha.47 / sequence47** и Windows-лаунчер **0.4.12 / updater13**.
Основной сервер прошёл проверку после атомарной остановки без игроков: **85 JAR**,
82 прежних серверных JAR сохранены. Клиент: **98 JAR / 117 управляемых файлов**, 108 прежних файлов сохранены.
Проверена настоящая подписанная HTTPS-доставка 46→47, ремонт повреждённого JAR и повтор без замен.
Для получения клиента нужен полный перезапуск Minecraft через лаунчер.

## Выбранный мод и поставка

[Исходная ссылка NTM](https://modrinth.com/mod/ntm) ведёт на Forge 1.7.10.
Для Minecraft 1.21.1 / NeoForge 21.1.252 выбран отдельный неофициальный порт:
[NTM: Decentralized Edition 1.0.0-beta.14](https://www.curseforge.com/minecraft/mc-mods/ntm-decentralized-edition/files/9434569),
исходники [cb1f3d28](https://github.com/SecretAgent12/NTM-Decentralized-Edition/tree/cb1f3d28c3bc11629a3bd96d128bde4ba639603f).
Это бета-версия upstream. Оригинальный JAR поставляется отдельным неизменённым файлом:
`{candidate['ntm']['sha256']}`.

Наш отдельный EREZ NTM Compatibility 0.1.0:
`{candidate['compat']['sha256']}`.
Это community addon EREZ Dev, не созданный SecretAgent12 и не аффилированный с NTM: DE.
Клиентский Colorwheel 1.3.2 сохраняет ускоренный Flywheel при включённых шейдерах.
Полные исходники, лицензии и атрибуция upstream и нашего дополнения доступны по ссылкам
из `config/erezcraft-notices/ntm.txt`. Исходный код и медиа upstream сохраняют свои лицензии.

## Исправления

- На Xeon E5-2667 v2 без аппаратной FMA горячие вызовы JDK использовали дорогую программную арифметику.
  Добавлены точные скалярные вычисления с возвратом к JDK на пограничных случаях.
  Побитно проверены 12 203 375 случаев на ПК и 64 375 на настоящем сервере.
- Убраны временные векторные объекты из распада радиации на процессорах без FMA.
  Проверены 3 642 800 элементов и 400 000 масок на каждой из двух платформ.
  Микробенчмарк отдельных вычислений не выдаётся за ускорение всей игры.
- MK5-проверки видимости запрашивают недостающие чанки ограниченной очередью и повторяют луч после загрузки.
  Пока местность неизвестна, она экранирует луч. Реальных блоков-заглушек в мире нет.
  Загруженные лучи, урон, огонь и импульс сравнены с upstream; Sable-пересечения сохранены.
- Проверки радиационного экранирования используют действительно готовый FULL-чанк,
  исключая синхронное ожидание ещё загружающейся местности.
- Исправлена инверсия очереди осадков: два удерживаемых снимка ждали соседей,
  запросы которых стояли после тысяч обычных запросов. Нужные для публикации соседи получают приоритет;
  устаревшие запросы уже опубликованных чанков отбрасываются.
  В контрольном прогоне было 0 опубликованных порций при 1490 удерживаемых чанках.
  Финальный большой прогон начал публикацию с **{full['first_fallout_publication_tickets']}** загрузочными билетами.
- Добавлены проверки OPAC для пакетного разрушения и прямого ядерного урона.
  У построек Sable защита учитывает физическую позицию, включая разрушение, осадки и импульс.
  Радиация остаётся игровой опасностью; это не универсальная проверка каждого оружия NTM.
- После клиентского baking освобождается избыточный исходный кэш моделей NTM.
- В core156 Hummer/Eitan публикуют цельные неизменяемые снимки коллизий.
  Устранена воспроизведённая гонка между анимацией механизмов и фоновым построением геометрии.
  Сохранены 6767 остальных записей JAR, модели, PNG, геометрия и сетевые форматы.
  Пройден тест двух миллионов конкурентных чтений и холодный тест четырёх сохранённых машин.

## Настройки

`hbm-content.toml`: `[foreign_mods] enabled=false` сохраняет рецепты прежних модов.
Настоящий RecipeManager подтвердил исходный рецепт цифрового шахтёра Mekanism.

`hbm-runtime.toml`: MK5 algorithm2, бюджет8мс, 8 чанков в загрузке, один вычислительный поток.
Это бюджет отдельной операции, а не жёсткий предел всего серверного тика.
Размеры кратеров, разрушение и радиация сохранены. Серверный generational ZGC остался прежним.

Windows-лаунчер использует G1; автоматический подбор отдельно учитывает свободную физическую память
и системный commit, оставляя запас нативным ресурсам. Полная сцена техники с NTM и reload прошла на7GiB.
Прогон на6GiB упирался в заполненный heap и зависал на последнем reload; это не названо подтверждённым OOM.
Сохранённый ручной лимит и выбор пользователя сохраняются. Для других платформ прежний GC оставлен.
Пройдены 71 core-проверка, Svelte без ошибок, настоящий production boot и два запуска настроек через IPC.
Настоящее автоматическое обновление Windows-лаунчера 0.4.11→0.4.12 завершилось с подтверждением запуска нового бинарника.

## Проверки на настоящем клиенте

Полный профиль содержит DH, Sodium, Iris, Create, Sable, социальные моды и новые JAR.
Фикстуры добавляют один служебный JAR; в релиз он не входит.
R13: движение Hummer около95м и RD01 около63м, механизмы, три машины в кадре,
Complementary on/off, полные перезагрузки ресурсов и холодное сохранение прошли.
Проверены конкурентные снимки Hummer/Eitan; скрытой CCL-ошибки рендера после исправления нет.

R15 с точным финальным дополнением: настоящие ZIRNOX, переработчик, большая модель Soyuz,
открытие GUI обычным игровым пакетом и вращающийся пятиблочный механизм Create.
Проверены движение контрапции и рабочие backends `flywheel:indirect` / `colorwheel:indirect`,
ресурсы и повторный холодный запуск. Примеры p50/p95 времени кадра:

| Сцена R15 | Тёплый запуск, мс | Холодный запуск, мс |
|---|---:|---:|
| NTM + Create, Sodium | {ms(nw['machines_sodium']['p50_ms'])} / {ms(nw['machines_sodium']['p95_ms'])} | {ms(nc['machines_sodium']['p50_ms'])} / {ms(nc['machines_sodium']['p95_ms'])} |
| Та же сцена, Complementary | {ms(nw['machines_complementary']['p50_ms'])} / {ms(nw['machines_complementary']['p95_ms'])} | {ms(nc['machines_complementary']['p50_ms'])} / {ms(nc['machines_complementary']['p95_ms'])} |

Это подготовленные сцены, а не прохождение Survival или замер FPS на любом ПК.
Звуковые настройки наследовались чтением из профиля владельца; хеш его options.txt после тестов совпал.
Приложения владельца не закрывались. Две тяжёлые игровые JVM на ПК одновременно не запускались.

R18: две настоящие Little Boy с пятью исходными компонентами, включая повторный взрыв
вне точки появления мира. В обоих случаях завершились MK5 и все осадки, ссылки пула освободились;
проверены реальные облака с Complementary и без шейдеров. Разрешение диагностической сцены1280×800.
При первом взрыве с Complementary p95/max —
**{blast['first_explosion_complementary']['p95_ms']:.2f}/{blast['first_explosion_complementary']['max_ms']:.2f}мс**,
при повторном — **{blast['repeat_explosion_complementary']['p95_ms']:.2f}/{blast['repeat_explosion_complementary']['max_ms']:.2f}мс**.
JFR связывает длинный первый кадр с компиляцией прозрачного OIT-шейдера Colorwheel на потоке отрисовки.
В более раннем R16 максимум достиг3020мс. Эта разовая пауза полностью не устранена;
эффекты ядерного взрыва нельзя называть свободными от задержек. Детализация и визуальные эффекты сохранены.

R21 отдельно подключён по настоящему TCP к dedicated-серверу с теми же релизными JAR.
Проверены конфигурационный handshake NeoForge, декодирование чанков и NTM block entity,
открытие двух настоящих меню, получение топлива из серверного слота и возврат,
вывод сахара после реальной переработки. Это не встроенное локальное соединение одиночной игры.
Локальный канал привязан к127.0.0.1; удалённая сторона через SSH и docker exec обращается
к localhost одноразового контейнера, включая UDP Sable. Публичный порт и учётные данные игроков не использованы.
Первые стенды с недоступным Docker-пробросом не засчитаны. Firewall основного сервера не менялся.

## Dedicated и нагрузка

Все серверные миры тестов созданы заново с seed20261105, без игровых учётных данных и публикации портов.
На настоящем домашнем хосте использована прежняя серверная сборка с заменой core,
добавлением NTM, дополнения и служебной фикстуры.
Проверены топливо, нагрев, пар и остановка реактора; переработчик действительно расходует яблоки/энергию
и получает сахар. Охлаждение подаётся фикстурой, выход пара разгружается: это не полная Survival-электростанция.
Проверены защищённый сундук с семью алмазами, существо при изолированном blast-уроне/огне без радиации,
обычное разрушение вне привата,
осадки, сохранение машин, износ топлива, поля радиации и приваты после холодного запуска.
Естественные руды найдены в палитрах сохранённых обычных чанков.

Два одновременных MK5 радиус120 с радиацией и осадками: **{pair['elapsed_seconds']:.1f}с**,
p50/p95/максимум измеренного Pre→Post: **{pair['tick_event_p50_ms']:.2f} / {pair['tick_event_p95_ms']:.2f} / {pair['tick_event_max_ms']:.2f}мс**.
MK5 радиус500 с полными осадками: **{full['elapsed_seconds']:.1f}с**,
**{full['tick_event_p50_ms']:.2f} / {full['tick_event_p95_ms']:.2f} / {full['tick_event_max_ms']:.2f}мс**.
В обоих финальных прогонах операции завершились, сущности и ссылки пула освободились,
защищённый инвентарь сохранился. Оригинальное облучение MK5 подтверждено дозой
на живом тестовом существе без искусственного добавления радиации. Фоновое поле
в выбранной воздушной точке может быть нулевым; его положительность не используется как критерий.
Параметры естественного распада120с и заражения сохранены.
Приват не даёт иммунитета к радиации: живой дозиметр в защищённой зоне получил2500RAD.
Защиту блоков/инвентаря и отдельного blast-урона нельзя описывать как универсальную защиту от всего оружия и угроз NTM.
Все19476 чанков большого задания осадков обработаны. Это не гарантия20TPS при взрыве.
Остановленные защитным монитором и незавершённые диагностические прогоны не засчитаны как PASS.
После обновления Windows не сохранились квитанция непрерывного минимума памяти и подробная трасса full5.
Они не восстановлены предположениями: итог проверен по исходному отчёту с прямой проверкой pending0/failureNull
каждого задания, чистому exit0/OOM=false контейнера и {coverage['production_log_lines_in_interval']} строкам журналов основного сервера за тестовый интервал.
Время журналов пересчитано из UTC+05:00 в UTC; прежняя ошибочная трактовка179 строк как UTC заменена отдельной квитанцией.
Основа во время этого прогона не перезапускалась, входов игроков в интервале не было.

V6 отдельно сравнена с базой: 9 настоящих FULL-чанков, 589824 позиции и все биомы совпали;
блоков NTM в сравнении нет. Исходный NTM JAR и worldgen Междуморья сохранены.

## Выпуск и пределы проверки

Сервер остановлен командой `execute unless entity @a run stop` после сохранения.
При замене JAR файл level.dat сохранил хеш; сохранены OP, допуск, параметры сервера,
экономический мост и настройки. Миры не заменялись, копии миров не создавались.
Minecraft обновил только комментарий с датой в server.properties: подстановка прежнего заголовка
восстановила исходный SHA256; все остальные байты, включая параметры, совпали.
Публичный каталог переведён на47 после health-проверки85JAR, подписанной HTTPS-доставки и обновления лаунчера.
Проверен повтор установки через уже опубликованный каталог без замен файлов.
Банк, кошельки и схема БД не менялись; тестовых публичных сообщений и настоящих денежных переводов не было.

Открыты:10 реальных игроков, длительный Survival, все производственные цепочки NTM,
полная матрица специального оружия и аварий реакторов, native macOS.
Большие взрывы остаются тяжёлыми операциями. Эти ограничения сохранены в критериях приёмки.

Доказательства: [приёмка](verification/NTM_ACCEPTANCE.json),
[выпуск](verification/NTM_RELEASE.json), [lock](../distribution/ntm-expansion.candidate.lock.json).
Инструменты: `tools/ntm/`; исходники дополнения: `integrations/ntm-compat/`.
'''
(R/'docs/NTM_INTEGRATION.md').write_text(text,encoding='utf-8')
core_record=dict(candidate['core'],runtime_verified=True,production_changed=True);compat_record=dict(candidate['compat'],status='published alpha47');ntm_record=dict(candidate['ntm'],status='unmodified upstream release published in alpha47')
release=dict(schema=1,passed=True,sequence=47,launcher=launcher,launcher_auto_update=auto_update,publication=pub,delivery=delivery,server=server,server_properties_header_proof=properties,corrected_production_log_coverage=coverage,core=core_record,compat=compat_record,ntm=ntm_record,source_offers=candidate['source_offers'],open=a['open'])
(R/'docs/verification/NTM_RELEASE.json').write_text(json.dumps(release,indent=2)+'\n',encoding='utf-8')
lock=dict(schema=2,status='published alpha.47 / sequence47',base_sequence=46,sequence=47,minecraft='1.21.1',neoforge='21.1.252',java_major=21,ntm=ntm_record,compatibility_addon=compat_record,core=core_record,client_jars=98,server_jars=85,managed_files=117,source_offers=candidate['source_offers'],publish_allowed=True,acceptance='docs/verification/NTM_ACCEPTANCE.json',release='docs/verification/NTM_RELEASE.json')
(R/'distribution/ntm-expansion.candidate.lock.json').write_text(json.dumps(lock,indent=2)+'\n',encoding='utf-8')
a.update(published=True,production_sequence=47,current_core=core_record,current_compat=compat_record);(R/'docs/verification/NTM_ACCEPTANCE.json').write_text(json.dumps(a,indent=2)+'\n',encoding='utf-8')
note='> 06.11.2026: опубликованы **alpha.47 / sequence47**, core156 и EREZ NTM Compatibility0.1.0, неизменённый NTM:DE beta14, клиентский Colorwheel1.3.2. Windows0.4.12/updater13: G1 и подбор памяти, ручной лимит сохранён. Native с DH/Create/NTM/Complementary/reload warm+cold и регрессия техники PASS; dedicated машины/приваты/холодное сохранение, Sable, два MK5×120 и полный500 с радиацией/осадками PASS. HTTPS Installer46→47/ремонт/повтор PASS. Основной сервер обновлён атомарно без игроков, healthy/85JAR/82 прежних; клиент98JAR/117файлов/108 прежних. Миры, настройки, OP, допуск и экономика сохранены; копий миров нет. Нужен полный перезапуск Minecraft через лаунчер. Capacity10/длительный Survival/все цепочки NTM/полная матрица оружия/macOS остаются открытыми. Большой взрыв не гарантирует20TPS. Следующая публикация sequence>47. Отчёт: `docs/NTM_INTEGRATION.md`.\n\n'
note=note.rstrip()+' Открыты первая компиляция OIT-шейдера (R18 max625/220мс, ранее3020мс) и отсутствие иммунитета к радиации в приватах. Windows агент не перезагружал. Делегирования и новых целей нет.\n\n'
for name in ['AGENTS.md','README.md','IMPLEMENTATION_ROADMAP.md','docs/HANDOFF.md','docs/progress/AUTONOMOUS.md']:
    p=R/name;previous=p.read_text(encoding='utf-8')
    if previous.startswith('> 06.11.2026, NTM night checkpoint:'):previous=previous.split('\n\n',1)[1]
    p.write_text(note+previous,encoding='utf-8')
print(json.dumps(dict(final_report_written=True,sequence=47,production_verified=True)))
