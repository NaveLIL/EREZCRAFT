from pathlib import Path
import json,re,subprocess,zipfile
ROOT=Path(__file__).resolve().parents[2];STAGE=ROOT/'.verification/renderbench-r1';info=json.loads((STAGE/'optimized-candidate.json').read_text());base=json.loads((ROOT/'.verification/industrial-bootstrap-r1/candidate.json').read_text())
def methods(jar,name):
 text=subprocess.check_output([str(ROOT/'.verification/toolchain/jdk-21.0.12.1+1/bin/javap.exe'),'-J-Dstdout.encoding=UTF-8','-c','-p','-classpath',str(jar),'pro.erez.interstice.client.'+name],encoding='utf8');out={};current=None
 for line in text.splitlines():
  if re.match(r'^  (?:public|private|protected).*\(.*\).*;$',line) or line=='  static {};':current=line.strip();out[current]=[]
  elif current and line.strip()!='}':out[current].append(re.sub(r'#\d+','#',line.rstrip()))
 return {k:'\n'.join(v).strip() for k,v in out.items()}
rows=[]
for name in ['HummerRenderer','Rd01Renderer']:
 old,new=methods(base['jar'],name),methods(info['jar'],name);assert old.keys()==new.keys();changed=[k for k in old if old[k]!=new[k]]
 assert len(changed)==1 and ' void render(' in changed[0],(name,changed)
 rows.append(dict(name=name,changed=changed,other_methods_preserved=len(old)-1))
with zipfile.ZipFile(base['jar']) as a,zipfile.ZipFile(info['jar']) as b:
 for n in a.namelist():
  if n not in info['changed_existing']:assert a.read(n)==b.read(n),n
proof=dict(passed=True,methods=rows,all_data_models_textures_physics_and_network_preserved=True)
(STAGE/'patch-check.json').write_text(json.dumps(proof,indent=2)+'\n');print(json.dumps(proof))
