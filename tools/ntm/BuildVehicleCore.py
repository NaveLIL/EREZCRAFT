"""Surgical snapshot fix over exact published155; preserve every other class/resource."""
from pathlib import Path
import hashlib,io,json,subprocess,zipfile
ROOT=Path(__file__).resolve().parents[2];OUT=ROOT/'.verification/ntm-r1'
base=next((ROOT/'.verification/social-economy-r1/client/mods').glob('interstice-*.jar'))
sha=lambda b:hashlib.sha256(b).hexdigest()
assert sha(base.read_bytes())=='618a6e678051a4c48129b52899ff641c7342d3f17730a137233632506e3f896a'
classes=OUT/'vehicle-snapshot-classes';classes.mkdir(exist_ok=True);empty=OUT/'no-sources';empty.mkdir(exist_ok=True)
cp=base.as_posix()+';'+(ROOT/'.verification/create-expansion-r1/compile-classpath.txt').read_text(encoding='utf-8').strip()
names=['HummerController','EitanController'];args=OUT/'vehicle-snapshot.args'
args.write_text('-proc:none\n-implicit:none\n-encoding UTF-8\n-sourcepath "'+empty.as_posix()+'"\n-cp "'+cp+'"\n-d "'+classes.as_posix()+'"\n'+''.join('"'+(ROOT/f'src/main/java/pro/erez/interstice/vehicle/{n}.java').as_posix()+'"\n' for n in names),encoding='utf-8')
subprocess.run([str(ROOT/'.verification/toolchain/jdk-21.0.12.1+1/bin/javac.exe'),'@'+str(args)],check=True)
with zipfile.ZipFile(base) as z:old={n:z.read(n) for n in z.namelist()}
new=dict(old);allowed={f'pro/erez/interstice/vehicle/{n}.class' for n in names}
for name in allowed:new[name]=(classes/name).read_bytes()
version='0.7.0-preview.156-vehicle-snapshots'
for name in ['META-INF/neoforge.mods.toml','META-INF/MANIFEST.MF']:new[name]=old[name].replace(b'0.7.0-preview.155-compact-vehicle-models',version.encode())
changed=[n for n in old if new[n]!=old[n]]
assert set(changed)<=allowed|{'META-INF/neoforge.mods.toml','META-INF/MANIFEST.MF'}
assert all(new[n]==v for n,v in old.items() if n not in allowed and not n.startswith('META-INF/'))
buf=io.BytesIO()
with zipfile.ZipFile(buf,'w',zipfile.ZIP_DEFLATED) as z:
    for name,data in sorted(new.items()):entry=zipfile.ZipInfo(name,(2026,11,5,0,0,0));entry.compress_type=zipfile.ZIP_DEFLATED;z.writestr(entry,data)
digest=sha(buf.getvalue());jar=OUT/f'interstice-{version}-{digest[:10]}.jar';jar.write_bytes(buf.getvalue())
proof={'version':version,'jar':str(jar),'sha256':digest,'base_sha256':sha(base.read_bytes()),'changed_existing':changed,'preserved_entries':sum(new[n]==v for n,v in old.items()),'assets_data_models_worldgen_packets_unchanged':True,'runtime_verified':False,'production_changed':False}
(OUT/'vehicle-core-candidate.json').write_text(json.dumps(proof,indent=2)+'\n');print(json.dumps(proof))
