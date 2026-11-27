"""Reclaim regenerable apt indexes and bound archived system journals, no release removal."""
from pathlib import Path
import sys,json
ROOT=Path(__file__).resolve().parents[2]
STAGE=ROOT/'.verification/vehicle-contacts-release'
sys.path.insert(0,str(ROOT/'tools/vehicle-audio'))
from relay import remote
receipt=json.loads(remote('''from pathlib import Path
import subprocess,shutil,json
root=Path('/var/www/erezcraft/public');before=shutil.disk_usage(root).free
cache=Path('/var/cache/apt');removed=[]
for name in ['pkgcache.bin','srcpkgcache.bin']:
 p=cache/name
 assert p.resolve().parent==cache.resolve() and not p.is_symlink()
 if p.exists():
  assert p.is_file();removed.append(dict(path=str(p),bytes=p.stat().st_size));p.unlink()
r=subprocess.run(['journalctl','--vacuum-size=50M'],text=True,capture_output=True,timeout=25)
assert r.returncode==0,r.stderr
after=shutil.disk_usage(root).free
print(json.dumps(dict(disk_before=before,disk_after=after,apt_generated_indexes_removed=removed,journal_archive_limit_bytes=50*1024**2,journal_vacuum=r.stderr[-1500:],release_files_removed=False,worlds_or_photos_touched=False)))
'''))
(STAGE/'files-disk-housekeeping.json').write_text(json.dumps(receipt,indent=2)+'\n',encoding='utf8')
print(json.dumps(receipt))
