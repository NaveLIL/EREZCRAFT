"""Copy only the actual successful owned updater report into release evidence."""
from pathlib import Path
import json
R=Path(__file__).resolve().parents[2];S=R/'.verification/ntm-r1/launcher-release'
rows=(S/'auto-update-stdout.txt').read_text(encoding='utf-8-sig').splitlines()
line=next(l for l in rows if l.startswith('SIGNED_UPDATE_VERIFIED '))
printed=json.loads(line.split(' ',1)[1]);root=Path(printed['directory']).resolve()
assert root.is_relative_to(Path('D:/repos/erezcraft/.local/.verification').resolve())
source=root/'update-report.json';report=json.loads(source.read_text())
assert all(printed[k]==v for k,v in report.items())
assert report['passed'] and report['from']=='0.4.11' and report['to']=='0.4.12' and report['actual_native_replacement'] and report['new_webview_acknowledged']
assert not report['credentials_read'] and not report['game_started']
(S/'auto-update.json').write_bytes(source.read_bytes())
print(json.dumps(report))
