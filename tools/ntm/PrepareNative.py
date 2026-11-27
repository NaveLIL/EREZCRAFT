"""Prepare one disposable alpha46 + NTM client; inherit owner sound settings read-only."""
from pathlib import Path
import argparse,base64,hashlib,importlib.util,json,os,shutil,subprocess,zipfile
ROOT=Path(__file__).resolve().parents[2];OUT=ROOT/'.verification/ntm-r1'
p=argparse.ArgumentParser();p.add_argument('name');p.add_argument('--heap-mib',type=int,default=10240);p.add_argument('--vehicle-core',action='store_true');a=p.parse_args();assert a.name.startswith('ntm-native-') and a.name.replace('-','').isalnum()
# The owner's applications stay open. A smaller heap is allowed only in this
# disposable fixture; it does not edit launcher defaults or graphics quality.
assert 6144<=a.heap_mib<=10240
profile=ROOT/'.verification'/a.name;assert not profile.exists()
info=json.loads((OUT/'candidate.json').read_text())
cp=(ROOT/'.verification/create-expansion-r1/compile-classpath.txt').read_text(encoding='utf-8').strip()+';'+(OUT/info['name']).as_posix()
classes=OUT/'native-classes';classes.mkdir(exist_ok=True)
args=OUT/'native.args';args.write_text('-proc:none\n-encoding UTF-8\n-cp "'+cp+'"\n-d "'+classes.as_posix()+'"\n"'+(ROOT/'tools/ntm/NativeCheck.java').as_posix()+'"\n',encoding='utf-8')
subprocess.run([str(ROOT/'.verification/toolchain/jdk-21.0.12.1+1/bin/javac.exe'),'@'+str(args)],check=True)
fixture=OUT/'erez-ntm-native.jar'
with zipfile.ZipFile(fixture,'w',zipfile.ZIP_DEFLATED) as z:
    for f in classes.rglob('*.class'):z.write(f,f.relative_to(classes).as_posix())
    z.writestr('META-INF/neoforge.mods.toml','modLoader="javafml"\nloaderVersion="[4,)"\nlicense="Apache-2.0"\n[[mods]]\nmodId="erez_ntm_native"\nversion="1"\ndisplayName="Disposable NTM native check"\n')
profile.mkdir();(profile/'.owned-ntm-native').write_text('Disposable NTM client: no player worlds or credentials.\n')
source=ROOT/'.verification/social-economy-r1/client';candidate=json.loads((source.parent/'client-candidate.json').read_text())
sha=lambda f:hashlib.sha256(f.read_bytes()).hexdigest()
for rel,digest in candidate['files'].items():
    src=source/rel;assert sha(src)==digest;dest=profile/rel;dest.parent.mkdir(parents=True,exist_ok=True)
    if src.suffix in ['.jar','.zip']:os.link(src,dest)
    else:shutil.copyfile(src,dest)
core=None
if a.vehicle_core:
    core=json.loads((OUT/'vehicle-core-candidate.json').read_text());replacement=Path(core['jar']);assert sha(replacement)==core['sha256']
    old=next((profile/'mods').glob('interstice-*.jar'));assert sha(old)==core['base_sha256'];old.unlink();shutil.copyfile(replacement,profile/'mods'/replacement.name)
compat=json.loads((OUT/'compat-candidate.json').read_text())
assert sha(Path(compat['jar']))==compat['sha256']
for f in [fixture,OUT/info['name'],Path(compat['jar']),next(OUT.glob('colorwheel-neoforge-1.3.2*.jar'))]:shutil.copyfile(f,profile/'mods'/f.name)
(profile/'config/hbm-content.toml').write_text('[foreign_mods]\nenabled=false\n')
(profile/'config/hbm-runtime.toml').write_text('[explosions]\nmk5_algorithm=2\nmk5_millis_per_tick=8\nchunks_in_flight=8\nmax_threads=1\n')
manifest=Path('D:/repos/erezcraft/.local/files-release/public/releases/archipelago/techmagic-0-1-0-alpha-46-social-economy/manifest.json').read_bytes()
envelope=json.loads(manifest);payload=base64.b64decode(envelope['payload']);data=json.loads(payload)
from cryptography.hazmat.primitives.asymmetric.ed25519 import Ed25519PublicKey
config=json.loads(Path('D:/repos/erezcraft/config/launcher.downloads.json').read_text(encoding='utf-8'));Ed25519PublicKey.from_public_bytes(base64.b64decode(config['publicKey'])).verify(base64.b64decode(envelope['signature']),payload)
assert data['sequence']==46 and len(data['files'])==111
assert candidate['files']=={row['path']:row['sha256'] for row in data['files']},'Use all signed alpha46 base files exactly'
(profile/'base-manifest.json').write_bytes(manifest)
spec=importlib.util.spec_from_file_location('settings',ROOT/'tools/verification_settings.py');settings=importlib.util.module_from_spec(spec);spec.loader.exec_module(settings)
owner=Path(json.loads((ROOT/'.verification/settings-audio-r1/owner-path.json').read_text(encoding='utf-8'))['instance'])
receipt=settings.seed_options(owner,profile,{'renderDistance':8,'simulationDistance':5,'guiScale':2,'maxFps':260,'enableVsync':'false','fullscreen':'false','tutorialStep':'none'})
(profile/'inherited-settings.json').write_text(json.dumps(receipt,indent=2),encoding='utf-8')
(profile/'ntm-fixture.json').write_text(json.dumps({'candidate_sha256':sha(profile/'mods/erezcraft-client-ui-0.5.0.jar'),'ntm_sha256':info['sha256'],'compat_sha256':compat['sha256'],'fixture_sha256':sha(fixture),'vehicle_core':core}))
packs=list((profile/'shaderpacks').glob('Complementary*.zip'));assert len(packs)==1
(profile/'config/iris.properties').write_text('shaderPack='+packs[0].name+'\nenableShaders=false\n')
runner=profile/'runner';(runner/'src').mkdir(parents=True)
t=(ROOT/'tools/menu-ui-smoke/main.rs').read_text().replace('/.verification/menu-native-','/.verification/ntm-native-').replace('manifest.sequence,35','manifest.sequence,46').replace('menu-fixture.json','ntm-fixture.json').replace('client-ui-0.2.0','client-ui-0.5.0').replace('MenuProbe','NtmProbe').replace('menu-validation.json','ntm-native-validation.json').replace('from_secs(600)','from_secs(1000)').replace('&profile,6144,',f'&profile,{a.heap_mib},')
(runner/'src/main.rs').write_text(t)
(runner/'Cargo.toml').write_text((ROOT/'.verification/social-native-r3/runner/Cargo.toml').read_text().replace('social-native-check','ntm-native-check'))
(runner/'Cargo.lock').write_text((ROOT/'.verification/social-native-r3/runner/Cargo.lock').read_text().replace('name = "social-native-check"','name = "ntm-native-check"'))
print(json.dumps({'profile':str(profile),'jars':len(list((profile/'mods').glob('*.jar'))),'owner_settings_written':False}))
