from pathlib import Path
import hashlib,json,subprocess,zipfile
R=Path(__file__).resolve().parents[2];S=R/'.verification/social-economy-r1';classes=S/'check-classes';classes.mkdir(exist_ok=True)
args=(S/'runtime.args').read_text(encoding='utf8');cp=args.split('-cp "',1)[1].split('"',1)[0]+';'+(S/'erez-social-0.1.0.jar').as_posix()
file=S/'check.args';file.write_text('-proc:none\n-encoding UTF-8\n-cp "'+cp+'"\n-d "'+classes.as_posix()+'"\n"'+(R/'tools/social/RuntimeCheck.java').as_posix()+'"\n',encoding='utf8')
subprocess.run([str(R/'.verification/toolchain/jdk-21.0.12.1+1/bin/javac.exe'),'@'+str(file)],check=True)
jar=S/'erez-social-check.jar'
with zipfile.ZipFile(jar,'w',zipfile.ZIP_DEFLATED) as z:
 for p in classes.rglob('*.class'):z.write(p,p.relative_to(classes).as_posix())
 z.writestr('META-INF/neoforge.mods.toml','modLoader="javafml"\nloaderVersion="[4,)"\nlicense="Apache-2.0"\n[[mods]]\nmodId="erez_social_check"\nversion="1"\ndisplayName="Owned social runtime acceptance"\n')
print(json.dumps({'check':str(jar),'sha256':hashlib.sha256(jar.read_bytes()).hexdigest()}))
