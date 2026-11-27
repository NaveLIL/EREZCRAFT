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
const project='D:/repos/Minecraft/EREZCRAFT',stage=path.join(project,'.verification/create-expansion-release');
const load=async p=>JSON.parse((await readFile(p,'utf8')).replace(/^\uFEFF/,''));
const accepted=await load(path.join(project,'docs/verification/CREATE_EXPANSION_ACCEPTANCE.json')),expansion=await load(path.join(project,'.verification/create-expansion-r1/candidate.json')),core=expansion.core;
need(accepted.passed&&accepted.compat.sha256===expansion.compat.sha256&&accepted.candidate.sha256===core.sha256,'Final native/cold/industrial acceptance gates');
const config=await load('config/launcher.downloads.json');
const publicKey=createPublicKey({key:Buffer.concat([Buffer.from('302a300506032b6570032100','hex'),Buffer.from(config.publicKey,'base64')]),format:'der',type:'spki'});
const get=async u=>{const r=await fetch(u,{signal:AbortSignal.timeout(30000)});need(r.ok,'Metadata unavailable');return Buffer.from(await r.arrayBuffer());};
const catalogBytes=await get(config.catalogUrl);need(catalogBytes.equals(await readFile(path.join(output,'catalog.json'))),'Local/public channel moved');
const catalog=decodeSigned(catalogBytes,publicKey);need(catalog.sequence===44,'Expected alpha44');
const server=catalog.servers.find(s=>s.id==='archipelago');need(server.playable&&server.releaseId==='techmagic-0-1-0-alpha-44-industrial-performance','Unexpected channel');
const manifestBytes=await get(server.manifestUrl);need(sha256(manifestBytes)===server.manifestSha256,'Manifest digest');const old=decodeSigned(manifestBytes,publicKey);
need(old.sequence===44&&old.files.length===91&&old.files.filter(f=>f.path.startsWith('mods/')).length===81,'Base closure changed');
const prepared=async(p,b)=>{try{await writeFile(p,b,{flag:'wx'});}catch(e){if(e.code!=='EEXIST'||!Buffer.from(await readFile(p)).equals(Buffer.from(b)))throw e;}};
await mkdir(stage,{recursive:true});await prepared(path.join(stage,'base-catalog.json'),catalogBytes);await prepared(path.join(stage,'base-manifest.json'),manifestBytes);
const base=path.join(project,'.verification/industrial-performance-release/client'),source=path.join(stage,'client'),markerPath='config/erezcraft-pack.json',oldCore=old.files.find(f=>f.path.startsWith('mods/interstice-')).path,newCore='mods/interstice-'+core.version+'.jar';
for(const row of old.files){const bytes=await readFile(path.join(base,row.path));need(sha256(bytes)===row.sha256,'Base bytes changed: '+row.path);if(row.path===oldCore)continue;const target=path.join(source,row.path);await mkdir(path.dirname(target),{recursive:true});if(row.path===markerPath)await writeFile(target,bytes);else await prepared(target,bytes);}
const bytes=await readFile(core.jar);need(sha256(bytes)===core.sha256,'Core changed');await prepared(path.join(source,newCore),bytes);
const marker=await load(path.join(source,markerPath));need(marker.deliveryRelease===44,'Marker moved');marker.deliveryRelease=45;marker.packVersion='0.1.0-alpha.45';await writeFile(path.join(source,markerPath),JSON.stringify(marker,null,2)+'\n');
const descriptor={serverId:'archipelago',releaseId:'techmagic-0-1-0-alpha-45-create-expansion',sequence:45,expiresAt:Math.floor(Date.now()/1000)+30*86400,minecraft:old.minecraft,loader:old.loader,loaderVersion:old.loaderVersion,name:server.name,description:'TFMG, Big Cannons, Winery and Brewery - EREZ Dev',tag:server.tag,address:server.address,playable:true,managedConfig:old.files.filter(r=>r.path.startsWith('config/')&&r.policy==='managed').map(r=>r.path),externalDownloads:Object.fromEntries(old.files.filter(r=>new URL(r.url).origin==='https://cdn.modrinth.com').map(r=>[r.path,r.url]))};
try{descriptor.expiresAt=(await load(path.join(stage,'descriptor.json'))).expiresAt;}catch(e){if(e.code!=='ENOENT')throw e;}
const installedNames=expansion.mods.map(row=>row.filename.replaceAll('+','-'));
need(new Set(installedNames.map(n=>n.toLowerCase())).size===expansion.mods.length,'Normalized addon name collision');
for(const [index,row] of expansion.mods.entries()){
 const file=path.join(project,'.verification/create-expansion-r1/downloads',row.filename),bytes=await readFile(file),installedName=installedNames[index];
 need(sha256(bytes)===row.sha256,'Pinned addon bytes');need(/^[A-Za-z0-9._-]+\.jar$/.test(installedName),'Unsafe addon name');
 if(installedName!==row.filename){
  const obsolete=path.join(source,'mods',row.filename);
  try{const stat=await lstat(obsolete);need(stat.isFile()&&!stat.isSymbolicLink()&&sha256(await readFile(obsolete))===row.sha256,'Unexpected failed staging file');await unlink(obsolete);}catch(e){if(e.code!=='ENOENT')throw e;}
 }
 await prepared(path.join(source,'mods',installedName),bytes);descriptor.externalDownloads['mods/'+installedName]=row.download_url;
}
const adapter=await readFile(expansion.compat.jar);need(sha256(adapter)===expansion.compat.sha256,'Adapter changed');await prepared(path.join(source,'mods',expansion.compat.filename),adapter);
// The earlier rejected attempt never published a manifest; replace only its local descriptor.
await writeFile(path.join(stage,'descriptor.json'),JSON.stringify(descriptor,null,2)+'\n');
await keyPolicy();const key=createPrivateKey(await readFile(keyFile));need(createPublicKey(key).export({type:'spki',format:'der'}).subarray(-32).toString('base64')===config.publicKey,'Wrong key');
const result=await publishPack({source,output,keyFile,baseUrl:'https://files.erezcraft.com/',descriptor});
need(result.catalog.sequence===45&&result.manifest.files.length===99,'Release closure changed');
for(const row of old.files){if(row.path===markerPath||row.path===oldCore)continue;need(JSON.stringify(result.manifest.files.find(r=>r.path===row.path))===JSON.stringify(row),'Unrelated file changed: '+row.path);}
const changed=result.manifest.files.filter(r=>!old.files.some(o=>JSON.stringify(o)===JSON.stringify(r)));need(changed.length===9&&result.manifest.files.some(r=>r.path===oldCore),'Only seven addons, compatibility adapter and pack marker may change');
await writeFile(path.join(stage,'publication.json'),JSON.stringify({sourceSequence:44,sequence:45,releaseId:descriptor.releaseId,oldCatalogSha256:sha256(catalogBytes),newCatalogSha256:sha256(await readFile(path.join(output,'catalog.json'))),files:99,clientJars:89,unchangedBaseFiles:90,removed:[],changed,core,addons:expansion.mods.map((row,i)=>({...row,installed_filename:installedNames[i]})),compat:expansion.compat,stage},null,2)+'\n');
console.log('SIGNED_CREATE_EXPANSION_SEQUENCE45_READY');
