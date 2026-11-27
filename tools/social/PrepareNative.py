"""Prepare a new disposable full client and compile its acceptance fixture."""
from pathlib import Path
import argparse,base64,hashlib,importlib.util,json,os,shutil,subprocess,zipfile
R=Path(__file__).resolve().parents[2];S=R/'.verification/social-economy-r1'
p=argparse.ArgumentParser();p.add_argument('name');p.add_argument('--compact',action='store_true');a=p.parse_args();assert a.name.startswith('social-native-') and a.name.replace('-','').isalnum()
profile=R/'.verification'/a.name;assert not profile.exists()
cp=(S/'runtime.args').read_text(encoding='utf8').split('-cp "',1)[1].split('"',1)[0]+';'+(S/'erez-social-0.1.0.jar').as_posix()
with zipfile.ZipFile(next((S/'downloads').glob('emotecraft*.jar'))) as z:
 for name in z.namelist():
  if name.endswith('.jar') and 'player-animation' in name:
   target=S/'compile-playeranimator.jar';target.write_bytes(z.read(name));cp+=';'+target.as_posix()
classes=S/'native-classes';classes.mkdir(exist_ok=True);args=S/'native.args'
args.write_text('-proc:none\n-encoding UTF-8\n-cp "'+cp+'"\n-d "'+classes.as_posix()+'"\n'+''.join('"'+(R/'tools/social'/n).as_posix()+'"\n' for n in ['NativeCheck.java','ModelParity.java']),encoding='utf8')
subprocess.run([str(R/'.verification/toolchain/jdk-21.0.12.1+1/bin/javac.exe'),'@'+str(args)],check=True)
fixture=S/'erez-social-native.jar'
with zipfile.ZipFile(fixture,'w',zipfile.ZIP_DEFLATED) as z:
 for f in classes.rglob('*.class'):z.write(f,f.relative_to(classes).as_posix())
 z.writestr('META-INF/neoforge.mods.toml','modLoader="javafml"\nloaderVersion="[4,)"\nlicense="Apache-2.0"\n[[mods]]\nmodId="erez_social_native"\nversion="1"\ndisplayName="Owned social native acceptance"\n')
profile.mkdir();(profile/'.owned-social-native').write_text('Disposable client: no owner world or credentials.\n')
source=S/'client';sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
candidate=json.loads((S/'client-candidate.json').read_text(encoding='utf8'))
for rel,digest in candidate['files'].items():
 src=source/rel;assert sha(src)==digest;to=profile/rel;to.parent.mkdir(parents=True,exist_ok=True)
 if a.compact and rel.startswith('mods/interstice-'):continue
 if src.suffix in ['.jar','.zip']:os.link(src,to)
 else:shutil.copyfile(src,to)
shutil.copyfile(fixture,profile/'mods'/fixture.name)
if a.compact:
 compact=json.loads((S/'compact-candidate.json').read_text(encoding='utf8'));core=Path(compact['jar']);assert sha(core)==compact['sha256'];os.link(core,profile/'mods'/core.name)
 original=next((R/'.verification/create-expansion-release/client/mods').glob('interstice-*.jar'));(profile/'parity').mkdir();os.link(original,profile/'parity/base-core154.jar')
manifest=Path('D:/repos/erezcraft/.local/files-release/public/releases/archipelago/techmagic-0-1-0-alpha-45-create-expansion/manifest.json').read_bytes()
envelope=json.loads(manifest);payload=base64.b64decode(envelope['payload']);data=json.loads(payload)
from cryptography.hazmat.primitives.asymmetric.ed25519 import Ed25519PublicKey
config=json.loads(Path('D:/repos/erezcraft/config/launcher.downloads.json').read_text(encoding='utf8'));Ed25519PublicKey.from_public_bytes(base64.b64decode(config['publicKey'])).verify(base64.b64decode(envelope['signature']),payload)
assert data['sequence']==45 and len(data['files'])==99;(profile/'base-manifest.json').write_bytes(manifest)
spec=importlib.util.spec_from_file_location('settings',R/'tools/verification_settings.py');settings=importlib.util.module_from_spec(spec);spec.loader.exec_module(settings)
owner=Path(json.loads((R/'.verification/settings-audio-r1/owner-path.json').read_text(encoding='utf8'))['instance'])
receipt=settings.seed_options(owner,profile,{'renderDistance':8,'simulationDistance':5,'guiScale':2,'maxFps':260,'enableVsync':'false','fullscreen':'false','tutorialStep':'none'})
(profile/'inherited-settings.json').write_text(json.dumps(receipt,indent=2)+'\n',encoding='utf8')
(profile/'social-fixture.json').write_text(json.dumps({'candidate_sha256':sha(profile/'mods/erezcraft-client-ui-0.5.0.jar'),'social_sha256':sha(profile/'mods/erez-social-0.1.0.jar'),'fixture_sha256':sha(fixture)}),encoding='utf8')
packs=list((profile/'shaderpacks').glob('Complementary*.zip'));assert len(packs)==1
(profile/'config/iris.properties').write_text('shaderPack='+packs[0].name+'\nenableShaders=false\n',encoding='utf8')
runner=profile/'runner';(runner/'src').mkdir(parents=True)
t=(R/'tools/menu-ui-smoke/main.rs').read_text(encoding='utf8').replace('/.verification/menu-native-','/.verification/social-native-').replace('manifest.sequence,35','manifest.sequence,45').replace('menu-fixture.json','social-fixture.json').replace('client-ui-0.2.0','client-ui-0.5.0').replace('MenuProbe','SocialProbe').replace('menu-validation.json','social-native-validation.json').replace('from_secs(600)','from_secs(1000)').replace('&profile,6144,','&profile,10240,')
(runner/'src/main.rs').write_text(t,encoding='utf8')
(runner/'Cargo.toml').write_text('''[package]
name="social-native-check"
version="0.1.0"
edition="2021"
[workspace]
resolver="2"
[dependencies]
erezcraft-core={path="D:/repos/erezcraft/crates/launcher-core"}
serde_json="1"
uuid={version="1",features=["v4"]}
[patch.crates-io]
portablemc={path="D:/repos/erezcraft/vendor/portablemc"}
''',encoding='utf8')
# Reuse the prior acceptance lock rather than silently refreshing transitive build dependencies.
lock=(R/'.verification/expansion-native-r1/runner/Cargo.lock').read_text(encoding='utf8').replace('name = "renderbench-native-check"','name = "social-native-check"')
(runner/'Cargo.lock').write_text(lock,encoding='utf8')
print(json.dumps({'prepared':str(profile),'client_runtime_jars':len(list((profile/'mods').glob('*.jar'))),'owner_settings_written':False,'worlds_copied':False}))
