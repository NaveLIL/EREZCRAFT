"""Prepare only test artifacts; opening a server port is a separate explicit phase."""
from pathlib import Path
import argparse,hashlib,json,subprocess,sys,zipfile
R=Path(__file__).resolve().parents[2];S=R/'.verification/ntm-r1'
p=argparse.ArgumentParser();p.add_argument('name');p.add_argument('--fixture-only',action='store_true');a=p.parse_args()
if not a.fixture_only:subprocess.run([sys.executable,str(R/'tools/ntm/PrepareNative.py'),a.name,'--heap-mib','7168','--vehicle-core'],check=True)
else:assert (R/'.verification'/a.name/'.owned-ntm-native').is_file() and not (R/'.verification'/a.name/'logs').exists() and not (R/'.verification'/a.name/'saves').exists()
profile=R/'.verification'/a.name;cp=(R/'.verification/create-expansion-r1/compile-classpath.txt').read_text().strip()+';'+str(next((profile/'mods').glob('ntm-decentralized-*.jar'))).replace('\\','/')
classes=S/'network-universal-classes';classes.mkdir(exist_ok=True);args=S/'network-universal.args';args.write_text('-proc:none\n-encoding UTF-8\n-cp "'+cp+'"\n-d "'+classes.as_posix()+'"\n'+''.join('"'+(R/'tools/ntm'/n).as_posix()+'"\n' for n in ['NativeNetworkCheck.java','NetworkServerCheck.java']))
subprocess.run([str(R/'.verification/toolchain/jdk-21.0.12.1+1/bin/javac.exe'),'@'+str(args)],check=True)
with zipfile.ZipFile(S/'erez-ntm-network.jar','w',zipfile.ZIP_DEFLATED) as z:
    for f in classes.rglob('*.class'):z.write(f,f.relative_to(classes).as_posix())
    z.writestr('META-INF/neoforge.mods.toml','modLoader="javafml"\nloaderVersion="[4,)"\nlicense="Apache-2.0"\n[[mods]]\nmodId="erez_ntm_network"\nversion="1"\ndisplayName="Owned NTM TCP check"\n')
(profile/'mods/erez-ntm-native.jar').write_bytes((S/'erez-ntm-network.jar').read_bytes())
(profile/'.ntm-network-address').write_text('127.0.0.1:26749\n')
runner=profile/'runner/src/main.rs';text=runner.read_text();old='assert!(prepared.game_args.iter().any(|s|s=="--disableMultiplayer"));let mut child=game::spawn(&prepared)?;'
if old in text:text=text.replace('let prepared=game::prepare_local','let mut prepared=game::prepare_local').replace(old,'assert!(profile.join(".ntm-network-address").is_file());prepared.game_args.retain(|s|s!="--disableMultiplayer");let mut child=game::spawn(&prepared)?;');runner.write_text(text)
receipt=dict(profile=str(profile),server_fixture_sha256=hashlib.sha256((S/'erez-ntm-network.jar').read_bytes()).hexdigest(),client_fixture_sha256=hashlib.sha256((profile/'mods/erez-ntm-native.jar').read_bytes()).hexdigest(),owner_profile_used=False,public_port_opened=False)
(S/'network-fixtures.json').write_text(json.dumps(receipt,indent=2)+'\n');print(json.dumps(receipt))
