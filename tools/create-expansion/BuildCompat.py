"""Build the narrow owned adapter without changing third-party or Interstice JARs."""
from pathlib import Path
import hashlib,json,subprocess,zipfile
ROOT=Path(__file__).resolve().parents[2];S=ROOT/'.verification/create-expansion-r1';SRC=ROOT/'integrations/create-compat/src/main';classes=S/'compat-classes';classes.mkdir(exist_ok=True)
args=S/'compat.args';args.write_text('-proc:none\n-encoding UTF-8\n-cp "'+(S/'compile-classpath.txt').read_text()+';'+next(Path('C:/Users/Dimon/.gradle/caches/modules-2/files-2.1/io.github.llamalad7/mixinextras-neoforge/0.5.3').rglob('*.jar')).as_posix()+'"\n-d "'+classes.as_posix()+'"\n'+'\n'.join('"'+p.as_posix()+'"' for p in (SRC/'java').rglob('*.java')),encoding='utf8')
subprocess.run([str(ROOT/'.verification/toolchain/jdk-21.0.12.1+1/bin/javac.exe'),'@'+str(args)],check=True)
jar=S/'erezcraft-create-compat-0.1.0.jar'
with zipfile.ZipFile(jar,'w',zipfile.ZIP_DEFLATED) as z:
 for base in [classes,SRC/'resources']:
  for p in sorted(base.rglob('*')):
   if p.is_file():i=zipfile.ZipInfo(p.relative_to(base).as_posix(),(2026,11,2,0,0,0));i.compress_type=zipfile.ZIP_DEFLATED;z.writestr(i,p.read_bytes())
info=dict(version='0.1.0',mod_id='erez_create_compat',filename=jar.name,jar=str(jar),sha256=hashlib.sha256(jar.read_bytes()).hexdigest(),bytes=jar.stat().st_size)
d=json.loads((S/'candidate.json').read_text());d['compat']=info;d['candidate_client_jars']=89;d['candidate_server_jars']=77;(S/'candidate.json').write_text(json.dumps(d,indent=2)+'\n');print(json.dumps(info))
