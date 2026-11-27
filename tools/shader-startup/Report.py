from pathlib import Path
import datetime,hashlib,json
R=Path(__file__).resolve().parents[2];S=R/'.verification/shader-startup-r1'
load=lambda p:json.loads(p.read_text(encoding='utf-8'))
core=load(S/'candidate.json');pub=load(S/'published48.json');delivery=load(S/'delivery48.json')
assert core['native_verified'];core=dict(core,published=True)
native=[load(S/f'native-cold{i}.json') for i in [1,2]]
assert pub['passed'] and delivery['passed'] and delivery['live_catalog_verified'] and all(d['passed'] for d in native)
inherited=load(R/'.verification/ntm-native-shader-r1/inherited-settings.json')
owner=Path(load(R/'.verification/settings-audio-r1/owner-path.json')['instance'])/'options.txt'
assert hashlib.sha256(owner.read_bytes()).hexdigest()==inherited['owner_options_sha256']
report=dict(passed=True,published=True,client_sequence=48,server_sequence=47,server_core=156,client_core=157,server_restarted=False,
 core=core,native_cold=native,publication=pub,delivery=delivery,owner_options_preserved=True,
 scope='Shader-enabled cold startup and pre-world reload; network/physics/worldgen/model resources unchanged',
 updated_utc=datetime.datetime.now(datetime.timezone.utc).isoformat())
(R/'docs/verification/SHADER_STARTUP_RELEASE.json').write_text(json.dumps(report,indent=2)+'\n')
(R/'docs/SHADER_STARTUP_FIX.md').write_text('''# Исправление запуска с шейдерами — alpha.48

Клиентская alpha.48 опубликована; основной сервер остаётся alpha.47/core156 и не перезапускался.
Клиент core157 содержит исправление холодного запуска с включённым ComplementaryReimagined_r5.9.3.
Лаунчер 0.4.12 прежний. Для установки нужно закрыть Minecraft и снова запустить через лаунчер.

## Причина

В журнале mrTNT от 07.11.2026 в 10:42:48 Colorwheel проверяет поддержку шейдеров
до выбора измерения: Flywheel → Colorwheel → Iris ShaderPack.getProgramSet(null) →
наш V6ShaderBridge.programSet. Обращение dimension.toString() вызывало NullPointerException,
после чего NeoForge завершал загрузку с кодом -1. Ошибка не связана с допуском EREZ ID.
Предыдущие проверки включали шейдеры после открытия мира и пропустили этот сценарий.

## Исправление и проверка

При отсутствии измерения мост возвращает исходный ProgramSet, не меняя состояние V6.
Поведение для конкретных измерений сохранено. Старый класс воспроизвёл исходное падение.
Новый реальный класс проверен с null ProgramSet, обычным результатом и обоими состояниями
адаптированного pipeline; запрос другого измерения сохраняет прежнее поведение.

Два запуска отдельной полной сборки с DH/NTM/Create/Colorwheel/Flywheel и шейдерами,
включёнными до запуска игры: главное меню, Iris.reload до открытия мира и полная
перезагрузка ресурсов до открытия мира завершились успешно. Миры и учётные данные владельца
не использованы, звук наследован чтением; options.txt владельца сохранил SHA256.

Изменены один класс V6ShaderBridge и метаданные версии; 6768 остальных записей JAR сохранены.
Все модели, PNG, физика, worldgen, пакеты, NTM и его дополнение побайтно прежние.
Клиент: 98 JAR / 117 файлов; 115 прежних файлов сохранены.
Настоящая HTTPS-доставка 47→48, карантин старого core, ремонт повреждённого core
и повтор через опубликованный каталог без замен проверены.

Это целевая проверка запуска и reload; прежние ограничения больших взрывов,
первой компиляции OIT, capacity10 и радиации в приватах сохраняются.
Проверка на компьютере самого друга ещё не подтверждена.

Доказательства: [JSON](verification/SHADER_STARTUP_RELEASE.json).
''',encoding='utf-8')
note='> 07.11.2026: опубликован клиент **alpha.48 / sequence48 / core157 shader-startup**. Исправлен null dimension в V6ShaderBridge при холодном запуске с включёнными Complementary/Colorwheel. Старый класс воспроизводит NPE; null/state-regression и два настоящих shader-enabled запуска/предмировые Iris+resource reload PASS. HTTPS Installer47→48/ремонт/живой повтор PASS; 98JAR/117файлов/115 прежних. Один класс и metadata, 6768 остальных записей JAR прежние. Основной сервер alpha47/core156, без перезапуска; сетевые классы и протокол прежние. Настройки и миры владельца не менялись. Нужен перезапуск Minecraft через лаунчер. Проверка на ПК друга ещё не подтверждена. Отчёт: docs/SHADER_STARTUP_FIX.md. Следующий клиент sequence>48.\n\n'
for name in ['AGENTS.md','README.md','docs/HANDOFF.md']:
 p=R/name;p.write_text(note+p.read_text(encoding='utf-8'),encoding='utf-8')
print(json.dumps({'published':48,'server_unchanged':True,'owner_options_unchanged':True}))
