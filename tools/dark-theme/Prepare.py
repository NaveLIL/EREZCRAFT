"""Build a minimal UI patch and an isolated, preference-inheriting native fixture."""
from pathlib import Path
import hashlib,json,os,re,shutil,subprocess,sys,zipfile,urllib.request
R=Path(__file__).resolve().parents[2]; W=R/'.verification/dark-theme'; B=R/'.verification/paired-social/client'
sys.path.insert(0,str(R/'tools'));from verification_settings import seed_options
sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
W.mkdir(exist_ok=True);C=W/'classes';C.mkdir(exist_ok=True)
pin=json.loads((R/'distribution/dark-theme.lock.json').read_text(encoding='utf8'))
pack=W/'Default-Dark-Mode-2025.5.0.zip'
if not pack.exists():
 with urllib.request.urlopen(pin['url'],timeout=90) as response: data=response.read()
 assert len(data)==pin['bytes'] and hashlib.sha256(data).hexdigest()==pin['sha256']
 pack.write_bytes(data)
assert sha(pack)==pin['sha256']
cp=re.search(r'(?m)^-(?:cp|classpath)\s+"([^"]+)"',(R/'.verification/localization49/ui-classes.args').read_text(encoding='utf8'))[1]
cp+=';'+str(B/'mods/erezcraft-client-ui-0.5.0.jar')+';'+str(next((B/'mods').glob('couplesmod*.jar')))
sources=[R/'src/clientUi/java/pro/erez/clientui/DarkTheme.java']+[R/f'src/clientUi/java/pro/erez/clientui/mixin/{n}.java' for n in ['DarkBookMixin','DarkBookEditMixin','CouplesJournalMixin']]+[R/'tools/dark-theme/NativeCheck.java']
args=W/'compile.args';args.write_text('-proc:none\n-encoding UTF-8\n-cp "'+cp.replace('\\','/')+'"\n-d "'+C.as_posix()+'"\n'+''.join('"'+s.as_posix()+'"\n' for s in sources),encoding='utf8')
subprocess.run([str(R/'.verification/toolchain/jdk-21.0.12.1+1/bin/javac.exe'),'@'+str(args)],check=True)
candidate=W/'client'
for src in B.rglob('*'):
 if not src.is_file():continue
 dst=candidate/src.relative_to(B);dst.parent.mkdir(parents=True,exist_ok=True)
 if not dst.exists():os.link(src,dst)
updates={p.relative_to(C).as_posix():p.read_bytes() for p in (C/'pro/erez/clientui').rglob('*.class')}
with zipfile.ZipFile(B/'mods/erezcraft-client-ui-0.5.0.jar') as z:
 config=json.loads(z.read('erezcraft-ui.mixins.json'))
 for n in ['DarkBookMixin','DarkBookEditMixin']:
  if n not in config['client']:config['client'].append(n)
 updates['erezcraft-ui.mixins.json']=(json.dumps(config,indent=2)+'\n').encode()
 temporary=W/'patched-ui.jar'
 with zipfile.ZipFile(temporary,'w',zipfile.ZIP_DEFLATED) as out:
  for entry in z.infolist():out.writestr(entry,updates.pop(entry.filename) if entry.filename in updates else z.read(entry))
  for name,data in updates.items():out.writestr(name,data)
os.replace(temporary,candidate/'mods/erezcraft-client-ui-0.5.0.jar')
dst=candidate/'resourcepacks/erezcraft-dark-mode.zip';shutil.copyfile(pack,dst)
p=candidate/'config/erezcraft-pack.json';d=json.loads(p.read_text());d.update(packVersion='0.1.0-alpha.52',deliveryRelease=52)
temp=W/'pack.json';temp.write_text(json.dumps(d,indent=2)+'\n');os.replace(temp,p)
profile=R/'.verification/dark-theme-native-r1';profile.mkdir(exist_ok=True)
for src in candidate.rglob('*'):
 if not src.is_file():continue
 dst=profile/src.relative_to(candidate);dst.parent.mkdir(parents=True,exist_ok=True);shutil.copyfile(src,dst)
if not (profile/'options.txt').exists():
 owner=Path(json.loads((R/'.verification/settings-audio-r1/owner-path.json').read_text())['instance'])
 receipt=seed_options(owner,profile,{'lang':'ru_ru','resourcePacks':'["vanilla","mod_resources"]','guiScale':'3','renderDistance':'6','simulationDistance':'4','fullscreen':'false','overrideWidth':'1280','overrideHeight':'800','pauseOnLostFocus':'false','maxFps':'60'})
 (W/'preferences.json').write_text(json.dumps(receipt,indent=2)+'\n')
(profile/'config/iris.properties').write_text('enableShaders=false\nshaderPack=ComplementaryReimagined_r5.9.3.zip\n')
with zipfile.ZipFile(profile/'mods/dark-theme-check.jar','w',zipfile.ZIP_DEFLATED) as z:
 for src in (C/'pro/erez/darktest').rglob('*.class'):z.write(src,src.relative_to(C).as_posix())
 z.writestr('META-INF/neoforge.mods.toml','modLoader="javafml"\nloaderVersion="[4,)"\nlicense="Apache-2.0"\n[[mods]]\nmodId="erez_dark_probe"\nversion="1"\ndisplayName="Dark theme isolated acceptance"\n')
shutil.copyfile(R/'.verification/paired-social/signed/releases/archipelago/techmagic-0-1-0-alpha-51-paired-social/manifest.json',profile/'base-manifest.json')
(profile/'dark-fixture.json').write_text(json.dumps({'candidate_sha256':sha(profile/'mods/erezcraft-client-ui-0.5.0.jar')}))
runner=W/'runner';(runner/'src').mkdir(parents=True,exist_ok=True)
for name in ['Cargo.toml','Cargo.lock']:shutil.copyfile(R/'.verification/female-gender/runner'/name,runner/name)
source=(R/'.verification/female-gender/runner/src/main.rs').read_text().replace('/.verification/ntm-native-wildfire','/.verification/dark-theme-native-').replace('manifest.sequence,49','manifest.sequence,51').replace('wildfire-fixture.json','dark-fixture.json').replace('ntm-native-wildfirevalidation.json','dark-theme-validation.json')
source=source.replace('let proof:serde_json::Value=', 'let proof_path=profile.join(if profile.join("dark-theme-cold.json").exists(){"dark-theme-cold.json"}else{"dark-theme-validation.json"});let proof:serde_json::Value=').replace('profile.join("dark-theme-validation.json"))?', 'proof_path)?')
(runner/'src/main.rs').write_text(source)
print('Dark candidate and native fixture prepared:',sha(candidate/'mods/erezcraft-client-ui-0.5.0.jar'))
