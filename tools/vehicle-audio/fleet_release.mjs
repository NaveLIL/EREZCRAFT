import {readFile,lstat,realpath,mkdir,copyFile,writeFile,link} from 'node:fs/promises';
import {spawnSync} from 'node:child_process';
import path from 'node:path';
import {createHash,createPrivateKey,createPublicKey} from 'node:crypto';
import {publishPack,decodeSigned,sha256,safePath} from 'file:///D:/repos/erezcraft/tools/publish-pack.mjs';

const keyFile=path.resolve('.local/release-signing.key');
const output=path.resolve('.local/files-release/public');
const requireCondition=(value,message)=>{if(!value)throw new Error(message);};
async function privateKeyPolicy() {
  const stat=await lstat(keyFile);
  requireCondition(stat.isFile()&&!stat.isSymbolicLink(),'Release key must be a regular private file');
  const canonical=await realpath(keyFile);
  const keyMatches=process.platform==='win32'?canonical.toLowerCase()===keyFile.toLowerCase():canonical===keyFile;
  requireCondition(keyMatches&&!canonical.startsWith(output+path.sep),'Release key must stay outside public output and links');
  if(process.platform==='win32') {
    const identity=spawnSync('whoami.exe',['/user','/fo','csv','/nh'],{windowsHide:true,encoding:'utf8',timeout:30000});
    const currentSid=identity.stdout?.match(/"(S-[0-9]+(?:-[0-9]+)+)"\s*$/)?.[1];
    requireCondition(identity.status===0&&!identity.error&&currentSid,'Could not identify the release operator SID');
    const policy=`$ErrorActionPreference='Stop';
      $taskReleaseAcl=Get-Acl -LiteralPath $env:EREZCRAFT_RELEASE_KEY_POLICY_PATH;
      $taskAllowedSids=@($env:EREZCRAFT_RELEASE_OPERATOR_SID,'S-1-5-18','S-1-5-32-544','SY','BA');
      $taskUnsafe=0;
      foreach($taskAce in ($taskReleaseAcl.Sddl -split '\\(')){
        if($taskAce -match '^(A|OA|XA|ZA);'){
          if($taskAce -match '^A;[^;]*;[^;]*;[^;]*;[^;]*;([^)]*)\\)'){
            if($taskAllowedSids -notcontains $Matches[1]){$taskUnsafe++}
          }else{$taskUnsafe++}
        }
      }
      @{protected=$taskReleaseAcl.AreAccessRulesProtected;unsafeAllows=$taskUnsafe}|ConvertTo-Json -Compress`;
    let response=spawnSync('pwsh.exe',['-NoProfile','-NonInteractive','-Command',policy],
      {windowsHide:true,encoding:'utf8',timeout:30000,env:{...process.env,EREZCRAFT_RELEASE_KEY_POLICY_PATH:keyFile,
        EREZCRAFT_RELEASE_OPERATOR_SID:currentSid}});
    if(response.error?.code==='ENOENT')response=spawnSync('powershell.exe',['-NoProfile','-NonInteractive','-Command',policy],
      {windowsHide:true,encoding:'utf8',timeout:30000,env:{...process.env,EREZCRAFT_RELEASE_KEY_POLICY_PATH:keyFile,
        EREZCRAFT_RELEASE_OPERATOR_SID:currentSid}});
    requireCondition(response.status===0&&!response.error,'Could not verify private release key permissions: '+String(response.error?.message??response.stderr).slice(0,1500));
    let acl;try{acl=JSON.parse(response.stdout.trim());}catch{throw new Error('Release key permissions result was invalid');}
    requireCondition(acl.protected===true&&acl.unsafeAllows===0,'Release key ACL must allow only current user, SYSTEM and Administrators with inheritance disabled');
  } else {
    requireCondition((stat.mode&0o077)===0,'Release key permissions must exclude other users');
  }
}

async function writePrepared(file,bytes){try{await writeFile(file,bytes,{flag:'wx'});}catch(error){if(error.code!=='EEXIST'||!Buffer.from(await readFile(file)).equals(Buffer.from(bytes)))throw error;}}


const project='D:/repos/Minecraft/EREZCRAFT',stage=path.join(project,'.verification/fleet-radio-release'),profile=path.join(project,'.verification/vehicle-native-audio-r1');
const load=async f=>JSON.parse((await readFile(f,'utf8')).replace(/^\uFEFF/,''));
const native=await load(path.join(stage,'native.json')),fixture=native;
requireCondition(native.passed&&native.dh_loaded&&native.controls_byte_identical_to_comparative_test&&native.shared_static_cabin_audio&&native.both_shared_presets&&native.radio_openal_events>0&&native.resource_reload_recovers_engine_and_keeps_radio&&native.station_off_releases_sources,'Native shared audio/control gates required');
const component=await load(path.join(project,'.verification/vehicle-audio-r1/component/proof.json')),settings=await load(path.join(stage,'settings.json')),core=await load(path.join(stage,'core.json')),cold=await load(path.join(stage,'dedicated-cold.json'));
requireCondition(component.passed&&component.layout_cases===48&&component.live_stations.length===2&&settings.passed&&settings.audio_survived_native_client&&settings.owner_source_sha256_unchanged&&cold.passed&&cold.sha256===core.sha256,'Decoder, layout, preference and cold save gates required');
const candidate=path.join(project,'build/libs/erezcraft-client-ui-0.4.1.jar'),candidateBytes=await readFile(candidate);
requireCondition(sha256(candidateBytes)===fixture.candidate_sha256,'Native-tested JAR changed');
await mkdir(stage,{recursive:true});
const config=await load('config/launcher.downloads.json');
const publicKey=createPublicKey({key:Buffer.concat([Buffer.from('302a300506032b6570032100','hex'),Buffer.from(config.publicKey,'base64')]),format:'der',type:'spki'});
const get=async url=>{const r=await fetch(url,{signal:AbortSignal.timeout(30000)});requireCondition(r.ok,'Metadata unavailable');return Buffer.from(await r.arrayBuffer());};
const catalogBytes=await get(config.catalogUrl);requireCondition(catalogBytes.equals(await readFile(path.join(output,'catalog.json'))),'Local/public channel moved');
const catalog=decodeSigned(catalogBytes,publicKey);requireCondition(catalog.sequence===38,'Expected alpha.38');
const server=catalog.servers.find(s=>s.id==='archipelago');requireCondition(server.playable&&server.releaseId==='techmagic-0-1-0-alpha-38-vehicle-audio','Unexpected channel');
const manifestBytes=await get(server.manifestUrl);requireCondition(sha256(manifestBytes)===server.manifestSha256,'Base manifest digest');
const old=decodeSigned(manifestBytes,publicKey);requireCondition(old.sequence===38&&old.files.length===91&&old.files.filter(r=>r.path.startsWith('mods/')).length===81,'Unexpected base closure');
await writePrepared(path.join(stage,'base-catalog.json'),catalogBytes);await writePrepared(path.join(stage,'base-manifest.json'),manifestBytes);
const source=path.join(stage,'client'),base=path.join(project,'.verification/vehicle-audio-release/client'),markerPath='config/erezcraft-pack.json',oldUi='mods/erezcraft-client-ui-0.4.0.jar',oldCore=old.files.find(r=>r.path.startsWith('mods/interstice-')).path;
for(const row of old.files){
 const bytes=await readFile(path.join(base,row.path));requireCondition(sha256(bytes)===row.sha256,'Base stage changed: '+row.path);
 if(row.path===oldUi||row.path===oldCore)continue;await mkdir(path.dirname(path.join(source,row.path)),{recursive:true});
 if(row.path===markerPath)await writeFile(path.join(source,row.path),bytes);else await writePrepared(path.join(source,row.path),bytes);
}
await writePrepared(path.join(source,'mods/erezcraft-client-ui-0.4.1.jar'),candidateBytes);
const coreBytes=await readFile(core.jar);requireCondition(sha256(coreBytes)===core.sha256,'Core hash changed');await writePrepared(path.join(source,'mods',path.basename(core.jar)),coreBytes);
const marker=await load(path.join(source,markerPath));requireCondition(marker.deliveryRelease===38,'Unexpected marker');marker.deliveryRelease=39;marker.packVersion='0.1.0-alpha.39';await writeFile(path.join(source,markerPath),JSON.stringify(marker,null,2)+'\n');
const descriptor={serverId:'archipelago',releaseId:'techmagic-0-1-0-alpha-39-fleet-radio',sequence:39,expiresAt:Math.floor(Date.now()/1000)+30*86400,minecraft:old.minecraft,loader:old.loader,loaderVersion:old.loaderVersion,name:server.name,description:'Скат и Эйтан: общий радиоэфир и управление кораблём — EREZ Dev',tag:server.tag,address:server.address,playable:true,managedConfig:old.files.filter(r=>r.path.startsWith('config/')&&r.policy==='managed').map(r=>r.path),externalDownloads:Object.fromEntries(old.files.filter(r=>new URL(r.url).origin==='https://cdn.modrinth.com').map(r=>[r.path,r.url]))};
try{descriptor.expiresAt=(await load(path.join(stage,'descriptor.json'))).expiresAt;}catch(e){if(e.code!=='ENOENT')throw e;}
await writePrepared(path.join(stage,'descriptor.json'),JSON.stringify(descriptor,null,2)+'\n');
await privateKeyPolicy();const key=createPrivateKey(await readFile(keyFile));requireCondition(createPublicKey(key).export({type:'spki',format:'der'}).subarray(-32).toString('base64')===config.publicKey,'Wrong signing key');
const result=await publishPack({source,output,keyFile,baseUrl:'https://files.erezcraft.com/',descriptor});
requireCondition(result.catalog.sequence===39&&result.manifest.files.length===91&&result.manifest.files.filter(r=>r.path.startsWith('mods/')).length===81,'Unexpected closure');
for(const row of old.files){if(row.path===markerPath||row.path===oldUi||row.path===oldCore)continue;requireCondition(JSON.stringify(result.manifest.files.find(r=>r.path===row.path))===JSON.stringify(row),'Unrelated file changed: '+row.path);}
const changed=result.manifest.files.filter(r=>!old.files.some(o=>JSON.stringify(o)===JSON.stringify(r)));requireCondition(changed.length===3&&!result.manifest.files.some(r=>r.path===oldUi),'Only controller/UI/marker may change');
await writeFile(path.join(stage,'native.json'),JSON.stringify({...native,...fixture},null,2)+'\n');
await writeFile(path.join(stage,'publication.json'),JSON.stringify({sourceSequence:38,sequence:39,releaseId:descriptor.releaseId,oldCatalogSha256:sha256(catalogBytes),newCatalogSha256:sha256(await readFile(path.join(output,'catalog.json'))),files:91,clientJars:81,unchangedBaseFiles:88,removed:[oldUi,oldCore],changed,stage},null,2)+'\n');
console.log('SIGNED_FLEET_RADIO_SEQUENCE39_READY');
