use erezcraft_core::{install::{Installer,hash_reader},manifest::{Config,Catalog,Manifest,fetch_metadata,http_client}};
use std::{path::{Path,PathBuf},collections::BTreeMap};
fn hash(p:&Path)->Result<String,Box<dyn std::error::Error>>{Ok(hash_reader(std::fs::File::open(p)?)?)}
#[tokio::main]
async fn main()->Result<(),Box<dyn std::error::Error>>{
 let root=PathBuf::from("D:/repos/Minecraft/EREZCRAFT/.verification/ntm-r1");let instance=root.join("delivery47-instance");
 let config:Config=serde_json::from_slice(&std::fs::read("D:/repos/erezcraft/config/launcher.downloads.json")?)?;config.validate()?;assert!(!config.development);
 let client=http_client()?;
 if std::env::var_os("EREZ_NTM_DELIVERY_LIVE").is_some(){
  assert!(instance.join("saves/Disposable sentinel/level.dat").is_file());
  let raw=fetch_metadata(&client,&config.catalog_url).await?;let catalog:Catalog=config.decode(&raw)?;catalog.validate(&config)?;assert_eq!(catalog.sequence,47);
  let server=catalog.servers.iter().find(|s|s.id=="archipelago").unwrap();assert_eq!(server.release_id,"techmagic-0-1-0-alpha-47-nuclear-engineering");
  let raw=fetch_metadata(&client,&server.manifest_url).await?;let digest=hash_reader(raw.as_slice())?;assert_eq!(digest,server.manifest_sha256);let m:Manifest=config.decode(&raw)?;m.validate(&config)?;assert_eq!(m.sequence,47);
  let result=Installer::new(&instance)?.synchronize(&config,&m,&digest,|_|{}).await?;assert_eq!(result.checked,117);assert_eq!(result.repaired,0);assert_eq!(result.quarantined,0);
  assert_eq!(std::fs::read(instance.join("options.txt"))?,b"controls and graphics");assert_eq!(std::fs::read(instance.join("saves/Disposable sentinel/level.dat"))?,b"synthetic test only");
  let mut receipt:serde_json::Value=serde_json::from_slice(&std::fs::read(root.join("delivery47.json"))?)?;receipt["live_catalog_verified"]=true.into();std::fs::write(root.join("delivery47.json"),serde_json::to_vec_pretty(&receipt)?)?;println!("LIVE_ALPHA47_REPEAT_VERIFIED");return Ok(());
 }
 assert!(!instance.exists(),"Fresh synthetic profile required");
 let old_bytes=fetch_metadata(&client,&"https://files.erezcraft.com/releases/archipelago/techmagic-0-1-0-alpha-46-social-economy/manifest.json".parse()?).await?;
 let old:Manifest=config.decode(&old_bytes)?;old.validate(&config)?;assert_eq!(old.sequence,46);assert_eq!(old.files.len(),111);
 let installer=Installer::new(&instance)?;let cache=instance.join(".erezcraft/cache");std::fs::create_dir_all(&cache)?;
 let source=Path::new("D:/repos/Minecraft/EREZCRAFT/.verification/social-economy-r1/client");
 for f in &old.files{let p=source.join(&f.path);assert_eq!(hash(&p)?,f.sha256);std::fs::hard_link(p,cache.join(&f.sha256)).or_else(|e|if e.kind()==std::io::ErrorKind::AlreadyExists{Ok(())}else{Err(e)})?;}
 let initial=installer.synchronize(&config,&old,&hash_reader(old_bytes.as_slice())?,|_|{}).await?;assert_eq!(initial.checked,111);
 let personal:BTreeMap<_,_>=[("options.txt",b"controls and graphics".as_slice()),("saves/Disposable sentinel/level.dat",b"synthetic test only".as_slice()),("servers.dat",b"synthetic favorite sentinel".as_slice()),("config/erezcraft_ui-client.toml",b"compactPlayerList=false\nbrandedMenu=false\nvehicleUi=false\ndiscordPresence=false\n".as_slice())].into_iter().map(|(p,b)|{let p=instance.join(p);std::fs::create_dir_all(p.parent().unwrap()).unwrap();std::fs::write(&p,b).unwrap();(p,hash_reader(b).unwrap())}).collect();
 let publication:serde_json::Value=serde_json::from_slice(&std::fs::read(root.join("publication47.json"))?)?;
 let bytes=fetch_metadata(&client,&"https://files.erezcraft.com/releases/archipelago/techmagic-0-1-0-alpha-47-nuclear-engineering/manifest.json".parse()?).await?;
 let digest=hash_reader(bytes.as_slice())?;let m:Manifest=config.decode(&bytes)?;m.validate(&config)?;assert_eq!(m.sequence,47);assert_eq!(m.files.len(),117);
 let core=m.files.iter().find(|f|f.path.starts_with("mods/interstice-")).unwrap();assert_eq!(core.sha256,publication["core"]["sha256"].as_str().unwrap());
 let update=installer.synchronize(&config,&m,&digest,|_|{}).await?;assert_eq!(update.checked,117);assert_eq!(update.repaired,9);assert_eq!(update.quarantined,1);
 let ntm=m.files.iter().find(|f|f.path.starts_with("mods/ntm-decentralized-")).unwrap();assert_eq!(ntm.sha256,publication["ntm"]["sha256"].as_str().unwrap());
 let p=instance.join(&ntm.path);let time=std::fs::metadata(&p)?.modified()?;let mut bad=std::fs::read(&p)?;bad[120]^=1;std::fs::write(&p,bad)?;std::fs::File::options().write(true).open(&p)?.set_times(std::fs::FileTimes::new().set_modified(time))?;
 let repair=installer.synchronize(&config,&m,&digest,|_|{}).await?;assert_eq!(repair.repaired,1);assert_eq!(hash(&p)?,ntm.sha256);
 let repeat=installer.synchronize(&config,&m,&digest,|_|{}).await?;assert_eq!(repeat.repaired,0);assert_eq!(repeat.quarantined,0);
 for(p,h)in personal{assert_eq!(hash(&p)?,h);}
 let marker:serde_json::Value=serde_json::from_slice(&std::fs::read(instance.join("config/erezcraft-pack.json"))?)?;assert_eq!(marker["deliveryRelease"],47);assert_eq!(marker["packVersion"],"0.1.0-alpha.47");
 let proof=serde_json::json!({"passed":true,"old_sequence":46,"sequence":47,"checked":117,"repaired_on_update":9,"old_core_quarantined":1,"repair_same_size_same_mtime":true,"repaired_corrupt_ntm":1,"repeat_repaired":0,"personal_options_world_serverlist_ui_config_preserved":true,"owner_profile_used":false,"real_https_addons_downloaded":true});std::fs::write(root.join("delivery47.json"),serde_json::to_vec_pretty(&proof)?)?;println!("NTM_46_TO_47_HTTPS_INSTALLER_VERIFIED");Ok(())
}
