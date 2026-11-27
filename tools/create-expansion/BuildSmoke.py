from pathlib import Path
import json,re,subprocess,zipfile
ROOT=Path(__file__).resolve().parents[2];HERE=Path(__file__).parent;S=ROOT/'.verification/create-expansion-r1';d=json.loads((S/'candidate.json').read_text())
cp=Path(d['core']['jar']).as_posix()+';'+ ';'.join((S/'downloads'/r['filename']).as_posix() for r in d['mods'])+';'+ ';'.join(p.as_posix() for p in (S/'compile-libraries').glob('*.jar'))+';'+re.search(r'-cp "([^"]+)"',(ROOT/'.verification/rd01-native-r2/javac.args').read_text()).group(1)
(S/'compile-classpath.txt').write_text(cp)
classes=S/'smoke-classes';classes.mkdir(exist_ok=True);args=S/'smoke.args';args.write_text('-proc:none\n-encoding UTF-8\n-cp "'+cp+'"\n-d "'+classes.as_posix()+'"\n"'+(HERE/'SmokeCheck.java').as_posix()+'"\n')
subprocess.run([str(ROOT/'.verification/toolchain/jdk-21.0.12.1+1/bin/javac.exe'),'@'+str(args)],check=True)
with zipfile.ZipFile(S/'erez-expansion-smoke.jar','w') as z:
 for f in classes.rglob('*.class'):z.write(f,f.relative_to(classes).as_posix())
 z.writestr('META-INF/neoforge.mods.toml','modLoader="javafml"\nloaderVersion="[4,)"\nlicense="Apache-2.0"\n[[mods]]\nmodId="erez_create_expansion_check"\nversion="1"\ndisplayName="Owned Create expansion smoke"\n')
print('SMOKE_COMPILED')
