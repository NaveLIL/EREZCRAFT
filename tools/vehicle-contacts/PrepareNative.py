from pathlib import Path
import argparse,hashlib,importlib.util,json,os,re,shutil,subprocess,zipfile
ROOT=Path(__file__).resolve().parents[2];LAUNCHER=Path('D:/repos/erezcraft');STAGE=ROOT/'.verification/vehicle-contacts-r1'
p=argparse.ArgumentParser();p.add_argument('name');a=p.parse_args();assert a.name.startswith('vehicle-contact-native-')
profile=ROOT/'.verification'/a.name;assert not profile.exists();profile.mkdir();candidate=json.loads((STAGE/'candidate.json').read_text('utf-8'))
base=ROOT/'.verification/rd01-native-r23';shutil.copyfile(base/'base-manifest.json',profile/'base-manifest.json')
client=ROOT/'.verification/hummer-release/client'
envelope=json.loads((profile/'base-manifest.json').read_text());import base64;manifest=json.loads(base64.b64decode(envelope['payload']));assert manifest['sequence']==42
for row in manifest['files']:
 src=client/row['path'];assert hashlib.sha256(src.read_bytes()).hexdigest()==row['sha256']
 if row['path'].startswith('mods/interstice-'):continue
 dest=profile/row['path'];dest.parent.mkdir(parents=True,exist_ok=True)
 if row['path'].startswith('mods/'):os.link(src,dest)
 else:shutil.copyfile(src,dest)
shutil.copyfile(candidate['jar'],profile/'mods'/Path(candidate['jar']).name)
spec=importlib.util.spec_from_file_location('settings',ROOT/'tools/verification_settings.py');settings=importlib.util.module_from_spec(spec);spec.loader.exec_module(settings)
owner=Path(json.loads((ROOT/'.verification/settings-audio-r1/owner-path.json').read_text())['instance'])
receipt=settings.seed_options(owner,profile,{'renderDistance':8,'simulationDistance':5,'guiScale':2,'maxFps':60,'enableVsync':'false','fullscreen':'false','tutorialStep':'none'})
(profile/'inherited-settings.json').write_text(json.dumps(receipt,indent=2)+'\n','utf-8')
(profile/'contact-fixture.json').write_text(json.dumps(dict(candidate_sha256=hashlib.sha256((profile/'mods/erezcraft-client-ui-0.5.0.jar').read_bytes()).hexdigest(),core=candidate,owner_profile_used=False)),'utf-8')
args=(ROOT/'.verification/rd01-native-r2/javac.args').read_text('utf-8');cp=(STAGE/'classes').as_posix()+';'+re.search(r'-cp "([^"]+)"',args).group(1)
classes=profile/'check-classes';classes.mkdir();argfile=profile/'javac.args';argfile.write_text('-proc:none\n-encoding UTF-8\n-cp "'+cp+'"\n-d "'+classes.as_posix()+'"\n"'+(Path(__file__).with_name('VehicleContactClient.java')).as_posix()+'"\n','utf-8')
subprocess.run([str(ROOT/'.verification/toolchain/jdk-21.0.12.1+1/bin/javac.exe'),'@'+str(argfile)],check=True)
with zipfile.ZipFile(STAGE/'erez-vehicle-contact-check.jar') as z:entries={n:z.read(n) for n in z.namelist()}
for f in classes.rglob('*.class'):entries[f.relative_to(classes).as_posix()]=f.read_bytes()
with zipfile.ZipFile(profile/'mods/erez-vehicle-contact-check.jar','w') as z:
 for n,b in entries.items():z.writestr(n,b)
runner=profile/'runner';(runner/'src').mkdir(parents=True)
t=(ROOT/'tools/menu-ui-smoke/main.rs').read_text().replace('/.verification/menu-native-','/.verification/vehicle-contact-native-').replace('manifest.sequence,35','manifest.sequence,42').replace('menu-fixture.json','contact-fixture.json').replace('client-ui-0.2.0','client-ui-0.5.0').replace('MenuProbe','ContactProbe').replace('menu-validation.json','vehicle-contact-validation.json').replace('from_secs(600)','from_secs(900)').replace('&profile,6144,','&profile,8192,')
(runner/'src/main.rs').write_text(t);(runner/'Cargo.toml').write_text('''[package]
name="vehicle-contact-native-check"
version="0.1.0"
edition="2021"
[dependencies]
erezcraft-core={path="D:/repos/erezcraft/crates/launcher-core"}
serde_json="1"
uuid={version="1",features=["v4"]}
[patch.crates-io]
portablemc={path="D:/repos/erezcraft/vendor/portablemc"}
''')
print('CONTACT_NATIVE_READY',profile)
