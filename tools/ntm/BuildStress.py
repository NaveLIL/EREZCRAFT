"""Compile only the owned, bounded dedicated-server stress fixture."""
from pathlib import Path
import hashlib,json,subprocess,zipfile
ROOT=Path(__file__).resolve().parents[2];OUT=ROOT/'.verification/ntm-r1'
info=json.loads((OUT/'candidate.json').read_text())
cp=(ROOT/'.verification/create-expansion-r1/compile-classpath.txt').read_text(encoding='utf-8').strip()
cp+=';'+(OUT/info['name']).as_posix()+';'+next((ROOT/'.verification/social-economy-r1/client/mods').glob('*parties*jar')).as_posix()
classes=OUT/'stress-classes';classes.mkdir(exist_ok=True)
args=OUT/'stress.args';args.write_text('-proc:none\n-encoding UTF-8\n-cp "'+cp+'"\n-d "'+classes.as_posix()+'"\n"'+(ROOT/'tools/ntm/StressCheck.java').as_posix()+'"\n',encoding='utf-8')
subprocess.run([str(ROOT/'.verification/toolchain/jdk-21.0.12.1+1/bin/javac.exe'),'@'+str(args)],check=True)
jar=OUT/'erez-ntm-stress.jar'
with zipfile.ZipFile(jar,'w',zipfile.ZIP_DEFLATED) as z:
    for f in sorted(classes.rglob('*.class')):z.write(f,f.relative_to(classes).as_posix())
    z.writestr('META-INF/neoforge.mods.toml','modLoader="javafml"\nloaderVersion="[4,)"\nlicense="Apache-2.0"\n[[mods]]\nmodId="erez_ntm_stress"\nversion="1"\ndisplayName="Disposable NTM stress fixture"\n')
print(json.dumps({'jar':str(jar),'sha256':hashlib.sha256(jar.read_bytes()).hexdigest()}))
