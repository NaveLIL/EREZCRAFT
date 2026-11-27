from pathlib import Path
import hashlib,json,os,shutil,subprocess,sys,zipfile
R=Path(__file__).resolve().parents[2];S=R/'.verification/shader-startup-r1';profile=R/'.verification/ntm-native-shader-r1'
assert not profile.exists()
load=lambda p:json.loads(p.read_text())
candidate=load(S/'candidate.json');source=load(R/'.verification/ntm-r1/release47-candidate.json')
sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
profile.mkdir()
for rel,digest in source['files'].items():
 src=Path(source['root'])/rel;assert sha(src)==digest
 dst=profile/rel;dst.parent.mkdir(parents=True,exist_ok=True)
 if src.suffix in {'.jar','.zip'}:os.link(src,dst)
 else:shutil.copyfile(src,dst)
old=next((profile/'mods').glob('interstice-*.jar'));assert sha(old)==candidate['base_sha256'];old.unlink()
shutil.copyfile(candidate['jar'],profile/'mods'/Path(candidate['jar']).name)
sys.path.insert(0,str(R/'tools'));from verification_settings import seed_options
owner=Path(load(R/'.verification/settings-audio-r1/owner-path.json')['instance'])
receipt=seed_options(owner,profile,{'renderDistance':8,'simulationDistance':5,'guiScale':2,'maxFps':120,'enableVsync':'false','fullscreen':'false','tutorialStep':'none'})
(profile/'inherited-settings.json').write_text(json.dumps(receipt,indent=2))
(profile/'config/iris.properties').write_text('shaderPack=ComplementaryReimagined_r5.9.3.zip\nenableShaders=true\n')
cp=Path(candidate['jar']).as_posix()+';'+(R/'.verification/create-expansion-r1/compile-classpath.txt').read_text().strip()
classes=S/'native-classes';classes.mkdir(exist_ok=True);args=S/'native.args'
args.write_text('-proc:none\n-encoding UTF-8\n-cp "'+cp+'"\n-d "'+classes.as_posix()+'"\n"'+(R/'tools/shader-startup/NativeCheck.java').as_posix()+'"\n')
subprocess.run([str(R/'.verification/toolchain/jdk-21.0.12.1+1/bin/javac.exe'),'@'+str(args)],check=True)
with zipfile.ZipFile(profile/'mods/erez-shader-probe.jar','w',zipfile.ZIP_DEFLATED) as z:
 for p in classes.rglob('*.class'):z.write(p,p.relative_to(classes).as_posix())
 z.writestr('META-INF/neoforge.mods.toml','modLoader="javafml"\nloaderVersion="[4,)"\nlicense="Apache-2.0"\n[[mods]]\nmodId="erez_shader_probe"\nversion="1"\ndisplayName="Disposable shader startup verification"\n')
shutil.copyfile(R/'.verification/ntm-native-r21/base-manifest.json',profile/'base-manifest.json')
(profile/'ntm-fixture.json').write_text(json.dumps({'candidate_sha256':sha(profile/'mods/erezcraft-client-ui-0.5.0.jar'),'core':candidate}))
(profile/'.ntm-network-address').write_text('Unused runner marker; no server connection.\n')
(profile/'.owned-ntm-native').write_text('Isolated shader startup check; no credentials/worlds.\n')
print(json.dumps({'profile':str(profile),'jars':len(list((profile/'mods').glob('*.jar'))),'owner_options_written':False}))
