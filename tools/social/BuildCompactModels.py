"""Overlay only compact model loader classes on the exact published core154."""
from pathlib import Path
import hashlib,io,json,subprocess,zipfile
R=Path(__file__).resolve().parents[2];S=R/'.verification/social-economy-r1';base=next((R/'.verification/create-expansion-release/client/mods').glob('interstice-*.jar'))
sha=lambda b:hashlib.sha256(b).hexdigest();assert sha(base.read_bytes())=='381453727046c8af86d4dcc2eb14156ff05143376012c8d378408ed23d9dc6de'
classes=S/'compact-classes';classes.mkdir(exist_ok=True);names=['VehicleMeshData','HummerModels','Rd01Models','EitanVehicleModels','EitanModels','SkatModels']
cp=base.as_posix()+';'+(R/'.verification/create-expansion-r1/compile-classpath.txt').read_text(encoding='utf8').strip()
args=S/'compact.args';args.write_text('-proc:none\n-encoding UTF-8\n-cp "'+cp+'"\n-d "'+classes.as_posix()+'"\n'+'\n'.join('"'+(R/f'src/main/java/pro/erez/interstice/client/{n}.java').as_posix()+'"' for n in names)+'\n',encoding='utf8')
subprocess.run([str(R/'.verification/toolchain/jdk-21.0.12.1+1/bin/javac.exe'),'@'+str(args)],check=True)
with zipfile.ZipFile(base) as z:old={n:z.read(n) for n in z.namelist()}
new=dict(old)
for f in classes.rglob('*.class'):
 assert f.name.split('$')[0].split('.')[0] in names;new[f.relative_to(classes).as_posix()]=f.read_bytes()
version='0.7.0-preview.155-compact-vehicle-models'
for n in ['META-INF/neoforge.mods.toml','META-INF/MANIFEST.MF']:new[n]=old[n].replace(b'0.7.0-preview.154-industrial-performance',version.encode())
changed=[n for n in old if old[n]!=new[n]]
assert all(n.startswith('pro/erez/interstice/client/') or n in ['META-INF/neoforge.mods.toml','META-INF/MANIFEST.MF'] for n in changed)
assert all(new[n]==v for n,v in old.items() if n.startswith(('assets/','data/','pro/erez/interstice/vehicle/','pro/erez/interstice/ship/')))
buf=io.BytesIO()
with zipfile.ZipFile(buf,'w',zipfile.ZIP_DEFLATED) as z:
 for n,data in sorted(new.items()):info=zipfile.ZipInfo(n,(2026,11,2,0,0,0));info.compress_type=zipfile.ZIP_DEFLATED;z.writestr(info,data)
digest=sha(buf.getvalue());jar=S/f'interstice-{version}-{digest[:10]}.jar';jar.write_bytes(buf.getvalue())
proof={'version':version,'jar':str(jar),'sha256':digest,'base_sha256':sha(base.read_bytes()),'changed_existing':changed,'added':[n for n in new if n not in old],'all_assets_data_preserved':True,'all_server_vehicle_and_ship_classes_preserved':True,'runtime_verified':False}
(S/'compact-candidate.json').write_text(json.dumps(proof,indent=2)+'\n',encoding='utf8');print(json.dumps(proof))
