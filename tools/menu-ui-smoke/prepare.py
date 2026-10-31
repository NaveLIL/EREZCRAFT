"""New title-screen-only profile from the exact signed alpha.35; never copy worlds or credentials."""
import argparse,base64,hashlib,io,json,os,shutil,subprocess,urllib.request,zipfile
from pathlib import Path
p=argparse.ArgumentParser();p.add_argument('name');a=p.parse_args()
root=Path(__file__).resolve().parents[2];profile=root/'.verification'/a.name
assert a.name.startswith('menu-native-') and profile.parent==root/'.verification' and not profile.exists()
raw=urllib.request.urlopen('https://files.erezcraft.com/releases/archipelago/techmagic-0-1-0-alpha-35-avatars/manifest.json',timeout=30).read()
envelope=json.loads(raw);m=json.loads(base64.b64decode(envelope['payload']));assert m['sequence']==35 and len(m['files'])==91
from cryptography.hazmat.primitives.asymmetric.ed25519 import Ed25519PublicKey
launcher=Path('D:/repos/erezcraft');config=json.loads((launcher/'config/launcher.downloads.json').read_text());Ed25519PublicKey.from_public_bytes(base64.b64decode(config['publicKey'])).verify(base64.b64decode(envelope['signature']),base64.b64decode(envelope['payload']))
profile.mkdir();(profile/'base-manifest.json').write_bytes(raw)
for row in m['files']:
 source=root/'.verification/avatar-pk03-release/client'/row['path'];assert hashlib.sha256(source.read_bytes()).hexdigest()==row['sha256']
 if row['path']=='mods/erezcraft-client-ui-0.1.0.jar':continue
 dest=profile/row['path'];dest.parent.mkdir(parents=True,exist_ok=True);shutil.copyfile(source,dest)
candidate=root/'build/libs/erezcraft-client-ui-0.2.0.jar';shutil.copyfile(candidate,profile/'mods'/candidate.name)
marker=profile/'config/erezcraft-pack.json';d=json.loads(marker.read_text());d['packVersion']='0.1.0-alpha.36';d['deliveryRelease']=36;marker.write_text(json.dumps(d,indent=2)+'\n',encoding='utf8')
assert len(list((profile/'mods').glob('*.jar')))==81
(profile/'menu-fixture.json').write_text(json.dumps({'candidate_sha256':hashlib.sha256(candidate.read_bytes()).hexdigest(),'source_sequence':35,'full_pack_jars':81,'owner_profile_used':False},indent=2),encoding='utf8')
(profile/'options.txt').write_text('lang:ru_ru\nrenderDistance:4\nsimulationDistance:4\nguiScale:2\nmaxFps:60\nenableVsync:false\nfullscreen:false\n',encoding='utf8')
classes=profile/'check-classes';classes.mkdir();libs=profile/'check-libs';libs.mkdir();seen=set()
def nested(raw):
 with zipfile.ZipFile(io.BytesIO(raw)) as z:
  for name in z.namelist():
   if name.endswith('.jar'):
    b=z.read(name);h=hashlib.sha256(b).hexdigest()
    if h not in seen:seen.add(h);(libs/(h[:12]+'-'+Path(name).name)).write_bytes(b);nested(b)
for jar in (profile/'mods').glob('*.jar'):nested(jar.read_bytes())
mapped=Path('C:/Users/Dimon/.gradle/caches/neoformruntime/intermediate_results/compiledWithNeoForge_be31facac60e1172cb3289c2502b08c0f3fc786a_output.jar');assert mapped.is_file()
deps=[mapped,*[Path(x) for x in (root/'build/moddev/studioKizyaLegacyClasspath.txt').read_text().splitlines()],*sorted((profile/'mods').glob('*.jar')),*libs.glob('*.jar')]
args=profile/'javac.args';args.write_text('-proc:none\n-encoding UTF-8\n-cp "'+os.pathsep.join(f.as_posix() for f in deps)+'"\n-d "'+classes.as_posix()+'"\n"'+Path(__file__).with_name('MenuUiCheck.java').as_posix()+'"\n',encoding='utf8')
subprocess.run([str(root/'.verification/toolchain/jdk-21.0.12.1+1/bin/javac.exe'),'@'+str(args)],check=True)
with zipfile.ZipFile(profile/'mods/erez-menu-check.jar','w') as z:
 for f in classes.rglob('*.class'):z.write(f,f.relative_to(classes).as_posix())
 z.writestr('META-INF/neoforge.mods.toml','modLoader="javafml"\nloaderVersion="[4,)"\nlicense="Apache-2.0"\n[[mods]]\nmodId="erez_menu_check"\nversion="1"\ndisplayName="Owned menu check"\n')
print('FULL_PACK_MENU_PROFILE_READY',profile)
