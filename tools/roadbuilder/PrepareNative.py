"""Full alpha42 with DH, isolated world and inherited owner sound settings."""
from pathlib import Path
import argparse,base64,hashlib,importlib.util,io,json,os,shutil,subprocess,urllib.request,zipfile
ROOT=Path(__file__).resolve().parents[2];LAUNCHER=Path('D:/repos/erezcraft')
p=argparse.ArgumentParser();p.add_argument('name');p.add_argument('--compile-only',action='store_true');p.add_argument('--ram-mb',type=int,default=10240);p.add_argument('--concurrent',action='store_true');p.add_argument('--chain',action='store_true');p.add_argument('--kind',choices=['standard','toxin','brake','fleet'],default='standard');a=p.parse_args()
assert a.name.startswith('rd01-native-')
assert 4096<=a.ram_mb<=10240
profile=ROOT/'.verification'/a.name
candidate=json.loads((ROOT/'.verification/rd01-r1/candidate.json').read_text())
if not a.compile_only:
    assert not profile.exists();profile.mkdir()
    if a.chain:(profile/'.rd01-chain-mode').write_text('Four consecutive 32 m sections',encoding='utf-8')
    raw=urllib.request.urlopen('https://files.erezcraft.com/releases/archipelago/techmagic-0-1-0-alpha-42-hummer/manifest.json',timeout=30).read();envelope=json.loads(raw);payload=base64.b64decode(envelope['payload']);manifest=json.loads(payload)
    from cryptography.hazmat.primitives.asymmetric.ed25519 import Ed25519PublicKey
    config=json.loads((LAUNCHER/'config/launcher.downloads.json').read_text());Ed25519PublicKey.from_public_bytes(base64.b64decode(config['publicKey'])).verify(base64.b64decode(envelope['signature']),payload)
    assert manifest['sequence']==42 and len(manifest['files'])==91
    (profile/'base-manifest.json').write_bytes(raw)
    for row in manifest['files']:
        src=ROOT/'.verification/hummer-release/client'/row['path'];assert hashlib.sha256(src.read_bytes()).hexdigest()==row['sha256']
        if row['path'].startswith('mods/interstice-'):continue
        dest=profile/row['path'];dest.parent.mkdir(parents=True,exist_ok=True)
        if row['path'].startswith('mods/'):
            try:os.link(src,dest)
            except OSError:shutil.copyfile(src,dest)
        else:shutil.copyfile(src,dest)
    shutil.copyfile(candidate['jar'],profile/'mods'/Path(candidate['jar']).name)
    spec=importlib.util.spec_from_file_location('settings',ROOT/'tools/verification_settings.py');settings=importlib.util.module_from_spec(spec);spec.loader.exec_module(settings)
    owner=Path(json.loads((ROOT/'.verification/settings-audio-r1/owner-path.json').read_text())['instance'])
    receipt=settings.seed_options(owner,profile,{'renderDistance':8,'simulationDistance':5,'guiScale':2,'maxFps':30 if a.concurrent else 60,'enableVsync':'false','fullscreen':'false','tutorialStep':'none'})
    (profile/'inherited-settings.json').write_text(json.dumps(receipt,indent=2)+'\n')
    (profile/'rd01-fixture.json').write_text(json.dumps(dict(candidate_sha256=hashlib.sha256((profile/'mods/erezcraft-client-ui-0.5.0.jar').read_bytes()).hexdigest(),core=candidate,owner_profile_used=False),indent=2)+'\n')
classes=profile/'check-classes';classes.mkdir(exist_ok=True);libs=profile/'check-libs';libs.mkdir(exist_ok=True);seen=set()
def nested(raw):
    with zipfile.ZipFile(io.BytesIO(raw)) as z:
        for n in z.namelist():
            if n.endswith('.jar'):
                b=z.read(n);digest=hashlib.sha256(b).hexdigest()
                if digest not in seen:seen.add(digest);(libs/(digest[:12]+'-'+Path(n).name)).write_bytes(b);nested(b)
for jar in (profile/'mods').glob('*.jar'):nested(jar.read_bytes())
mapped=Path('C:/Users/Dimon/.gradle/caches/neoformruntime/intermediate_results/compiledWithNeoForge_be31facac60e1172cb3289c2502b08c0f3fc786a_output.jar')
deps=[mapped,*[Path(x) for x in (ROOT/'build/moddev/studioKizyaLegacyClasspath.txt').read_text().splitlines()],*sorted((profile/'mods').glob('*.jar')),*libs.glob('*.jar')]
sources=[Path(__file__).with_name('Rd01Check.java'),LAUNCHER/'tools/ocean-smoke/NativeChunkSettler.java']
if a.kind=='toxin':sources=[Path(__file__).with_name('Rd01ToxinCheck.java'),Path(__file__).with_name('Rd01ToxinClient.java'),LAUNCHER/'tools/ocean-smoke/NativeChunkSettler.java']
if a.kind=='brake':sources=[Path(__file__).with_name('Rd01BrakeCheck.java'),LAUNCHER/'tools/ocean-smoke/NativeChunkSettler.java']
if a.kind=='fleet':sources=[Path(__file__).with_name('Rd01FleetCheck.java'),Path(__file__).with_name('Rd01FleetClient.java'),LAUNCHER/'tools/ocean-smoke/NativeChunkSettler.java']
args=profile/'javac.args';args.write_text('-proc:none\n-encoding UTF-8\n-cp "'+os.pathsep.join(f.as_posix() for f in deps)+'"\n-d "'+classes.as_posix()+'"\n'+'\n'.join('"'+f.as_posix()+'"' for f in sources)+'\n',encoding='utf8')
subprocess.run([str(ROOT/'.verification/toolchain/jdk-21.0.12.1+1/bin/javac.exe'),'@'+str(args)],check=True)
with zipfile.ZipFile(profile/'mods/erez-rd01-check.jar','w') as z:
    for f in classes.rglob('*.class'):z.write(f,f.relative_to(classes).as_posix())
    z.writestr('META-INF/neoforge.mods.toml','modLoader="javafml"\nloaderVersion="[4,)"\nlicense="Apache-2.0"\n[[mods]]\nmodId="'+('erez_rd01_dedicated_check' if a.kind in ['toxin','fleet'] else 'erez_rd01_check')+'"\nversion="1"\ndisplayName="Owned RD01 check"\n')
runner=profile/'runner';(runner/'src').mkdir(parents=True,exist_ok=True)
t=(ROOT/'tools/menu-ui-smoke/main.rs').read_text().replace('/.verification/menu-native-','/.verification/rd01-native-').replace('manifest.sequence,35','manifest.sequence,42').replace('menu-fixture.json','rd01-fixture.json').replace('client-ui-0.2.0','client-ui-0.5.0').replace('MenuProbe','Rd01Probe').replace('menu-validation.json','rd01-validation.json').replace('from_secs(600)','from_secs(1000)').replace('&profile,6144,',f'&profile,{a.ram_mb},')
if a.concurrent:
    t=t.replace('let prepared=game::prepare_local', 'let mut prepared=game::prepare_local').replace('assert!(prepared.game_args', 'prepared.jvm_args.push("-XX:ActiveProcessorCount=2".into());assert!(prepared.game_args')
    guard='''#[repr(C)] struct Mem {len:u32,load:u32,total:u64,avail:u64,total_page:u64,avail_page:u64,total_virtual:u64,avail_virtual:u64,extended:u64}
#[link(name="kernel32")] extern "system" {fn GlobalMemoryStatusEx(status:*mut Mem)->i32;fn SetPriorityClass(process:*mut std::ffi::c_void,priority:u32)->i32;}
fn low_memory()->bool{let mut m=Mem{len:64,load:0,total:0,avail:0,total_page:0,avail_page:0,total_virtual:0,avail_virtual:0,extended:0};unsafe{GlobalMemoryStatusEx(&mut m)!=0&&m.avail<800*1024*1024}}
'''
    t=t.replace('fn main()',guard+'use std::os::windows::io::AsRawHandle;\nfn main()').replace('println!("OWN_MENU_PID', 'unsafe{SetPriorityClass(child.as_raw_handle(),0x4000);}println!("OWN_MENU_PID').replace('if Instant::now()>deadline', 'if low_memory(){child.kill()?;child.wait()?;std::fs::write(profile.join("resource-stop.txt"),"Stopped only owned test client: less than 800 MiB available RAM. Owner game untouched.")?;return Err("Concurrent test memory guard".into());}if Instant::now()>deadline')
(runner/'src/main.rs').write_text(t);(runner/'Cargo.toml').write_text('''[package]
name="rd01-native-check"
version="0.1.0"
edition="2021"
[dependencies]
erezcraft-core={path="D:/repos/erezcraft/crates/launcher-core"}
serde_json="1"
uuid={version="1",features=["v4"]}
[patch.crates-io]
portablemc={path="D:/repos/erezcraft/vendor/portablemc"}
''')
print('RD01_NATIVE_READY',profile)
