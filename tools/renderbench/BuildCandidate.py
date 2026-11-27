from pathlib import Path
import hashlib,io,json,re,subprocess,zipfile
ROOT=Path(__file__).resolve().parents[2];STAGE=ROOT/'.verification/renderbench-r1';STAGE.mkdir(exist_ok=True)
baseinfo=json.loads((ROOT/'.verification/industrial-bootstrap-r1/candidate.json').read_text());base=Path(baseinfo['jar']);sha=lambda b:hashlib.sha256(b).hexdigest();assert sha(base.read_bytes())==baseinfo['sha256']
with zipfile.ZipFile(base) as z:old={n:z.read(n) for n in z.namelist()}
args=(ROOT/'.verification/rd01-native-r2/javac.args').read_text();cp=base.as_posix()+';'+re.search(r'-cp "([^"]+)"',args).group(1)
classes=STAGE/'candidate-classes';classes.mkdir(exist_ok=True)
names=['VehicleQuadBatch','SodiumVehicleQuadBatch','HummerRenderer','Rd01Renderer'];sources=[ROOT/f'src/main/java/pro/erez/interstice/client/{n}.java' for n in names]
file=STAGE/'candidate-javac.args';file.write_text('-proc:none\n-encoding UTF-8\n-cp "'+cp+'"\n-d "'+classes.as_posix()+'"\n'+'\n'.join('"'+p.as_posix()+'"' for p in sources)+'\n')
subprocess.run([str(ROOT/'.verification/toolchain/jdk-21.0.12.1+1/bin/javac.exe'),'@'+str(file)],check=True)
new=dict(old)
for p in classes.rglob('*.class'):
 if '$' not in p.name:new[p.relative_to(classes).as_posix()]=p.read_bytes()
version='0.7.0-preview.151-vehicle-batch'
for n in ['META-INF/neoforge.mods.toml','META-INF/MANIFEST.MF']:new[n]=old[n].replace(baseinfo['version'].encode(),version.encode())
changed=[n for n in old if new[n]!=old[n]];assert set(changed)<={'META-INF/neoforge.mods.toml','META-INF/MANIFEST.MF','pro/erez/interstice/client/HummerRenderer.class','pro/erez/interstice/client/Rd01Renderer.class'},changed
assert all(new[n]==v for n,v in old.items() if n.startswith(('assets/','data/')))
buf=io.BytesIO()
with zipfile.ZipFile(buf,'w',zipfile.ZIP_DEFLATED) as z:
 for n,b in sorted(new.items()):i=zipfile.ZipInfo(n,(2026,11,1,0,0,0));i.compress_type=zipfile.ZIP_DEFLATED;z.writestr(i,b)
digest=sha(buf.getvalue());jar=STAGE/f'interstice-{version}-{digest[:10]}.jar';jar.write_bytes(buf.getvalue())
info=dict(version=version,jar=str(jar),sha256=digest,base_sha256=baseinfo['sha256'],changed_existing=changed,added=[n for n in new if n not in old],preserved=sum(new[n]==v for n,v in old.items()),all_assets_data_preserved=True,production_changed=False)
(STAGE/'optimized-candidate.json').write_text(json.dumps(info,indent=2)+'\n');print(json.dumps(info))
