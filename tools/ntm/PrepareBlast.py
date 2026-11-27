"""Build one disposable full-client bomb visual and completion test."""
from pathlib import Path
import argparse,hashlib,json,subprocess,sys,zipfile
R=Path(__file__).resolve().parents[2];S=R/'.verification/ntm-r1'
p=argparse.ArgumentParser();p.add_argument('name');p.add_argument('--fixture-only',action='store_true');a=p.parse_args()
if not a.fixture_only:subprocess.run([sys.executable,str(R/'tools/ntm/PrepareNative.py'),a.name,'--heap-mib','7168','--vehicle-core'],check=True)
else:assert (R/'.verification'/a.name/'.owned-ntm-native').is_file() and not (R/'.verification'/a.name/'saves').exists() and not (R/'.verification'/a.name/'logs').exists()
profile=R/'.verification'/a.name;source=R/'tools/ntm/NativeBlastCheck.java';classes=S/'blast-native-classes';classes.mkdir(exist_ok=True)
cp=(R/'.verification/create-expansion-r1/compile-classpath.txt').read_text().strip()+';'+str(next((profile/'mods').glob('ntm-decentralized-*.jar'))).replace('\\','/')
args=S/'blast-native.args';args.write_text('-proc:none\n-encoding UTF-8\n-cp "'+cp+'"\n-d "'+classes.as_posix()+'"\n"'+source.as_posix()+'"\n')
subprocess.run([str(R/'.verification/toolchain/jdk-21.0.12.1+1/bin/javac.exe'),'@'+str(args)],check=True)
jar=profile/'mods/erez-ntm-native.jar'
with zipfile.ZipFile(jar,'w',zipfile.ZIP_DEFLATED) as z:
    for f in classes.rglob('*.class'):z.write(f,f.relative_to(classes).as_posix())
    z.writestr('META-INF/neoforge.mods.toml','modLoader="javafml"\nloaderVersion="[4,)"\nlicense="Apache-2.0"\n[[mods]]\nmodId="erez_ntm_blast_native"\nversion="1"\ndisplayName="Disposable actual NTM bomb test"\n')
f=profile/'ntm-fixture.json';d=json.loads(f.read_text());d['actual_bomb_fixture_sha256']=hashlib.sha256(jar.read_bytes()).hexdigest();f.write_text(json.dumps(d,indent=2)+'\n');print(json.dumps(dict(prepared=str(profile),owner_settings_written=False)))
