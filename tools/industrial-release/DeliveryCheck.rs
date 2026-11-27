use erezcraft_core::{install::{Installer,hash_reader},manifest::{Config,Manifest,fetch_metadata,http_client}};
use std::{path::{Path,PathBuf},collections::BTreeMap};
fn hash(p:&Path)->Result<String,Box<dyn std::error::Error>>{Ok(hash_reader(std::fs::File::open(p)?)?)}
#[tokio::main]
async fn main()->Result<(),Box<dyn std::error::Error>>{
 let root=PathBuf::from("D:/repos/Minecraft/EREZCRAFT/.verification/industrial-performance-release");let instance=root.join("delivery-instance");assert!(!instance.exists(),"Never reuse a user or previous profile");
 let config:Config=serde_json::from_slice(&std::fs::read("D:/repos/erezcraft/config/launcher.downloads.json")?)?;config.validate()?;assert!(!config.development);
 let client=http_client()?;let installer=Installer::new(&instance)?;
 let old_bytes=fetch_metadata(&client,&"https://files.erezcraft.com/releases/archipelago/techmagic-0-1-0-alpha-43-roads-contacts/manifest.json".parse()?).await?;
 let old:Manifest=config.decode(&old_bytes)?;old.validate(&config)?;assert_eq!(old.sequence,43);
 let source=Path::new("D:/repos/Minecraft/EREZCRAFT/.verification/vehicle-contacts-release/client");let cache=instance.join(".erezcraft/cache");std::fs::create_dir_all(&cache)?;
 for f in &old.files{let p=source.join(&f.path);assert_eq!(hash(&p)?,f.sha256);std::fs::hard_link(p,cache.join(&f.sha256)).or_else(|e|if e.kind()==std::io::ErrorKind::AlreadyExists{Ok(())}else{Err(e)})?;}
 let initial=installer.synchronize(&config,&old,&hash_reader(old_bytes.as_slice())?,|_|{}).await?;assert_eq!(initial.checked,91);
 let personal:BTreeMap<_,_>=[("options.txt",b"controls and graphics".as_slice()),("saves/Disposable sentinel/level.dat",b"synthetic test only".as_slice()),("servers.dat",b"synthetic favorite sentinel".as_slice()),("config/erezcraft_ui-client.toml",b"compactPlayerList=false\nbrandedMenu=false\nvehicleUi=false\ndiscordPresence=false\n".as_slice())].into_iter().map(|(p,b)|{let p=instance.join(p);std::fs::create_dir_all(p.parent().unwrap()).unwrap();std::fs::write(&p,b).unwrap();(p,hash_reader(b).unwrap())}).collect();
 let publication:serde_json::Value=serde_json::from_slice(&std::fs::read(root.join("publication.json"))?)?;
 let url="https://files.erezcraft.com/releases/archipelago/techmagic-0-1-0-alpha-44-industrial-performance/manifest.json".parse()?;
 let bytes=fetch_metadata(&client,&url).await?;let digest=hash_reader(bytes.as_slice())?;let manifest:Manifest=config.decode(&bytes)?;manifest.validate(&config)?;assert_eq!(manifest.sequence,44);assert_eq!(manifest.files.len(),91);
 let expected_core=publication["core"]["sha256"].as_str().unwrap();let core=manifest.files.iter().find(|f|f.path.starts_with("mods/interstice-")).unwrap();assert_eq!(core.sha256,expected_core);
 let update=installer.synchronize(&config,&manifest,&digest,|_|{}).await?;assert_eq!(update.checked,91);assert_eq!(update.repaired,2);assert_eq!(update.quarantined,1);assert!(!instance.join("mods/interstice-0.7.0-preview.149-vehicle-contacts.jar").exists());
 let p=instance.join(&core.path);let time=std::fs::metadata(&p)?.modified()?;let mut bad=std::fs::read(&p)?;bad[120]^=1;std::fs::write(&p,bad)?;std::fs::File::options().write(true).open(&p)?.set_times(std::fs::FileTimes::new().set_modified(time))?;
 let repair=installer.synchronize(&config,&manifest,&digest,|_|{}).await?;assert_eq!(repair.repaired,1);assert_eq!(hash(&p)?,core.sha256);
 let repeat=installer.synchronize(&config,&manifest,&digest,|_|{}).await?;assert_eq!(repeat.repaired,0);assert_eq!(repeat.quarantined,0);
 for (p,h) in personal{assert_eq!(hash(&p)?,h);}
 let proof=serde_json::json!({"passed":true,"old_sequence":43,"sequence":44,"checked":91,"repaired_on_update":2,"old_core_quarantined":1,"repair_same_size_same_mtime":true,"repaired_corrupt_core":1,"repeat_repaired":0,"personal_options_world_serverlist_ui_config_preserved":true,"owner_profile_used":false,"real_https_core_downloaded":true});std::fs::write(root.join("delivery.json"),serde_json::to_vec_pretty(&proof)?)?;println!("INDUSTRIAL_PERFORMANCE_43_TO_44_HTTPS_INSTALLER_VERIFIED");Ok(())
}
