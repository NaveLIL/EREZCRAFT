from pathlib import Path
import hashlib,json,os,re,shutil,subprocess,sys,zipfile
R=Path(__file__).resolve().parents[2];W=R/'.verification/comfort53';B=R/'.verification/dark-theme/client';C=W/'classes';C.mkdir(exist_ok=True)
rows=json.loads((W/'downloads.json').read_text());cp=re.search(r'(?m)^-(?:cp|classpath)\s+"([^"]+)"',(R/'.verification/localization49/ui-classes.args').read_text(encoding='utf8'))[1]
cp+=';'+str(B/'mods/erezcraft-client-ui-0.5.0.jar')+';'+';'.join(str(W/r['name']) for r in rows)
# Current production APIs are placed before historical compile-only libraries.
cp=';'.join(p.as_posix() for p in (B/'mods').glob('*.jar'))+';'+cp
(W/'classpath.txt').write_text(cp)
sources=[R/'src/clientUi/java/pro/erez/clientui/HeraclesIntegration.java',R/'src/clientUi/java/pro/erez/clientui/mixin/HeraclesKeyMixin.java',R/'src/clientUi/java/pro/erez/clientui/mixin/HeraclesUiTextMixin.java',R/'tools/comfort53/ServerCheck.java',R/'tools/comfort53/NativeCheck.java']
args=W/'compile.args';args.write_text('-proc:none\n-encoding UTF-8\n-cp "'+cp.replace('\\','/')+'"\n-d "'+C.as_posix()+'"\n'+''.join('"'+s.as_posix()+'"\n' for s in sources),encoding='utf8')
subprocess.run([str(R/'.verification/toolchain/jdk-21.0.12.1+1/bin/javac.exe'),'@'+str(args)],check=True)
candidate=W/'client'
for src in B.rglob('*'):
 if src.is_file():
  dst=candidate/src.relative_to(B);dst.parent.mkdir(parents=True,exist_ok=True)
  if not dst.exists():os.link(src,dst)
for row in rows:
 src=W/row['name'];assert hashlib.sha256(src.read_bytes()).hexdigest()==row['sha256'];shutil.copyfile(src,candidate/'mods'/src.name)
updates={p.relative_to(C).as_posix():p.read_bytes() for p in (C/'pro/erez/clientui').rglob('*.class')}
for namespace in ['heracles','heracles_rewards','heracles_tasks','chat_heads','shulkerboxtooltip']:
 rel=f'assets/{namespace}/lang/ru_ru.json';updates[rel]=(R/'distribution/resourcepacks/erezcraft-ru'/rel).read_bytes()
updates['LICENSES/Heracles-MIT.txt']=(R/'distribution/resourcepacks/erezcraft-ru/LICENSE-HERACLES.txt').read_bytes()
with zipfile.ZipFile(B/'mods/erezcraft-client-ui-0.5.0.jar') as old:
 mixins=json.loads(old.read('erezcraft-ui.mixins.json'));mixins['client'].extend(['HeraclesKeyMixin','HeraclesUiTextMixin']);updates['erezcraft-ui.mixins.json']=(json.dumps(mixins,indent=2)+'\n').encode()
 
 for locale,index in [('en_us',1),('ru_ru',2)]:
  path=f'assets/erezcraft_ui/lang/{locale}.json';language=json.loads(old.read(path));language.update({'gui.erezcraft_ui.heracles.'+row[0]:row[index] for row in json.loads((R/'integrations/comfort/ui-localization.json').read_text(encoding='utf8'))});updates[path]=(json.dumps(language,ensure_ascii=False,indent=2)+'\n').encode('utf8')
 temporary=W/'ui-patched.jar'
 with zipfile.ZipFile(temporary,'w',zipfile.ZIP_DEFLATED) as z:
  for item in old.infolist():z.writestr(item,updates.pop(item.filename) if item.filename in updates else old.read(item))
  for name,content in updates.items():z.writestr(name,content)
os.replace(temporary,candidate/'mods/erezcraft-client-ui-0.5.0.jar')
for src in (R/'integrations/comfort/config').rglob('*'):
 if src.is_file():
  dst=candidate/'config'/src.relative_to(R/'integrations/comfort/config');dst.parent.mkdir(parents=True,exist_ok=True);shutil.copyfile(src,dst)
pack=candidate/'config/erezcraft-pack.json';value=json.loads(pack.read_text());value.update(packVersion='0.1.0-alpha.53',deliveryRelease=53);temp=W/'pack.json';temp.write_text(json.dumps(value,indent=2)+'\n');os.replace(temp,pack)
with zipfile.ZipFile(W/'comfort-check.jar','w',zipfile.ZIP_DEFLATED) as z:
 for src in (C/'pro/erez/comfortcheck').rglob('*.class'):z.write(src,src.relative_to(C).as_posix())
 for suffix,item in [('a','minecraft:diamond'),('b','minecraft:coal')]:z.writestr(f'data/erez_qol_test/recipe/craft_{suffix}.json',json.dumps({'type':'minecraft:crafting_shapeless','ingredients':[{'item':'minecraft:echo_shard'},{'item':'minecraft:poisonous_potato'}],'result':{'id':item,'count':1}}))
 expected={}
 for row in rows:
  with zipfile.ZipFile(W/row['name']) as upstream:
   for name in upstream.namelist():
    if not name.endswith('/lang/en_us.json'):continue
    english=json.loads(upstream.read(name));ru_name=name.replace('en_us','ru_ru');translated=json.loads(upstream.read(ru_name)) if ru_name in upstream.namelist() else {}
    overlay=R/'distribution/resourcepacks/erezcraft-ru'/ru_name
    if overlay.exists():translated.update(json.loads(overlay.read_text(encoding='utf8')))
    assert english.keys()<=translated.keys(),(name,english.keys()-translated.keys())
    for key in english:assert re.findall(r'%[0-9$]*[sd%]',english[key])==re.findall(r'%[0-9$]*[sd%]',translated[key]),key
    expected.update({key:translated[key] for key in english})
 z.writestr('comfort-expected-ru.json',json.dumps(expected,ensure_ascii=False))
 z.writestr('META-INF/neoforge.mods.toml','modLoader="javafml"\nloaderVersion="[4,)"\nlicense="Apache-2.0"\n[[mods]]\nmodId="erez_comfort_check"\nversion="1"\ndisplayName="Owned comfort network acceptance"\n')
P=R/'.verification/comfort53-native-r2';P.mkdir(exist_ok=True)
if (P/'comfort53-validation.json').exists():shutil.copyfile(P/'comfort53-validation.json',W/'native-before-label-fix.json');(P/'comfort53-validation.json').unlink()
for src in candidate.rglob('*'):
 if src.is_file():
  dst=P/src.relative_to(candidate);dst.parent.mkdir(parents=True,exist_ok=True);shutil.copyfile(src,dst)
shutil.copyfile(W/'comfort-check.jar',P/'mods/comfort-check.jar')
sys.path.insert(0,str(R/'tools'));from verification_settings import seed_options
if not (P/'options.txt').exists():
 owner=Path(json.loads((R/'.verification/settings-audio-r1/owner-path.json').read_text())['instance']);receipt=seed_options(owner,P,{'lang':'ru_ru','resourcePacks':'["vanilla","mod_resources","file/erezcraft-dark-mode.zip"]','fullscreen':'false','guiScale':'3','renderDistance':'6','simulationDistance':'4','pauseOnLostFocus':'false','maxFps':'60'});(W/'preferences.json').write_text(json.dumps(receipt,indent=2)+'\n')
(P/'config/erezcraft-dark-theme.initialized').write_text('Owned test selection\n');(P/'config/iris.properties').write_text('enableShaders=false\nshaderPack=ComplementaryReimagined_r5.9.3.zip\n')
shutil.copyfile(R/'.verification/dark-theme/signed/releases/archipelago/techmagic-0-1-0-alpha-52-dark-theme/manifest.json',P/'base-manifest.json')
(P/'comfort-fixture.json').write_text(json.dumps({'candidate_sha256':hashlib.sha256((P/'mods/erezcraft-client-ui-0.5.0.jar').read_bytes()).hexdigest()}));(P/'.owned-comfort53').write_text('Synthetic private TCP fixture\n');(P/'.comfort-address').write_text('127.0.0.1:26753\n')
runner=W/'runner/src/main.rs';s=runner.read_text();s=s.replace('let prepared=game::prepare_local','let mut prepared=game::prepare_local').replace('assert!(prepared.game_args.iter().any(|s|s=="--disableMultiplayer"));let mut child=', 'assert!(profile.join(".owned-comfort53").is_file());prepared.game_args.retain(|s|s!="--disableMultiplayer");let mut child=');runner.write_text(s)
print('Full four-mod candidate, UI patch and private TCP fixture prepared')
