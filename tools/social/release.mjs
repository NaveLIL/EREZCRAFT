import {readFile,lstat,realpath,mkdir,writeFile,unlink} from 'node:fs/promises';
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
const project='D:/repos/Minecraft/EREZCRAFT',stage=path.join(project,'.verification/social-economy-r1');
const load=async p=>JSON.parse((await readFile(p,'utf8')).replace(/^\uFEFF/,''));
const accepted=await load(path.join(project,'docs/verification/SOCIAL_ECONOMY_ACCEPTANCE.json'));
need(accepted.passed&&accepted.evidence['bot-protected-runtime'].passed,'Exact artifact acceptance required');
const config=await load('config/launcher.downloads.json');
const publicKey=createPublicKey({key:Buffer.concat([Buffer.from('302a300506032b6570032100','hex'),Buffer.from(config.publicKey,'base64')]),format:'der',type:'spki'});
const get=async u=>{const r=await fetch(u,{signal:AbortSignal.timeout(30000)});need(r.ok,'Metadata unavailable');return Buffer.from(await r.arrayBuffer());};
const catalogBytes=await get(config.catalogUrl),catalog=decodeSigned(catalogBytes,publicKey);need(catalog.sequence===45,'Expected public alpha45');
const localCatalog=await readFile(path.join(output,'catalog.json'));
if(!catalogBytes.equals(localCatalog)){
 const previous=await load(path.join(stage,'publication.json'));need(previous.newCatalogSha256===sha256(localCatalog)&&previous.oldCatalogSha256===sha256(catalogBytes),'Local/public channel moved');
}
const server=catalog.servers.find(s=>s.id==='archipelago');need(server.playable&&server.releaseId==='techmagic-0-1-0-alpha-45-create-expansion','Unexpected channel');
const manifestBytes=await get(server.manifestUrl);need(sha256(manifestBytes)===server.manifestSha256,'Manifest digest');const old=decodeSigned(manifestBytes,publicKey);
need(old.sequence===45&&old.files.length===99,'Base closure');
const source=path.join(stage,'client'),core=accepted.core,social=accepted.social;
const oldCore=old.files.find(f=>f.path.startsWith('mods/interstice-')).path,newCore='mods/interstice-'+core.version+'.jar',marker='config/erezcraft-pack.json';
const candidate=await load(path.join(stage,'client-candidate.json'));
need(Object.keys(candidate.files).length===111,'Candidate file closure');
for(const [file,hash] of Object.entries(candidate.files))need(sha256(await readFile(path.join(source,file)))===hash,'Candidate changed: '+file);
need(candidate.files[newCore]===core.sha256&&candidate.files['mods/erez-social-0.1.0.jar']===social.sha256,'Accepted mod hashes');
need((await load(path.join(source,marker))).deliveryRelease===46,'Pack marker');
const managedConfig=old.files.filter(r=>r.path.startsWith('config/')&&r.policy==='managed').map(r=>r.path);
for(const f of Object.keys(candidate.files).filter(f=>f.startsWith('config/')&&!old.files.some(o=>o.path===f)))managedConfig.push(f);
const descriptor={serverId:'archipelago',releaseId:'techmagic-0-1-0-alpha-46-social-economy',sequence:46,expiresAt:Math.floor(Date.now()/1000)+30*86400,minecraft:old.minecraft,loader:old.loader,loaderVersion:old.loaderVersion,name:server.name,description:'Families, shekel economy, photos and emotes - EREZ Dev',tag:server.tag,address:server.address,playable:true,managedConfig,externalDownloads:Object.fromEntries(old.files.filter(r=>new URL(r.url).origin==='https://cdn.modrinth.com').map(r=>[r.path,r.url]))};
try{descriptor.expiresAt=(await load(path.join(stage,'descriptor.json'))).expiresAt;}catch(e){if(e.code!=='ENOENT')throw e;}
for(const row of accepted.addons)descriptor.externalDownloads['mods/'+row.installed_filename]=row.download_url;
await writeFile(path.join(stage,'descriptor.json'),JSON.stringify(descriptor,null,2)+'\n');
await keyPolicy();const key=createPrivateKey(await readFile(keyFile));need(createPublicKey(key).export({type:'spki',format:'der'}).subarray(-32).toString('base64')===config.publicKey,'Wrong key');
const result=await publishPack({source,output,keyFile,baseUrl:'https://files.erezcraft.com/',descriptor});
need(result.catalog.sequence===46&&result.manifest.files.length===111&&result.manifest.files.filter(f=>f.path.startsWith('mods/')).length===95,'Release closure');
for(const row of old.files){if(row.path===oldCore||row.path===marker)continue;need(JSON.stringify(result.manifest.files.find(r=>r.path===row.path))===JSON.stringify(row),'Unrelated file changed: '+row.path);}
const changed=result.manifest.files.filter(r=>!old.files.some(o=>JSON.stringify(o)===JSON.stringify(r)));need(changed.length===14,'Only new social files, compact models and pack marker');
await writeFile(path.join(stage,'base-catalog.json'),catalogBytes);await writeFile(path.join(stage,'base-manifest.json'),manifestBytes);
await writeFile(path.join(stage,'publication.json'),JSON.stringify({sourceSequence:45,sequence:46,releaseId:descriptor.releaseId,oldCatalogSha256:sha256(catalogBytes),newCatalogSha256:sha256(await readFile(path.join(output,'catalog.json'))),files:111,clientJars:95,unchangedBaseFiles:97,removed:[oldCore],changed,core,social,addons:accepted.addons,stage},null,2)+'\n');
console.log('SIGNED_SOCIAL_ECONOMY_SEQUENCE46_READY');
