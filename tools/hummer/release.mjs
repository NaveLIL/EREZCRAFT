import {readFile,lstat,realpath,mkdir,writeFile} from 'node:fs/promises';
import {spawnSync} from 'node:child_process';
import path from 'node:path';
import {createPrivateKey,createPublicKey} from 'node:crypto';
import {publishPack,decodeSigned,sha256} from 'file:///D:/repos/erezcraft/tools/publish-pack.mjs';
const need=(ok,m)=>{if(!ok)throw new Error(m);};
const keyFile=path.resolve('.local/release-signing.key'),output=path.resolve('.local/files-release/public');
async function keyPolicy(){
 const stat=await lstat(keyFile);need(stat.isFile()&&!stat.isSymbolicLink(),'Private regular key required');
 const canonical=await realpath(keyFile);need(canonical.toLowerCase()===keyFile.toLowerCase()&&!canonical.startsWith(output+path.sep),'Private key path changed');
 const identity=spawnSync('whoami.exe',['/user','/fo','csv','/nh'],{windowsHide:true,encoding:'utf8',timeout:30000});
 const sid=identity.stdout?.match(/"(S-[0-9]+(?:-[0-9]+)+)"\s*$/)?.[1];need(identity.status===0&&sid,'Operator SID unavailable');
 const ps=`$ErrorActionPreference='Stop';$taskAcl=Get-Acl -LiteralPath $env:EREZ_RELEASE_KEY;$taskAllowed=@($env:EREZ_RELEASE_SID,'S-1-5-18','S-1-5-32-544','SY','BA');$taskUnsafe=0;
 foreach($taskAce in ($taskAcl.Sddl -split '\\(')){if($taskAce -match '^(A|OA|XA|ZA);'){if($taskAce -match '^A;[^;]*;[^;]*;[^;]*;[^;]*;([^)]*)\\)'){if($taskAllowed -notcontains $Matches[1]){$taskUnsafe++}}else{$taskUnsafe++}}};@{protected=$taskAcl.AreAccessRulesProtected;unsafeAllows=$taskUnsafe}|ConvertTo-Json -Compress`;
 const options={windowsHide:true,encoding:'utf8',timeout:30000,env:{...process.env,EREZ_RELEASE_KEY:keyFile,EREZ_RELEASE_SID:sid}};
 let r=spawnSync('pwsh.exe',['-NoProfile','-NonInteractive','-Command',ps],options);
 if(r.error?.code==='ENOENT')r=spawnSync('powershell.exe',['-NoProfile','-NonInteractive','-Command',ps],options);
 need(r.status===0,'Could not check key ACL: '+String(r.error?.message??r.stderr).slice(0,1500));const acl=JSON.parse(r.stdout.trim());need(acl.protected&&acl.unsafeAllows===0,'Private key ACL changed');
}
const project='D:/repos/Minecraft/EREZCRAFT',stage=path.join(project,'.verification/hummer-release');
const load=async p=>JSON.parse((await readFile(p,'utf8')).replace(/^\uFEFF/,''));
const accepted=await load(path.join(project,'docs/verification/HUMMER_GAMEPLAY.json')),core=await load(path.join(project,'.verification/hummer-r1/candidate.json'));
need(accepted.native_accepted&&accepted.native.passed&&accepted.dedicated_warm.report.passed&&accepted.dedicated_cold.report.passed,'H01 native and cold gates');
need(core.sha256===accepted.candidate.sha256&&core.sha256==='2b01d441aef30497d331dd585eca22b3755219e03c79b821537e9bca4b291884','Accepted core moved');
const config=await load('config/launcher.downloads.json');
const publicKey=createPublicKey({key:Buffer.concat([Buffer.from('302a300506032b6570032100','hex'),Buffer.from(config.publicKey,'base64')]),format:'der',type:'spki'});
const get=async u=>{const r=await fetch(u,{signal:AbortSignal.timeout(30000)});need(r.ok,'Metadata unavailable');return Buffer.from(await r.arrayBuffer());};
const catalogBytes=await get(config.catalogUrl);need(catalogBytes.equals(await readFile(path.join(output,'catalog.json'))),'Local/public channel moved');
const catalog=decodeSigned(catalogBytes,publicKey);need(catalog.sequence===41,'Expected alpha41');
const server=catalog.servers.find(s=>s.id==='archipelago');need(server.playable&&server.releaseId==='techmagic-0-1-0-alpha-41-direct-radio','Unexpected channel');
const manifestBytes=await get(server.manifestUrl);need(sha256(manifestBytes)===server.manifestSha256,'Manifest digest');const old=decodeSigned(manifestBytes,publicKey);
need(old.sequence===41&&old.files.length===91&&old.files.filter(f=>f.path.startsWith('mods/')).length===81,'Base closure changed');
const prepared=async(p,b)=>{try{await writeFile(p,b,{flag:'wx'});}catch(e){if(e.code!=='EEXIST'||!Buffer.from(await readFile(p)).equals(Buffer.from(b)))throw e;}};
await mkdir(stage,{recursive:true});await prepared(path.join(stage,'base-catalog.json'),catalogBytes);await prepared(path.join(stage,'base-manifest.json'),manifestBytes);
const base=path.join(project,'.verification/direct-radio-release/client'),source=path.join(stage,'client'),markerPath='config/erezcraft-pack.json',oldCore=old.files.find(f=>f.path.startsWith('mods/interstice-')).path,newCore='mods/interstice-'+core.version+'.jar';
for(const row of old.files){const bytes=await readFile(path.join(base,row.path));need(sha256(bytes)===row.sha256,'Base bytes changed: '+row.path);if(row.path===oldCore)continue;const target=path.join(source,row.path);await mkdir(path.dirname(target),{recursive:true});if(row.path===markerPath)await writeFile(target,bytes);else await prepared(target,bytes);}
const bytes=await readFile(core.jar);need(sha256(bytes)===core.sha256,'Core changed');await prepared(path.join(source,newCore),bytes);
const marker=await load(path.join(source,markerPath));need(marker.deliveryRelease===41,'Marker moved');marker.deliveryRelease=42;marker.packVersion='0.1.0-alpha.42';await writeFile(path.join(source,markerPath),JSON.stringify(marker,null,2)+'\n');
const descriptor={serverId:'archipelago',releaseId:'techmagic-0-1-0-alpha-42-hummer',sequence:42,expiresAt:Math.floor(Date.now()/1000)+30*86400,minecraft:old.minecraft,loader:old.loader,loaderVersion:old.loaderVersion,name:server.name,description:'Hummer H01: cockpit, headlights and four seats - EREZ Dev',tag:server.tag,address:server.address,playable:true,managedConfig:old.files.filter(r=>r.path.startsWith('config/')&&r.policy==='managed').map(r=>r.path),externalDownloads:Object.fromEntries(old.files.filter(r=>new URL(r.url).origin==='https://cdn.modrinth.com').map(r=>[r.path,r.url]))};
try{descriptor.expiresAt=(await load(path.join(stage,'descriptor.json'))).expiresAt;}catch(e){if(e.code!=='ENOENT')throw e;}await prepared(path.join(stage,'descriptor.json'),JSON.stringify(descriptor,null,2)+'\n');
await keyPolicy();const key=createPrivateKey(await readFile(keyFile));need(createPublicKey(key).export({type:'spki',format:'der'}).subarray(-32).toString('base64')===config.publicKey,'Wrong key');
const result=await publishPack({source,output,keyFile,baseUrl:'https://files.erezcraft.com/',descriptor});
need(result.catalog.sequence===42&&result.manifest.files.length===91,'Release closure changed');
for(const row of old.files){if(row.path===markerPath||row.path===oldCore)continue;need(JSON.stringify(result.manifest.files.find(r=>r.path===row.path))===JSON.stringify(row),'Unrelated file changed: '+row.path);}
const changed=result.manifest.files.filter(r=>!old.files.some(o=>JSON.stringify(o)===JSON.stringify(r)));need(changed.length===2&&!result.manifest.files.some(r=>r.path===oldCore),'Only core and pack marker may change');
await writeFile(path.join(stage,'publication.json'),JSON.stringify({sourceSequence:41,sequence:42,releaseId:descriptor.releaseId,oldCatalogSha256:sha256(catalogBytes),newCatalogSha256:sha256(await readFile(path.join(output,'catalog.json'))),files:91,clientJars:81,unchangedBaseFiles:89,removed:[oldCore],changed,core,stage},null,2)+'\n');
console.log('SIGNED_HUMMER_SEQUENCE42_READY');
