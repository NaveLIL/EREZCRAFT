"""Build a disposable compatibility probe against the existing 1.21.1 toolchain."""
from pathlib import Path
import hashlib, json, subprocess, zipfile

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / '.verification/ntm-r1'
classes = OUT / 'smoke-classes'
classes.mkdir(parents=True, exist_ok=True)
args = OUT / 'smoke.args'
classpath = (ROOT / '.verification/create-expansion-r1/compile-classpath.txt').read_text(encoding='utf-8')
args.write_text('-proc:none\n-encoding UTF-8\n-cp "' + classpath + '"\n-d "' + classes.as_posix() + '"\n"' + (ROOT / 'tools/ntm/SmokeCheck.java').as_posix() + '"\n', encoding='utf-8')
subprocess.run([str(ROOT / '.verification/toolchain/jdk-21.0.12.1+1/bin/javac.exe'), '@' + str(args)], check=True)
jar = OUT / 'erez-ntm-probe.jar'
with zipfile.ZipFile(jar, 'w', zipfile.ZIP_DEFLATED) as z:
    for p in classes.rglob('*.class'):
        z.write(p, p.relative_to(classes).as_posix())
    z.writestr('META-INF/neoforge.mods.toml', 'modLoader="javafml"\nloaderVersion="[4,)"\nlicense="Apache-2.0"\n[[mods]]\nmodId="erez_ntm_probe"\nversion="1"\ndisplayName="Disposable NTM compatibility probe"\n')
print(json.dumps({'jar': str(jar), 'sha256': hashlib.sha256(jar.read_bytes()).hexdigest()}))
