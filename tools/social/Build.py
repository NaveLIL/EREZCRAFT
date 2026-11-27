from pathlib import Path
import hashlib,json,subprocess,zipfile
R=Path(__file__).resolve().parents[2];S=R/'.verification/social-economy-r1';src=R/'integrations/social/src/main';classes=S/'runtime-classes';classes.mkdir(exist_ok=True)
cp=(R/'.verification/create-expansion-r1/compile-classpath.txt').read_text(encoding='utf8').strip()
cp+=';'+ ';'.join(p.as_posix() for p in (S/'downloads').glob('*.jar'))
core=next((R/'.verification/create-expansion-release/client/mods').glob('interstice-*.jar'));cp+=';'+core.as_posix()
args=S/'runtime.args';args.write_text('-proc:none\n-encoding UTF-8\n-cp "'+cp+'"\n-d "'+classes.as_posix()+'"\n'+'\n'.join('"'+p.as_posix()+'"' for p in (src/'java').rglob('*.java'))+'\n',encoding='utf8')
subprocess.run([str(R/'.verification/toolchain/jdk-21.0.12.1+1/bin/javac.exe'),'@'+str(args)],check=True)
jar=S/'erez-social-0.1.0.jar'
with zipfile.ZipFile(jar,'w',zipfile.ZIP_DEFLATED) as z:
 for p in classes.rglob('*.class'):z.write(p,p.relative_to(classes).as_posix())
 for p in (src/'resources').rglob('*'):
  if p.is_file():z.write(p,p.relative_to(src/'resources').as_posix())
result={'jar':str(jar),'sha256':hashlib.sha256(jar.read_bytes()).hexdigest(),'compiled':True,'runtime_verified':False}
(S/'runtime-build.json').write_text(json.dumps(result,indent=2)+'\n',encoding='utf8');print(json.dumps(result))
