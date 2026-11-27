from pathlib import Path
import argparse,base64,hashlib,importlib.util,json,os,shutil
ROOT=Path(__file__).resolve().parents[2];STAGE=ROOT/'.verification/industrial-bootstrap-r1'
p=argparse.ArgumentParser();p.add_argument('name');a=p.parse_args();assert a.name.startswith('industrial-native-')
profile=ROOT/'.verification'/a.name;assert not profile.exists();profile.mkdir()
candidate=json.loads((STAGE/'candidate.json').read_text());source=ROOT/'.verification/vehicle-contacts-release/client'
manifest=(Path('D:/repos/erezcraft/.local/files-release/public/releases/archipelago/techmagic-0-1-0-alpha-43-roads-contacts/manifest.json')).read_bytes()
envelope=json.loads(manifest);payload=base64.b64decode(envelope['payload']);data=json.loads(payload)
from cryptography.hazmat.primitives.asymmetric.ed25519 import Ed25519PublicKey
config=json.loads(Path('D:/repos/erezcraft/config/launcher.downloads.json').read_text());Ed25519PublicKey.from_public_bytes(base64.b64decode(config['publicKey'])).verify(base64.b64decode(envelope['signature']),payload)
assert data['sequence']==43 and len(data['files'])==91
(profile/'base-manifest.json').write_bytes(manifest)
for row in data['files']:
 src=source/row['path'];assert hashlib.sha256(src.read_bytes()).hexdigest()==row['sha256']
 if row['path'].startswith('mods/interstice-'):continue
 dest=profile/row['path'];dest.parent.mkdir(parents=True,exist_ok=True)
 if row['path'].startswith('mods/'):os.link(src,dest)
 else:shutil.copyfile(src,dest)
shutil.copyfile(candidate['jar'],profile/'mods'/Path(candidate['jar']).name);shutil.copyfile(STAGE/'erez-industrial-check.jar',profile/'mods/erez-industrial-check.jar')
spec=importlib.util.spec_from_file_location('settings',ROOT/'tools/verification_settings.py');settings=importlib.util.module_from_spec(spec);spec.loader.exec_module(settings)
owner=Path(json.loads((ROOT/'.verification/settings-audio-r1/owner-path.json').read_text())['instance'])
receipt=settings.seed_options(owner,profile,{'renderDistance':8,'simulationDistance':5,'guiScale':2,'maxFps':60,'enableVsync':'false','fullscreen':'false','tutorialStep':'none'})
(profile/'inherited-settings.json').write_text(json.dumps(receipt,indent=2)+'\n',encoding='utf8')
(profile/'industrial-fixture.json').write_text(json.dumps(dict(candidate_sha256=hashlib.sha256((profile/'mods/erezcraft-client-ui-0.5.0.jar').read_bytes()).hexdigest(),core=candidate,owner_profile_used=False)))
runner=profile/'runner';(runner/'src').mkdir(parents=True)
t=(ROOT/'tools/menu-ui-smoke/main.rs').read_text().replace('/.verification/menu-native-','/.verification/industrial-native-').replace('manifest.sequence,35','manifest.sequence,43').replace('menu-fixture.json','industrial-fixture.json').replace('client-ui-0.2.0','client-ui-0.5.0').replace('MenuProbe','IndustryProbe').replace('menu-validation.json','industrial-validation.json').replace('from_secs(600)','from_secs(1000)').replace('&profile,6144,','&profile,10240,')
guard='''#[repr(C)] struct Mem {len:u32,load:u32,total:u64,avail:u64,total_page:u64,avail_page:u64,total_virtual:u64,avail_virtual:u64,extended:u64}
#[link(name="kernel32")] extern "system" {fn GlobalMemoryStatusEx(status:*mut Mem)->i32;fn SetPriorityClass(process:*mut std::ffi::c_void,priority:u32)->i32;}
fn low_memory()->bool{let mut m=Mem{len:64,load:0,total:0,avail:0,total_page:0,avail_page:0,total_virtual:0,avail_virtual:0,extended:0};unsafe{GlobalMemoryStatusEx(&mut m)!=0&&m.avail<800*1024*1024}}
'''
t=t.replace('fn main()',guard+'use std::os::windows::io::AsRawHandle;\nfn main()').replace('println!("OWN_MENU_PID','unsafe{SetPriorityClass(child.as_raw_handle(),0x4000);}println!("OWN_MENU_PID').replace('if Instant::now()>deadline','if low_memory(){child.kill()?;child.wait()?;return Err("Owned native memory guard".into());}if Instant::now()>deadline')
(runner/'src/main.rs').write_text(t)
(runner/'Cargo.toml').write_text('''[package]
name="industrial-native-check"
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
''')
print('INDUSTRIAL_NATIVE_READY',profile)
