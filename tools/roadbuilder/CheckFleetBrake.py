"""Compare normalized javap instructions of the single shared brake adapter."""
from pathlib import Path
import json,re,subprocess,zipfile
ROOT=Path(__file__).resolve().parents[2];STAGE=ROOT/'.verification/rd01-r1'
base=json.loads((ROOT/'.verification/hummer-command-fix/core.json').read_text(encoding='utf-8'));name='pro/erez/interstice/mixin/EitanWheelContactMixin.class'
old=STAGE/'brake-baseline'/name;old.parent.mkdir(parents=True,exist_ok=True)
with zipfile.ZipFile(base['jar']) as z:old.write_bytes(z.read(name))
def methods(cp):
 text=subprocess.check_output([str(ROOT/'.verification/toolchain/jdk-21.0.12.1+1/bin/javap.exe'),'-c','-p','-classpath',str(cp),'pro.erez.interstice.mixin.EitanWheelContactMixin'],encoding='utf-8')
 out={};current=None
 for line in text.splitlines():
  if re.match(r'^  (?:public|private|protected).*\(.*\).*;$',line):current=line.strip();out[current]=[]
  elif current and line.strip()!='}':out[current].append(re.sub(r'#\d+','#',line.rstrip()))
 return {k:'\n'.join(v).strip() for k,v in out.items()}
before=methods(STAGE/'brake-baseline');after=methods(ROOT/'build/classes/java/main');assert before.keys()==after.keys()
changed=[k for k in before if before[k]!=after[k]];assert len(changed)==1 and 'interstice$pedalBrake(' in changed[0],changed
report=dict(passed=True,changed_method=changed[0],other_methods_preserved=len(before)-1,base_sha256=base['sha256']);(STAGE/'fleet-brake-check.json').write_text(json.dumps(report,indent=2)+'\n',encoding='utf-8');print(json.dumps(report))
