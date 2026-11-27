from pathlib import Path
import hashlib,json,os,shutil
R=Path(__file__).resolve().parents[2];S=R/'.verification/shader-startup-r1'
load=lambda p:json.loads(p.read_text());sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
old=load(R/'.verification/ntm-r1/release47-candidate.json');core=load(S/'candidate.json')
root=S/'client48';assert not root.exists();root.mkdir()
for rel,digest in old['files'].items():
 src=Path(old['root'])/rel;assert sha(src)==digest
 if rel.startswith('mods/interstice-'):continue
 dst=root/rel;dst.parent.mkdir(parents=True,exist_ok=True)
 if src.suffix in {'.jar','.zip'}:os.link(src,dst)
 else:shutil.copyfile(src,dst)
shutil.copyfile(core['jar'],root/'mods'/Path(core['jar']).name)
marker=root/'config/erezcraft-pack.json';d=load(marker);d.update(packVersion='0.1.0-alpha.48',deliveryRelease=48,interstice=core['version']);marker.write_text(json.dumps(d,indent=2)+'\n')
files={p.relative_to(root).as_posix():sha(p) for p in root.rglob('*') if p.is_file()}
unchanged=sum(files.get(n)==h for n,h in old['files'].items());assert len(files)==117 and unchanged==115
proof=dict(root=str(root),files=files,core=core,compat=old['compat'],ntm=old['ntm'],source_offers=[],client_jars=98,base_files_preserved=115,server_changed=False)
(S/'release48-candidate.json').write_text(json.dumps(proof,indent=2)+'\n')
# Keep the established signing ACL checks; customize only the release descriptor and closure.
original=(R/'tools/ntm/release.mjs').read_text(encoding='utf-8')
prefix=original[:original.index('const accepted=')].replace("stage=path.join(project,'.verification/ntm-r1')","stage=path.join(project,'.verification/shader-startup-r1')")
security=original[original.index('const keyFile='):original.index("const catalogBytes=")]
body=r"""
const candidate=await load(path.join(stage,'release48-candidate.json'));
const check=await load(path.join(project,'.verification/ntm-native-shader-r1/ntm-native-validation.json'));
need(check.passed&&check.startup_shaders_enabled&&check.shader_reload_before_world&&check.resource_reload_before_world,'Actual cold shader startup/reloads required');
const catalogBytes=await get(config.catalogUrl),catalog=decodeSigned(catalogBytes,publicKey);
need(catalog.sequence===47,'Expected alpha47 channel');
need(catalogBytes.equals(await readFile(path.join(output,'catalog.json'))),'Local/public catalog moved');
const server=catalog.servers.find(s=>s.id==='archipelago');
const oldBytes=await get(server.manifestUrl);need(sha256(oldBytes)===server.manifestSha256,'Base manifest hash');
const old=decodeSigned(oldBytes,publicKey);need(old.sequence===47&&old.files.length===117,'Base closure');
for(const [p,h] of Object.entries(candidate.files))need(sha256(await readFile(path.join(candidate.root,p)))===h,'Candidate changed: '+p);
const oldCore=old.files.find(f=>f.path.startsWith('mods/interstice-'));
need(oldCore.sha256===candidate.core.base_sha256,'Core base');
const descriptor={serverId:'archipelago',releaseId:'techmagic-0-1-0-alpha-48-shader-startup',sequence:48,expiresAt:Math.floor(Date.now()/1000)+30*86400,minecraft:old.minecraft,loader:old.loader,loaderVersion:old.loaderVersion,name:server.name,description:'Исправление запуска Minecraft с включёнными шейдерами · EREZ Dev',tag:server.tag,address:server.address,playable:true,managedConfig:old.files.filter(f=>f.path.startsWith('config/')&&f.policy==='managed').map(f=>f.path),externalDownloads:Object.fromEntries(old.files.filter(f=>new URL(f.url).origin==='https://cdn.modrinth.com').map(f=>[f.path,f.url]))};
await writeFile(path.join(stage,'descriptor48.json'),JSON.stringify(descriptor,null,2)+'\n');
const result=await publishPack({source:candidate.root,output,keyFile,baseUrl:'https://files.erezcraft.com/',descriptor});
need(result.catalog.sequence===48&&result.manifest.files.length===117,'Signed closure');
for(const row of old.files)if(![oldCore.path,'config/erezcraft-pack.json'].includes(row.path))need(JSON.stringify(result.manifest.files.find(f=>f.path===row.path))===JSON.stringify(row),'Unrelated file: '+row.path);
const changed=result.manifest.files.filter(f=>!old.files.some(o=>JSON.stringify(o)===JSON.stringify(f)));need(changed.length===2,'Only core and pack marker');
await writeFile(path.join(stage,'base-catalog48.json'),catalogBytes);await writeFile(path.join(stage,'base-manifest48.json'),oldBytes);
await writeFile(path.join(stage,'publication48.json'),JSON.stringify({sourceSequence:47,sequence:48,releaseId:descriptor.releaseId,oldCatalogSha256:sha256(catalogBytes),newCatalogSha256:sha256(await readFile(path.join(output,'catalog.json'))),files:117,clientJars:98,unchangedBaseFiles:115,changed,removed:[oldCore.path],core:candidate.core,compat:candidate.compat,ntm:candidate.ntm,source_offers:[],server_changed:false,public_catalog_changed:false},null,2)+'\n');
console.log('SIGNED_CLIENT_SHADER_HOTFIX48');
"""
(S/'release48.mjs').write_text(prefix+security+body,encoding='utf-8')
publish=(R/'tools/ntm/Publish47.py').read_text().replace('47','48').replace("S=R/'.verification/ntm-r1'","S=R/'.verification/shader-startup-r1'")
publish=publish.replace("decode(old)['sequence']==46","decode(old)['sequence']==47")
start=publish.index("    for name in ['server48-deployed.json'")
end=publish.index("    code='old='",start)
publish=publish[:start]+"""    assert load(S/'delivery48.json')['passed']
    assert all(load(S/('native-cold'+str(i)+'.json'))['passed'] for i in [1,2])
"""+publish[end:]
publish=publish.replace('unchanged_files=108','unchanged_files=115')
(S/'Publish48.py').write_text(publish)
delivery=(R/'tools/ntm/Delivery47.rs').read_text()
delivery=delivery.replace('47','48').replace('46','47').replace('nuclear-engineering','shader-startup').replace('social-economy','nuclear-engineering')
delivery=delivery.replace('.verification/ntm-r1','.verification/shader-startup-r1').replace('.verification/nuclear-engineering-r1/client','.verification/ntm-r1/client-candidate-release47-r2')
delivery=delivery.replace('checked,111','checked,117').replace('old.files.len(),111','old.files.len(),117').replace('repaired,9','repaired,2').replace('"checked":117,"repaired_on_update":9','"checked":117,"repaired_on_update":2')
delivery=delivery.replace('instance.join(&ntm.path)','instance.join(&core.path)').replace('hash(&p)?,ntm.sha256','hash(&p)?,core.sha256')
delivery=delivery.replace('"repaired_corrupt_ntm"','"repaired_corrupt_core"')
(S/'Delivery48.rs').write_text(delivery)
runner=(R/'tools/ntm/Delivery47.py').read_text().replace('47','48').replace("S=R/'.verification/ntm-r1'","S=R/'.verification/shader-startup-r1'")
runner=runner.replace("Path(__file__).with_name('Delivery48.rs')","(S/'Delivery48.rs')")
(S/'Delivery48.py').write_text(runner)
print(json.dumps(dict(files=len(files),unchanged=unchanged,server_restart_required=False)))
