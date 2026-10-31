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


const project='D:/repos/Minecraft/EREZCRAFT',stage=path.join(project,'.verification/vehicle-ui-release'),profile=path.join(project,'.verification/vehicle-native-r5');
const load=async f=>JSON.parse((await readFile(f,'utf8')).replace(/^\uFEFF/,''));
const native=await load(path.join(profile,'vehicle-validation.json')),fixture=await load(path.join(profile,'vehicle-fixture.json'));
requireCondition(native.passed&&native.dh_loaded&&native.real_eitan_and_skat_sable_bodies&&native.eitan_original_network_actions&&native.skat_original_network_action&&native.native_discord_driver_ack&&native.native_presence_disabled&&native.native_basic_presence_reconnect&&native.held_driving_keys_preserved&&native.narrow_gui_width<420,'Native UI gates required');
const component=await load(path.join(project,'.verification/discord-rp-r1/component/proof.json')),settings=await load(path.join(stage,'settings.json'));
requireCondition(component.passed&&component.windows_desktop_discord_acknowledged&&component.cleared_after_check&&component.layout_cases===48&&settings.passed&&settings.audio_survived_native_client&&settings.owner_source_sha256_unchanged,'Presence, layout and preference gates required');
const candidate=path.join(project,'build/libs/erezcraft-client-ui-0.3.0.jar'),candidateBytes=await readFile(candidate);
requireCondition(sha256(candidateBytes)===fixture.candidate_sha256,'Native-tested JAR changed');
await mkdir(stage,{recursive:true});
const config=await load('config/launcher.downloads.json');
const publicKey=createPublicKey({key:Buffer.concat([Buffer.from('302a300506032b6570032100','hex'),Buffer.from(config.publicKey,'base64')]),format:'der',type:'spki'});
const get=async url=>{const r=await fetch(url,{signal:AbortSignal.timeout(30000)});requireCondition(r.ok,'Metadata unavailable');return Buffer.from(await r.arrayBuffer());};
const catalogBytes=await get(config.catalogUrl);requireCondition(catalogBytes.equals(await readFile(path.join(output,'catalog.json'))),'Local/public channel moved');
const catalog=decodeSigned(catalogBytes,publicKey);requireCondition(catalog.sequence===36,'Expected alpha.36');
const server=catalog.servers.find(s=>s.id==='archipelago');requireCondition(server.playable&&server.releaseId==='techmagic-0-1-0-alpha-36-branding','Unexpected channel');
const manifestBytes=await get(server.manifestUrl);requireCondition(sha256(manifestBytes)===server.manifestSha256,'Base manifest digest');
const old=decodeSigned(manifestBytes,publicKey);requireCondition(old.sequence===36&&old.files.length===91&&old.files.filter(r=>r.path.startsWith('mods/')).length===81,'Unexpected base closure');
await writePrepared(path.join(stage,'base-catalog.json'),catalogBytes);await writePrepared(path.join(stage,'base-manifest.json'),manifestBytes);
const source=path.join(stage,'client'),base=path.join(project,'.verification/menu-branding-release/client'),markerPath='config/erezcraft-pack.json',oldUi='mods/erezcraft-client-ui-0.2.0.jar';
for(const row of old.files){
 const bytes=await readFile(path.join(base,row.path));requireCondition(sha256(bytes)===row.sha256,'Base stage changed: '+row.path);
 if(row.path===oldUi)continue;await mkdir(path.dirname(path.join(source,row.path)),{recursive:true});
 if(row.path===markerPath)await writeFile(path.join(source,row.path),bytes);else await writePrepared(path.join(source,row.path),bytes);
}
await writePrepared(path.join(source,'mods/erezcraft-client-ui-0.3.0.jar'),candidateBytes);
const marker=await load(path.join(source,markerPath));requireCondition(marker.deliveryRelease===36,'Unexpected marker');marker.deliveryRelease=37;marker.packVersion='0.1.0-alpha.37';await writeFile(path.join(source,markerPath),JSON.stringify(marker,null,2)+'\n');
const descriptor={serverId:'archipelago',releaseId:'techmagic-0-1-0-alpha-37-vehicle-ui',sequence:37,expiresAt:Math.floor(Date.now()/1000)+30*86400,minecraft:old.minecraft,loader:old.loader,loaderVersion:old.loaderVersion,name:server.name,description:'Новые панели Эйтана и Ската · Discord Rich Presence · EREZ Dev',tag:server.tag,address:server.address,playable:true,managedConfig:old.files.filter(r=>r.path.startsWith('config/')&&r.policy==='managed').map(r=>r.path),externalDownloads:Object.fromEntries(old.files.filter(r=>new URL(r.url).origin==='https://cdn.modrinth.com').map(r=>[r.path,r.url]))};
try{descriptor.expiresAt=(await load(path.join(stage,'descriptor.json'))).expiresAt;}catch(e){if(e.code!=='ENOENT')throw e;}
await writePrepared(path.join(stage,'descriptor.json'),JSON.stringify(descriptor,null,2)+'\n');
await privateKeyPolicy();const key=createPrivateKey(await readFile(keyFile));requireCondition(createPublicKey(key).export({type:'spki',format:'der'}).subarray(-32).toString('base64')===config.publicKey,'Wrong signing key');
const result=await publishPack({source,output,keyFile,baseUrl:'https://files.erezcraft.com/',descriptor});
requireCondition(result.catalog.sequence===37&&result.manifest.files.length===91&&result.manifest.files.filter(r=>r.path.startsWith('mods/')).length===81,'Unexpected closure');
for(const row of old.files){if(row.path===markerPath||row.path===oldUi)continue;requireCondition(JSON.stringify(result.manifest.files.find(r=>r.path===row.path))===JSON.stringify(row),'Unrelated file changed: '+row.path);}
const changed=result.manifest.files.filter(r=>!old.files.some(o=>JSON.stringify(o)===JSON.stringify(r)));requireCondition(changed.length===2&&!result.manifest.files.some(r=>r.path===oldUi),'Only UI/marker may change');
await writeFile(path.join(stage,'native.json'),JSON.stringify({...native,...fixture},null,2)+'\n');
await writeFile(path.join(stage,'publication.json'),JSON.stringify({sourceSequence:36,sequence:37,releaseId:descriptor.releaseId,oldCatalogSha256:sha256(catalogBytes),newCatalogSha256:sha256(await readFile(path.join(output,'catalog.json'))),files:91,clientJars:81,unchangedBaseFiles:89,removed:[oldUi],changed,stage},null,2)+'\n');
console.log('SIGNED_BRANDING_SEQUENCE37_READY');
