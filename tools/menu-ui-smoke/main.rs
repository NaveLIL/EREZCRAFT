use erezcraft_core::{auth::{Session,Profile},game,install::hash_reader,manifest::{Config,Manifest}};
use std::{path::PathBuf,time::{Duration,Instant}};
fn main()->Result<(),Box<dyn std::error::Error>>{
 let args:Vec<_>=std::env::args().collect();assert_eq!(args.len(),2);let profile=std::fs::canonicalize(&args[1])?;
 assert!(profile.to_string_lossy().replace('\\',"/").contains("/.verification/menu-native-"));
 let config:Config=serde_json::from_slice(&std::fs::read("D:/repos/erezcraft/config/launcher.downloads.json")?)?;config.validate()?;
 let manifest:Manifest=config.decode(&std::fs::read(profile.join("base-manifest.json"))?)?;manifest.validate(&config)?;assert_eq!(manifest.sequence,35);
 let fixture:serde_json::Value=serde_json::from_slice(&std::fs::read(profile.join("menu-fixture.json"))?)?;
 assert_eq!(hash_reader(std::fs::File::open(profile.join("mods/erezcraft-client-ui-0.2.0.jar"))?)?,fixture["candidate_sha256"].as_str().unwrap());
 let session=Session{access_token:"isolated-invalid-token".into(),client_token:uuid::Uuid::new_v4().to_string(),selected_profile:Profile{id:"123456781234423492341234567890ab".into(),name:"MenuProbe".into()}};
 let prepared=game::prepare_local(&config,&manifest,&session,&PathBuf::from("D:/EREZCRAFT/data/stable"),&profile,6144,|p|{if p.total==0{println!("{}",p.message)}})?;
 assert!(prepared.game_args.iter().any(|s|s=="--disableMultiplayer"));let mut child=game::spawn(&prepared)?;println!("OWN_MENU_PID {}",child.id());
 let deadline=Instant::now()+Duration::from_secs(600);let status=loop{if let Some(s)=child.try_wait()?{break s}if Instant::now()>deadline{child.kill()?;child.wait()?;return Err("Owned menu client deadline".into());}std::thread::sleep(Duration::from_millis(500));};
 assert!(status.success(),"Inspect owned process log");let proof:serde_json::Value=serde_json::from_slice(&std::fs::read(profile.join("menu-validation.json"))?)?;
 assert_eq!(proof["passed"],true,"{proof}");println!("NATIVE_MENU_VERIFIED {proof}");Ok(())
}
