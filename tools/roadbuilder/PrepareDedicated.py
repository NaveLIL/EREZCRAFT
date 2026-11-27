"""Compile the owned dedicated test using the native's resolved classpath."""
from pathlib import Path
import argparse,re,subprocess,zipfile
ROOT=Path(__file__).resolve().parents[2];STAGE=ROOT/'.verification/rd01-r1'
p=argparse.ArgumentParser();p.add_argument('--kind',choices=['standard','toxin','fleet'],default='standard');a=p.parse_args()
args=(ROOT/'.verification/rd01-native-r2/javac.args').read_text(encoding='utf-8')
cp=(ROOT/'build/classes/java/main').as_posix()+';'+re.search(r'-cp "([^"]+)"',args).group(1)
classes=STAGE/('dedicated-classes' if a.kind=='standard' else a.kind+'-classes');classes.mkdir(exist_ok=True)
source=Path(__file__).with_name({'standard':'Rd01DedicatedCheck.java','toxin':'Rd01ToxinCheck.java','fleet':'Rd01FleetCheck.java'}[a.kind])
argfile=STAGE/'dedicated-javac.args';argfile.write_text(f'-proc:none\n-encoding UTF-8\n-cp "{cp}"\n-d "{classes.as_posix()}"\n"{source.as_posix()}"\n',encoding='utf-8')
subprocess.run([str(ROOT/'.verification/toolchain/jdk-21.0.12.1+1/bin/javac.exe'),'@'+str(argfile)],check=True)
dest=STAGE/'erez-rd01-dedicated-check.jar'
with zipfile.ZipFile(dest,'w') as z:
 for f in classes.rglob('*.class'):z.write(f,f.relative_to(classes).as_posix())
 z.writestr('META-INF/neoforge.mods.toml','modLoader="javafml"\nloaderVersion="[4,)"\nlicense="Apache-2.0"\n[[mods]]\nmodId="erez_rd01_dedicated_check"\nversion="1"\ndisplayName="Owned RD01 dedicated acceptance"\n')
print('DEDICATED_ADDON_READY',dest)
