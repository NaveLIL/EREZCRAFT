from pathlib import Path
import hashlib,json,re,shutil,subprocess,sys,zipfile
R=Path(__file__).resolve().parents[2];W=R/'.verification/comfort53';B=R/'.verification/dark-theme/client';P=R/'.verification/comfort53-probe-r1'
sys.path.insert(0,str(R/'tools'));from verification_settings import seed_options
rows=json.loads((W/'downloads.json').read_text());h=json.loads((W/'heracles-download.json').read_text());rows=[r for r in rows if r['project']!='odyssey-quests']+[h];(W/'downloads.json').write_text(json.dumps(rows,indent=2)+'\n')
for src in B.rglob('*'):
 if src.is_file():
  dst=P/src.relative_to(B);dst.parent.mkdir(parents=True,exist_ok=True);shutil.copyfile(src,dst)
for row in rows:shutil.copyfile(W/row['name'],P/'mods'/row['name'])
owner=Path(json.loads((R/'.verification/settings-audio-r1/owner-path.json').read_text())['instance'])
receipt=seed_options(owner,P,{'lang':'ru_ru','resourcePacks':'["vanilla","mod_resources","file/erezcraft-dark-mode.zip"]','fullscreen':'false','guiScale':'3','renderDistance':'6','simulationDistance':'4','pauseOnLostFocus':'false','maxFps':'60'})
(W/'preferences-probe.json').write_text(json.dumps(receipt,indent=2));(P/'config/erezcraft-dark-theme.initialized').write_text('Owned probe\n');(P/'config/iris.properties').write_text('enableShaders=false\nshaderPack=ComplementaryReimagined_r5.9.3.zip\n')
cp=re.search(r'(?m)^-(?:cp|classpath)\s+"([^"]+)"',(R/'.verification/localization49/ui-classes.args').read_text(encoding='utf8'))[1]+';'+(W/h['name']).as_posix()
classes=W/'probe-classes';classes.mkdir(exist_ok=True);args=W/'probe.args';args.write_text('-proc:none\n-encoding UTF-8\n-cp "'+cp+'"\n-d "'+classes.as_posix()+'"\n"'+(R/'tools/comfort53/RegistryProbe.java').as_posix()+'"\n')
subprocess.run([str(R/'.verification/toolchain/jdk-21.0.12.1+1/bin/javac.exe'),'@'+str(args)],check=True)
with zipfile.ZipFile(P/'mods/comfort-probe.jar','w',zipfile.ZIP_DEFLATED) as z:
 for src in classes.rglob('*.class'):z.write(src,src.relative_to(classes).as_posix())
 z.writestr('META-INF/neoforge.mods.toml','modLoader="javafml"\nloaderVersion="[4,)"\nlicense="Apache-2.0"\n[[mods]]\nmodId="erez_comfort_probe"\nversion="1"\ndisplayName="Owned upstream registry diagnostic"\n')
shutil.copyfile(R/'.verification/dark-theme/signed/releases/archipelago/techmagic-0-1-0-alpha-52-dark-theme/manifest.json',P/'base-manifest.json')
(P/'comfort-fixture.json').write_text(json.dumps({'candidate_sha256':hashlib.sha256((P/'mods/erezcraft-client-ui-0.5.0.jar').read_bytes()).hexdigest()}))
runner=W/'runner';(runner/'src').mkdir(parents=True,exist_ok=True)
for n in ['Cargo.toml','Cargo.lock']:shutil.copyfile(R/'.verification/dark-theme/runner'/n,runner/n)
p=runner/'Cargo.toml';p.write_text(p.read_text().replace('social-native-check','comfort53-native-check'))
s=(R/'.verification/dark-theme/runner/src/main.rs').read_text().replace('/.verification/dark-theme-native-','/.verification/comfort53-').replace('manifest.sequence,51','manifest.sequence,52').replace('dark-fixture.json','comfort-fixture.json')
a=s.index('let proof_path=');b=s.index('let proof:serde_json::Value=',a);s=s[:a]+'let proof_path=profile.join("comfort53-validation.json");'+s[b:];(runner/'src/main.rs').write_text(s)
print('Original Heracles diagnostic prepared, production unchanged')
