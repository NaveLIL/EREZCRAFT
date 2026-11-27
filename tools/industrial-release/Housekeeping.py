"""Reclaim regenerable apt indexes and bounded archived system journals only."""
from pathlib import Path
import json,sys
ROOT=Path(__file__).resolve().parents[2];STAGE=ROOT/'.verification/industrial-performance-release'
sys.path.insert(0,str(ROOT/'tools/vehicle-audio'));from relay import remote
code='''from pathlib import Path
import hashlib,json,shutil,subprocess
root=Path('/var/www/erezcraft/public')
before=shutil.disk_usage(root).free
listing=lambda:sorted((str(p.relative_to(root)),p.stat().st_size,p.stat().st_mtime_ns) for p in root.rglob('*') if p.is_file())
files=listing();removed=[]
for name in ['pkgcache.bin','srcpkgcache.bin']:
 p=Path('/var/cache/apt')/name
 assert p.parent.resolve()==Path('/var/cache/apt').resolve() and not p.is_symlink()
 if p.exists():
  assert p.is_file();removed.append(dict(path=str(p),bytes=p.stat().st_size));p.unlink()
vacuum=subprocess.run(['journalctl','--vacuum-size=16M'],text=True,capture_output=True,check=True)
assert listing()==files
after=shutil.disk_usage(root).free
print(json.dumps(dict(disk_before=before,disk_after=after,apt_generated_indexes_removed=removed,journal_archive_limit_bytes=16*1024**2,journal_vacuum=(vacuum.stdout+vacuum.stderr).strip(),public_file_metadata_unchanged=True,release_files_removed=False,worlds_or_photos_touched=False)))
'''
d=json.loads(remote(code));(STAGE/'files-disk-housekeeping.json').write_text(json.dumps(d,indent=2)+'\n',encoding='utf-8');print(json.dumps(d))
