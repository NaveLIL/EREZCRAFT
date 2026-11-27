"""Prepare reviewable server input, then use the guarded production installer."""
from pathlib import Path
import argparse, base64, hashlib, json, shlex, subprocess, tarfile

R = Path(__file__).resolve().parents[2]
W = R/'.verification/comfort53'
stage = '/opt/minecraft/erezcraft/staging/comfort-quests-alpha53'
load = lambda p: json.loads(p.read_text(encoding='utf8'))
sha = lambda p: hashlib.sha256(p.read_bytes()).hexdigest()
p = argparse.ArgumentParser()
p.add_argument('phase', choices=['stage','deploy'])
a = p.parse_args()

def remote(code, timeout=60):
    r = subprocess.run(['ssh.exe','-T','-o','BatchMode=yes','minecraft','python3','-'],input=code,
                       capture_output=True,encoding='utf8',timeout=timeout)
    assert r.returncode == 0, r.stderr[-4000:]+r.stdout[-2000:]
    return r.stdout

if a.phase == 'stage':
    native = load(W/'native53.json')
    server = load(W/'server-status.json')
    assert native['passed'] and server['report']['passed'] and server['report']['cold']
    assert server['state']=='exited' and server['exit']==0 and not server['errors']
    assert load(W/'delivery53.json')['passed']
    publish = load(W/'publication53.json')
    rows = {r['path']:r['sha256'] for r in publish['changed'] if
            r['path'].startswith(('config/heracles/','config/erezcraft-notices/')) or
            r['path'] in ['mods/polymorph-neoforge-1.1.0-1.21.1.jar','mods/heracles-neoforge-1.21.1-2.0.3.jar']}
    assert len(rows)==19 and all(sha(W/'client'/rel)==digest for rel,digest in rows.items())
    code = """from pathlib import Path
import json,hashlib
p=Path('/opt/minecraft/erezcraft/staging/comfort53-r2/data')
assert (p/'.owned-comfort53').is_file()
baseline=json.loads((p/'baseline-mods.json').read_text())
assert len(baseline)==90
print(json.dumps(baseline))
"""
    baseline = json.loads(remote(code))
    proof = dict(sequence=53,native_passed=True,dedicated_warm_cold_passed=True,installer_passed=True,
                 baseline=baseline,files=rows)
    proof_file = W/'server-acceptance.json'
    proof_file.write_text(json.dumps(proof,indent=2)+'\n',encoding='utf8')
    files = {'acceptance.json':proof_file,'Deploy53.remote.py':R/'tools/comfort53/Deploy53.remote.py'}
    files.update({'incoming/'+rel:W/'client'/rel for rel in rows})
    expected = {name:sha(src) for name,src in files.items()}
    code = 'expected='+repr(expected)+'\n'+'''from pathlib import Path
import hashlib,json,shutil,sys,tarfile
root=Path('/opt/minecraft/erezcraft/staging/comfort-quests-alpha53')
assert root.parent.resolve()==Path('/opt/minecraft/erezcraft/staging').resolve() and not root.is_symlink()
root.mkdir(mode=0o700,exist_ok=True);seen=set()
with tarfile.open(fileobj=sys.stdin.buffer,mode='r|') as archive:
 for entry in archive:
  assert entry.isfile() and entry.name in expected and entry.name not in seen
  target=root/entry.name
  assert target.resolve().is_relative_to(root.resolve()) and not target.is_symlink()
  target.parent.mkdir(parents=True,exist_ok=True)
  with archive.extractfile(entry) as source,target.open('wb') as out:shutil.copyfileobj(source,out)
  assert hashlib.sha256(target.read_bytes()).hexdigest()==expected[entry.name];seen.add(entry.name)
assert seen==set(expected)
print(json.dumps(dict(staged=True,files=len(seen),production_changed=False)))
'''
    command='python3 -c '+shlex.quote('import base64;exec(base64.b64decode('+repr(base64.b64encode(code.encode()).decode())+'))')
    child=subprocess.Popen(['ssh.exe','-T','-o','BatchMode=yes','minecraft',command],stdin=subprocess.PIPE,stdout=subprocess.PIPE,stderr=subprocess.PIPE)
    with tarfile.open(fileobj=child.stdin,mode='w|') as archive:
        for name,src in files.items():archive.add(src,arcname=name,recursive=False)
    child.stdin.close();out=child.stdout.read();err=child.stderr.read()
    assert child.wait(timeout=90)==0,err.decode(errors='replace')
    print(out.decode())
else:
    code=(R/'tools/comfort53/Deploy53.remote.py').read_text(encoding='utf8')
    out=remote(code,timeout=560)
    # The installer captures Docker output; the single line is the receipt.
    result=json.loads(out)
    (W/'server53.json').write_text(json.dumps(result,indent=2)+'\n',encoding='utf8')
    print(json.dumps(result))
