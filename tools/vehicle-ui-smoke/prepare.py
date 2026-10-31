"""Isolated native vehicle UI check, exact signed alpha.36 plus candidate UI only."""
import argparse,base64,hashlib,io,json,os,shutil,subprocess,urllib.request,zipfile
from pathlib import Path
p=argparse.ArgumentParser();p.add_argument('name');p.add_argument('--compile-only',action='store_true');p.add_argument('--settings-source');a=p.parse_args()
root=Path(__file__).resolve().parents[2];profile=root/'.verification'/a.name
assert a.name.startswith('vehicle-native-') and profile.parent==root/'.verification'
launcher=Path('D:/repos/erezcraft')
if a.compile_only:
 assert (profile/'vehicle-fixture.json').is_file() and not (profile/'saves').exists()
else:
 assert not profile.exists()
 assert a.settings_source, 'Pass the owner-designated settings profile; fresh tests must inherit personal preferences'
 raw=urllib.request.urlopen('https://files.erezcraft.com/releases/archipelago/techmagic-0-1-0-alpha-36-branding/manifest.json',timeout=30).read()
 envelope=json.loads(raw);payload=base64.b64decode(envelope['payload']);m=json.loads(payload);assert m['sequence']==36 and len(m['files'])==91
 from cryptography.hazmat.primitives.asymmetric.ed25519 import Ed25519PublicKey
 launcher=Path('D:/repos/erezcraft');config=json.loads((launcher/'config/launcher.downloads.json').read_text());Ed25519PublicKey.from_public_bytes(base64.b64decode(config['publicKey'])).verify(base64.b64decode(envelope['signature']),payload)
 profile.mkdir();(profile/'base-manifest.json').write_bytes(raw)
 for row in m['files']:
  source=root/'.verification/menu-branding-release/client'/row['path'];assert hashlib.sha256(source.read_bytes()).hexdigest()==row['sha256']
  if row['path']=='mods/erezcraft-client-ui-0.2.0.jar':continue
  dest=profile/row['path'];dest.parent.mkdir(parents=True,exist_ok=True);shutil.copyfile(source,dest)
 candidate=root/'build/libs/erezcraft-client-ui-0.3.0.jar';shutil.copyfile(candidate,profile/'mods'/candidate.name)
 marker=profile/'config/erezcraft-pack.json';d=json.loads(marker.read_text());d['packVersion']='0.1.0-alpha.37';d['deliveryRelease']=37;marker.write_text(json.dumps(d,indent=2)+'\n',encoding='utf8')
 assert len(list((profile/'mods').glob('*.jar')))==81
 (profile/'vehicle-fixture.json').write_text(json.dumps({'candidate_sha256':hashlib.sha256(candidate.read_bytes()).hexdigest(),'source_sequence':36,'full_pack_jars':81,'owner_profile_used':False},indent=2),encoding='utf8')
 import importlib.util
 spec=importlib.util.spec_from_file_location('verification_settings',root/'tools/verification_settings.py');settings=importlib.util.module_from_spec(spec);spec.loader.exec_module(settings)
 receipt=settings.seed_options(a.settings_source,profile,{'renderDistance':4,'simulationDistance':5,'guiScale':2,'maxFps':60,'enableVsync':'false','fullscreen':'false','tutorialStep':'none'})
 (profile/'inherited-settings.json').write_text(json.dumps(receipt,indent=2)+'\n',encoding='utf8')
classes=profile/'check-classes';classes.mkdir(exist_ok=True);libs=profile/'check-libs';libs.mkdir(exist_ok=True);seen=set()
def nested(raw):
 with zipfile.ZipFile(io.BytesIO(raw)) as z:
  for name in z.namelist():
   if name.endswith('.jar'):
    b=z.read(name);h=hashlib.sha256(b).hexdigest()
    if h not in seen:seen.add(h);(libs/(h[:12]+'-'+Path(name).name)).write_bytes(b);nested(b)
for jar in (profile/'mods').glob('*.jar'):nested(jar.read_bytes())
mapped=Path('C:/Users/Dimon/.gradle/caches/neoformruntime/intermediate_results/compiledWithNeoForge_be31facac60e1172cb3289c2502b08c0f3fc786a_output.jar');assert mapped.is_file()
deps=[mapped,*[Path(x) for x in (root/'build/moddev/studioKizyaLegacyClasspath.txt').read_text().splitlines()],*sorted((profile/'mods').glob('*.jar')),*libs.glob('*.jar')]
sources=[Path(__file__).with_name('VehicleUiCheck.java'),launcher/'tools/ocean-smoke/NativeChunkSettler.java']
args=profile/'javac.args';args.write_text('-proc:none\n-encoding UTF-8\n-cp "'+os.pathsep.join(f.as_posix() for f in deps)+'"\n-d "'+classes.as_posix()+'"\n'+'\n'.join('"'+f.as_posix()+'"' for f in sources)+'\n',encoding='utf8')
subprocess.run([str(root/'.verification/toolchain/jdk-21.0.12.1+1/bin/javac.exe'),'@'+str(args)],check=True)
with zipfile.ZipFile(profile/'mods/erez-vehicle-check.jar','w') as z:
 for f in classes.rglob('*.class'):z.write(f,f.relative_to(classes).as_posix())
 z.writestr('META-INF/neoforge.mods.toml','modLoader="javafml"\nloaderVersion="[4,)"\nlicense="Apache-2.0"\n[[mods]]\nmodId="erez_vehicle_check"\nversion="1"\ndisplayName="Owned vehicle UI check"\n')
runner=profile/'runner';(runner/'src').mkdir(parents=True,exist_ok=True)
text=(root/'tools/menu-ui-smoke/main.rs').read_text().replace('/.verification/menu-native-','/.verification/vehicle-native-').replace('manifest.sequence,35','manifest.sequence,36').replace('menu-fixture.json','vehicle-fixture.json').replace('client-ui-0.2.0','client-ui-0.3.0').replace('MenuProbe','VehicleProbe').replace('menu-validation.json','vehicle-validation.json').replace('from_secs(600)','from_secs(1100)')
(runner/'src/main.rs').write_text(text,encoding='utf8')
(runner/'Cargo.toml').write_text('''[package]
name="vehicle-native-check"
version="0.1.0"
edition="2021"
[dependencies]
erezcraft-core={path="D:/repos/erezcraft/crates/launcher-core"}
serde_json="1"
uuid={version="1",features=["v4"]}
[patch.crates-io]
portablemc={path="D:/repos/erezcraft/vendor/portablemc"}
''',encoding='utf8')
print('FULL_PACK_VEHICLE_PROFILE_READY',profile)
