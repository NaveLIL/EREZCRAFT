from pathlib import Path
import hashlib,io,json,re,subprocess,zipfile
ROOT=Path(__file__).resolve().parents[2];STAGE=ROOT/'.verification/renderbench-r1';sha=lambda b:hashlib.sha256(b).hexdigest()
base=json.loads((STAGE/'mesh-candidate.json').read_text());assert sha(Path(base['jar']).read_bytes())==base['sha256']
with zipfile.ZipFile(base['jar']) as z:old={n:z.read(n) for n in z.namelist()}
cp=Path(base['jar']).as_posix()+';'+re.search(r'-cp "([^"]+)"',(ROOT/'.verification/rd01-native-r2/javac.args').read_text()).group(1)
classes=STAGE/'shader-candidate-classes';classes.mkdir(exist_ok=True);sources=[ROOT/f'src/main/java/pro/erez/interstice/client/{name}.java' for name in ['VehicleQuadBatch','VehicleShaderQuads']]
args=STAGE/'shader-candidate.args';args.write_text('-proc:none\n-encoding UTF-8\n-cp "'+cp+'"\n-d "'+classes.as_posix()+'"\n'+'\n'.join('"'+p.as_posix()+'"' for p in sources)+'\n')
subprocess.run([str(ROOT/'.verification/toolchain/jdk-21.0.12.1+1/bin/javac.exe'),'@'+str(args)],check=True)
new=dict(old)
for p in classes.rglob('*.class'):new[p.relative_to(classes).as_posix()]=p.read_bytes()
version='0.7.0-preview.153-vehicle-shader-batch'
for n in ['META-INF/neoforge.mods.toml','META-INF/MANIFEST.MF']:new[n]=old[n].replace(base['version'].encode(),version.encode())
changed=[n for n in old if new[n]!=old[n]];assert set(changed)=={'META-INF/neoforge.mods.toml','pro/erez/interstice/client/VehicleQuadBatch.class'},changed
buf=io.BytesIO()
with zipfile.ZipFile(buf,'w',zipfile.ZIP_DEFLATED) as z:
 for n,b in sorted(new.items()):i=zipfile.ZipInfo(n,(2026,11,2,0,0,0));i.compress_type=zipfile.ZIP_DEFLATED;z.writestr(i,b)
digest=sha(buf.getvalue());jar=STAGE/f'interstice-{version}-{digest[:10]}.jar';jar.write_bytes(buf.getvalue())
info=dict(version=version,jar=str(jar),sha256=digest,base_sha256=base['sha256'],changed_existing=changed,added=[n for n in new if n not in old],preserved=sum(new[n]==v for n,v in old.items()),all_models_textures_data_physics_network_preserved=True,production_changed=False)
(STAGE/'shader-candidate.json').write_text(json.dumps(info,indent=2)+'\n');print(json.dumps(info))
