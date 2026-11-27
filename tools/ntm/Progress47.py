"""Persist a factual checkpoint, without granting new permissions."""
from pathlib import Path
import json
R=Path(__file__).resolve().parents[2];S=R/'.verification/ntm-r1'
compat=json.loads((S/'compat-candidate.json').read_text())
note=('> 06.11.2026, NTM night checkpoint: основа **alpha46 / 83 JAR** прежняя. '
      'Кандидат core156 `ed040b8829`, compatibility `'+compat['sha256'][:10]+'`, неизменённый NTM:DE beta14 и Colorwheel1.3.2. '
      'Native R13 fleet warm/cold, R15 Create+NTM warm/cold и R16 настоящая Little Boy120 с полными осадками PASS. '
      'R16 первый кадр взрыва с Complementary3020мс; профиль выявил компиляцию OIT-шейдера Colorwheel. R17 НЕ PASS: второй взрыв создан за simulationDistance5. R18 с наблюдателем64м: два настоящих Little Boy120, все осадки/refs0 PASS; CW p95 first24.20/repeat23.86мс, max625/220мс, min commit2.28ГБ, JFR e22619fb подтверждает shader compile. Разовая пауза не устранена и явно открыта как ограничение. '
      'Dedicated runtime14 warm40/cold6, естественные руды и Sable4/18 проверок PASS. '
      'В очереди осадков исправлена инверсия: публикация начинается с22 билетами вместо0 публикаций при1490 билетах. '
      'tsarfull3 завершил всю работу за3252с, но НЕ PASS: неверный критерий положительного фонового поля. MK5 облучает существ напрямую, это не гарантия фонового поля в воздухе. Диагностический full4 остановлен, НЕ PASS. '
      'Tsarfull5 PASS:3238с,19476 чанков завершены,refs0/2500RAD/exit0/noOOM, p50/p95/max17.50/68.42/1905.74мс. Непрерывный минимум памяти/тонкая трасса потеряны после прерывания Windows; они не выдуманы, итог подтверждён исходным отчётом и179 строками журнала основы, без рестарта/входов игроков. '
      'R21 + network5 PASS: настоящий NeoForge TCP, два меню NTM, топливо взято/возвращено, реальный сахар; Sable UDP10/9, namespace relay localhost черезSSH/dockerexec, firewall не менялся. Ранние сетевые стенды НЕ PASS. Сейчас парный stress9, стенд11f1ab4; код релизного a747 прежний. '
      'Windows0.4.12/updater13:71 core-проверка, Svelte, native production boot/настройки PASS; подписан локально, НЕ опубликован. '
      'Кандидат117файлов/98клиентскихJAR/108 прежних файлов. HTTPS Installer46→47 и атомарное обновление пустого сервера только после приёмки. '
      'Миры/настройки/учётные данные владельца не менялись; копий миров и перезапуска основы нет. '
      'Инструменты: `tools/ntm/`, критерии: `docs/verification/NTM_ACCEPTANCE.json`. Новых целей и делегирования нет.\n\n')
for name in ['AGENTS.md','docs/HANDOFF.md','README.md','IMPLEMENTATION_ROADMAP.md','docs/progress/AUTONOMOUS.md']:
    p=R/name;text=p.read_text(encoding='utf-8')
    if text.startswith('> 06.11.2026, NTM night checkpoint:'):text=text.split('\n\n',1)[1]
    p.write_text(note+text,encoding='utf-8')
print(json.dumps(dict(checkpoint_written=True,production_changed=False,compat=compat['sha256'])))
