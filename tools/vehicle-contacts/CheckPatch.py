from pathlib import Path
import hashlib,json,re,subprocess,zipfile
ROOT=Path(__file__).resolve().parents[2];STAGE=ROOT/'.verification/vehicle-contacts-r1';info=json.loads((STAGE/'candidate.json').read_text('utf-8'))
base=ROOT/'.verification/rd01-r1/interstice-0.7.0-preview.148-roadbuilder-r1-cdf8fd487d.jar'
def methods(jar,name):
 text=subprocess.check_output([str(ROOT/'.verification/toolchain/jdk-21.0.12.1+1/bin/javap.exe'),'-c','-p','-classpath',str(jar),'pro.erez.interstice.vehicle.'+name],encoding='utf-8')
 out={};current=None
 for line in text.splitlines():
  if re.match(r'^  (?:public|private|protected).*\(.*\).*;$',line):current=line.strip();out[current]=[]
  elif current and line.strip()!='}':out[current].append(re.sub(r'#\d+','#',line.rstrip()))
 return {k:'\n'.join(v).strip() for k,v in out.items()}
checks=[]
for name in ['VehicleAccess','VehiclesBootstrap']:
 old,new=methods(base,name),methods(info['jar'],name);assert old.keys()==new.keys()
 changed=[k for k in old if old[k]!=new[k]];assert len(changed)==1 and ' register(' in changed[0],changed
 checks.append(dict(class_name=name,changed_methods=changed,other_methods_preserved=len(old)-1))
with zipfile.ZipFile(info['jar']) as z:
 for name in ['VehicleContacts','VehicleImpactMath']:
  assert z.read('pro/erez/interstice/vehicle/'+name+'.class')==(STAGE/'classes/pro/erez/interstice/vehicle'/f'{name}.class').read_bytes()
report=dict(passed=True,sha256=info['sha256'],classes=checks,existing_entries_preserved=info['preserved']);(STAGE/'patch-check.json').write_text(json.dumps(report,indent=2)+'\n','utf-8');print(json.dumps(report))
