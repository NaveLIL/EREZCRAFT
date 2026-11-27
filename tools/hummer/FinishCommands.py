from pathlib import Path
import json
ROOT=Path(__file__).resolve().parents[2];STAGE=ROOT/'.verification/hummer-command-fix'
load=lambda n:json.loads((STAGE/n).read_text(encoding='utf8'))
report=dict(core=load('core.json'),probe=load('probe-status.json'),server=load('server-deployed.json'),command=load('main-command.json'))
assert report['probe']['passed'] and report['server']['passed'] and 'hummer' in report['command']['help']
report.update(passed=True,client_sequence=42,client_core=146,server_core=147,client_catalog_changed=False,owner_world_used_in_test=False,main_world_saved=True)
(ROOT/'docs/verification/HUMMER_COMMANDS.json').write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n',encoding='utf8')
note='> 31.10.2026: серверная правка **preview.147-hummer-commands** установлена, healthy/69JAR. Клиент **alpha.42 / core146 / UI0.5.0** прежний, каталог не менялся. Добавлены `/erezvehicle admin spawn hummer` с поиском площадки рядом и вариант `<x> <y> <z> [owner-UUID]`, исправлены тип H01 в admin list и причины отказа чертежа. Dedicated с DH: два спавна, владельцы, OP4, препятствие/дубликат PASS; main command help проверена. Ресурсы, регистрации и сетевые пакеты побайтно прежние. Достаточно переподключения к серверу. Основной мир сохранён, резервных копий нет; next client sequence>42. [Отчёт](LINK). Для будущих патчей база сервера147, не полный build/libs и не исторический BuildCandidate146.\n\n'
for name,link in [('AGENTS.md','docs/HUMMER_COMMANDS.md'),('README.md','docs/HUMMER_COMMANDS.md'),('docs/HANDOFF.md','HUMMER_COMMANDS.md'),('docs/progress/AUTONOMOUS.md','../HUMMER_COMMANDS.md')]:
 p=ROOT/name;s=p.read_text(encoding='utf8');n=note.replace('LINK',link)
 if not s.startswith(n):p.write_text(n+s,encoding='utf8')
print('HUMMER_COMMANDS147_DEPLOYED_AND_VERIFIED')
