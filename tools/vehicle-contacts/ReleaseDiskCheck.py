"""Read-only files-host disk audit, never downloads or prints credentials."""
from pathlib import Path
import sys
ROOT=Path(__file__).resolve().parents[2]
sys.path.insert(0,str(ROOT/'tools/vehicle-audio'))
from relay import remote
print(remote('''import subprocess,json
commands=[['du','-x','-h','--max-depth=2','/root/.cache'],['journalctl','--disk-usage'],['du','-x','-h','--max-depth=2','/var/cache/apt']]
print(json.dumps([dict(command=a,result=subprocess.run(a,text=True,capture_output=True,timeout=25).stdout) for a in commands]))
'''))
