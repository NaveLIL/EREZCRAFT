"""The last server-only change resolves the existing world-coordinate driver seat."""
from pathlib import Path
import difflib,hashlib,json,re,subprocess,zipfile
ROOT=Path(__file__).resolve().parents[2];STAGE=ROOT/'.verification/vehicle-contacts-r1';new=json.loads((STAGE/'candidate.json').read_text('utf-8'));profile=ROOT/'.verification/vehicle-contact-native-r8';old=json.loads((profile/'contact-fixture.json').read_text('utf-8'))['core']
with zipfile.ZipFile(old['jar']) as z:before={n:z.read(n) for n in z.namelist()}
with zipfile.ZipFile(new['jar']) as z:after={n:z.read(n) for n in z.namelist()}
assert before.keys()==after.keys();changed=[n for n in before if before[n]!=after[n]];assert changed==['pro/erez/interstice/vehicle/VehicleContacts.class'],changed
def methods(jar):
 text=subprocess.check_output([str(ROOT/'.verification/toolchain/jdk-21.0.12.1+1/bin/javap.exe'),'-c','-p','-classpath',jar,'pro.erez.interstice.vehicle.VehicleContacts'],encoding='utf-8')
 out={};current=None
 for line in text.splitlines():
  if re.match(r'^  (?:public|private|protected).*\(.*\).*;$',line):current=line.strip();out[current]=[]
  elif current and line.strip()!='}':out[current].append(re.sub(r'#\d+','#',line.rstrip()))
 return {k:'\n'.join(v).strip() for k,v in out.items()}
a,b=methods(old['jar']),methods(new['jar']);common=set(a)&set(b);different=[k for k in common if a[k]!=b[k]];assert len(different)==1 and ' process(' in different[0],different
key=different[0];oldlines,newlines=a[key].splitlines(),b[key].splitlines();assert len(oldlines)==len(newlines)
pairs=[(x,y) for x,y in zip(oldlines,newlines) if x!=y];assert len(pairs)==2,pairs
assert pairs[0][0].strip().endswith('aload_3') and pairs[0][1].strip().endswith('aload_2')
assert 'Method driver:' in pairs[1][0] and 'Method driver:' in pairs[1][1]
assert len(set(a)-set(b))==len(set(b)-set(a))==1 and all(' driver(' in k for k in (set(a)^set(b)))
report=dict(passed=True,native_sha256=old['sha256'],final_sha256=new['sha256'],changed_entries=changed,change='Only driver resolver and its argument at the existing damage call; all collision/movement/impulse instructions preserved',process_instruction_changes=pairs,other_methods_preserved=len(common)-1)
(STAGE/'native-delta.json').write_text(json.dumps(report,indent=2)+'\n','utf-8');print(json.dumps(report))
