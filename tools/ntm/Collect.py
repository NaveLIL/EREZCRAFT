"""Collect acceptance evidence. A server-only pass never turns into release approval."""
from pathlib import Path
import argparse,hashlib,json

ROOT=Path(__file__).resolve().parents[2];OUT=ROOT/'.verification/ntm-r1'
p=argparse.ArgumentParser();p.add_argument('--run',default='runtime12');a=p.parse_args()
load=lambda name:json.loads((OUT/name).read_text(encoding='utf-8'))
info=load('candidate.json');compat=load('compat-candidate.json');warm=load(a.run+'-warm.json');cold=load(a.run+'-cold.json')
assert warm['report']['passed'] and not warm['errors']
assert warm['state']=='exited' and warm['exit']==0 and not warm['oom']
receipt=load(a.run+'-cold-start.json')
assert receipt['cold_started'] and receipt['previous_state']=='exited' and receipt['previous_exit']==0 and not receipt['previous_oom']
assert receipt['warm_before_cold']==warm['report'] and not receipt['warm_errors']
assert cold['state']=='exited' and cold['exit']==0 and not cold['oom'] and cold['report']['passed'] and cold['report']['cold'] and not cold['errors']
assert hashlib.sha256(Path(compat['jar']).read_bytes()).hexdigest()==compat['sha256']
host=load(a.run+'-host.json');assert host['compat_sha256']==compat['sha256'] and host['ntm_sha256']==info['sha256'] and host['main_health']=='healthy'
assert host['production_jars_unchanged']==83
assert host['machine_cells']['-10,110,0']['block_entity']=='hbm:machine_shredder'
assert host['machine_cells']['0,110,0']['block_entity']=='hbm:zirnox'
cw=load('colorwheel-candidate.json');file=next(f for f in cw['files'] if f['primary'])
lock={'schema':1,'status':'candidate; NOT published or accepted as complete pack','base_sequence':46,'minecraft':'1.21.1','neoforge':'21.1.252','java_major':21,
      'ntm':info,'compatibility_addon':compat,'client_only_colorwheel':{'project':'colorwheel','version':cw['version_number'],'version_id':cw['id'],'filename':file['filename'],'url':file['url'],'sha512':file['hashes']['sha512']},
      'required_config':{'hbm-content.toml':{'foreign_mods.enabled':False},'hbm-runtime.toml':{'explosions.mk5_algorithm':2,'explosions.mk5_millis_per_tick':8,'explosions.chunks_in_flight':8,'explosions.max_threads':1}},
      'publish_allowed':False,'client_acceptance':'deferred by owner on 2026-11-05 after Windows commit-memory exhaustion'}
(ROOT/'distribution/ntm-expansion.candidate.lock.json').write_text(json.dumps(lock,indent=2)+'\n',encoding='utf-8')
proof={'schema':1,'release_ready':False,'production_changed':False,'base_sequence':46,'server_functional_passed':True,
       'server_run':a.run,'server_resources':'2 CPU quota / 5 GiB Java heap / 6 GiB container on actual Minecraft host; isolated world, network none',
       'warm':warm['report'],'cold':cold['report'],'fma_bits':load('fma-exact-check.json'),'fma_actual_host':load('fma-real-host.json'),
       'compatibility_sha256':compat['sha256'],'unmodified_ntm_sha256':info['sha256'],
       'warm_exit_verified_by_cold_start_guard':True,
       'final_profile':load(a.run+'-profile.json'),
       'source_sha256':{str(f.relative_to(ROOT)).replace('\\','/'):hashlib.sha256(f.read_bytes()).hexdigest() for directory in ['integrations/ntm-compat/src','tools/ntm'] for f in sorted((ROOT/directory).rglob('*')) if f.is_file() and f.suffix in ['.java','.py']},
       'real_host':host,'client_candidate':load('pack-candidate.json'),
       'open':['Complete native client with DH / Sodium / Iris / Colorwheel / shader on-off / menus / resource reload','Radius-500 and simultaneous detonations; one radius-120 job is not full capacity','Other explosion algorithms, specialty weapons, moving Sable builds and complete protection matrix','Full Survival reactor production chains, RBMK/PWR and meltdown integration','Existing V6 generation preservation and ten-player capacity']}
(ROOT/'docs/verification/NTM_ACCEPTANCE.json').write_text(json.dumps(proof,indent=2)+'\n',encoding='utf-8')
baseline=load('runtime2-warm.json')['report']['blast_samples'][1]
fma=load('runtime4-warm.json')['report']['blast_samples'][1]
big=warm['report'].get('large_blast',{})
large_text=(f"Проверен один MK5 радиуса 120 (штатный радиус Little Boy): {big['elapsed_seconds']:.2f} с до завершения, "
            f"интервал Pre→Post тика p50 {big['tick_event_p50_ms']:.2f} / p95 {big['tick_event_p95_ms']:.2f} / максимум {big['tick_event_max_ms']:.2f} мс. "
            "Рельеф меняется постепенно; паузы полностью не устранены. Это не целевой тест десяти игроков." if big else "Радиусы больше 32 в этом прогоне не проверялись.")
text=f'''# NTM: интеграция и серверная проверка

Состояние 05.11.2026: **кандидат, не публикация**. Основная сборка остаётся alpha.46 / sequence46.
Владелец после нехватки виртуальной памяти Windows поручил пока только серверные проверки.
Новые игровые клиенты на ПК не запускать до нового разрешения.

## Выбранная версия

По [присланной ссылке](https://modrinth.com/mod/ntm) находится оригинальный HBM для Forge 1.7.10.
Для нашей Minecraft 1.21.1 / NeoForge 21.1.252 проверяется [NTM: Decentralized Edition 1.0.0-beta.14](https://www.curseforge.com/minecraft/mc-mods/ntm-decentralized-edition/files/9434569).
Это отдельный неофициальный порт, а не запуск старого JAR через слой совместимости.
Исходники закреплены на [cb1f3d28](https://github.com/SecretAgent12/NTM-Decentralized-Edition/tree/cb1f3d28c3bc11629a3bd96d128bde4ba639603f).
Загруженный NTM JAR не изменён: SHA-256 `{info['sha256']}`.

## Что исправлено

- Отключена встроенная подмена чужих рецептов (`hbm-content.toml`, `[foreign_mods] enabled=false`).
  С исходными настройками NTM заменял рецепт цифрового шахтёра ошибочным `neoforge:never`.
  Настоящий RecipeManager теперь сохраняет прежний рецепт Mekanism.
- На реальном Xeon E5-2667 v2 нет аппаратного FMA. JFR показал BigDecimal в горячем расчёте радиации
  и ожидание этого расчёта серверным потоком. Отдельный EREZ NTM Compatibility ускоряет 4 скалярных
  FMA радиации и 10 FMA скалярного шума. Два безошибочных преобразования сохраняют остатки округления;
  быстрый результат принимается только внутри консервативной границы, остальные случаи считает JDK.
  На процессоре с FMA используется прежняя аппаратная операция. Частота симуляции и опасность радиации не снижены.
- Совпало **{proof['fma_bits']['bit_identical_cases']:,}** сравнений побитно на ПК и ещё
  **{proof['fma_actual_host']['bit_identical_cases']:,}** на настоящем сервере без FMA.
- Пакетные изменения рельефа сверяют актуальную конфигурацию OPAC перед публикацией секций.
  Защищённые изменения отменяются с сохранением штатного завершения задачи; отдельная проверка
  существ предотвращает прямой ядерный урон, поджигание и импульс в защищённом чанке.
  Это проверенные пути MK5 и fallout, не обещание защиты от любого оружия этого большого мода.
- Для одной операции MK5 настроена целевая квота 8 мс, один рабочий поток и 8 одновременно
  загружаемыми чанками. Радиусы и содержимое взрыва не уменьшены. Бюджет на одну операцию не является
  глобальным ограничителем нескольких одновременных взрывов и не гарантирует верхнюю границу времени тика.
- Для будущего клиента закреплён Colorwheel {cw['version_number']}; его полноценная приёмка ещё не выполнена.

## Что действительно проверено

Новый обычный мир на реальном хосте, 83 прежних серверных JAR + NTM + отдельная совместимость + тестовый мод.
Контейнер без сети, 2 CPU, heap 5 GiB. Миры игроков и их настройки не использовались.
Это новый стенд со своими настройками; конфигурация основного сервера целиком на него не переносилась.

- Настоящие ZIRNOX и измельчитель: расход топлива/энергии, выход пара/продукта, остановка и охлаждение.
  Для ZIRNOX тест подаёт охлаждение и отводит пар через ёмкости; это не пройденная Survival-линия.
- Ядерные взрывы меняют незащищённый рельеф, сохраняют защищённые блоки и 7 алмазов в сундуке.
- Контроль существ по обе стороны границы привата, снятие привата и повторный взрыв.
- Настоящая задача выпадения осадков, её завершение, защищённый участок и незащищённый контроль;
  освобождение ссылок на рабочих.
- Холодный повтор: блоки машин, износ топлива, остановленное состояние реактора, поле радиации и приват.
- В сохранённых обычных чанках реально найдены палитры природных руд NTM, а не только зарегистрированы предметы.
  Все {host['production_jars_unchanged']} прежних JAR основного сервера побайтно сохранены, основной сервер healthy.

{large_text}

В предварительной парной сцене радиуса 32 с одинаковым кратером после FMA-правки максимум интервала
Pre→Post тика при бюджете 8 мс изменился с **{baseline['tick_event_max_ms']:.2f}** до **{fma['tick_event_max_ms']:.2f} мс**.
Это короткая сцена на 2 CPU, а не p95 сервера для десяти игроков и не доказательство производительности больших бомб.
Полные выборки и ограничения: [NTM_ACCEPTANCE.json](verification/NTM_ACCEPTANCE.json).

## Почему не опубликовано

Первый настоящий клиент завершился при загрузке из-за Windows memory commit error 1455
(`Failed to commit memory`, аварийное снижение heap 10 GiB). Это не доказанная несовместимость NTM.
Владелец выбрал пока серверные проверки. Тестовый мир клиента не был создан, чужие приложения не закрывались.
Для выпуска нужны полноценный клиентский прогон и оставшиеся проверки крупных/одновременных взрывов,
других видов оружия, Sable, настоящей V6 и производственных цепочек.
Не считать общую ёмкость или безопасность всех оружейных механик доказанной этим отчётом.

Воспроизводимые инструменты: `tools/ntm/`; исходники отдельной правки: `integrations/ntm-compat/src/`.
Закреплённые файлы и настройки: [ntm-expansion.candidate.lock.json](../distribution/ntm-expansion.candidate.lock.json).
'''
(ROOT/'docs/NTM_INTEGRATION.md').write_text(text,encoding='utf-8')
print(json.dumps({'server_functional_passed':True,'release_ready':False,'run':a.run,'report':'docs/NTM_INTEGRATION.md','compat_sha256':compat['sha256']}))
