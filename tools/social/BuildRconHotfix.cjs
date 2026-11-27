const fs=require('node:fs'),path=require('node:path'),crypto=require('node:crypto'),cp=require('node:child_process');
const W='D:/repos/bublik-worktrees/minecraft-social-economy',R='D:/repos/Minecraft/EREZCRAFT',S=path.join(R,'.verification/bublik-rcon-reset-r1');
const git=(...args)=>cp.execFileSync('git.exe',['-C',W,...args],{encoding:'utf8'}).trim(),sha=b=>crypto.createHash('sha256').update(b).digest('hex');
const need=(v,m)=>{if(!v)throw Error(m);},base='df3004a7f3fa1f883090da945c7aa78112f8e331';
need(git('status','--porcelain','--','src/modules/minecraft','tests/minecraft')==='','Committed scoped patch required');
need(git('diff','--name-only',base,'HEAD','--','src')==='src/modules/minecraft/services/rcon-service.ts','Only RCON service may change');
const check=JSON.parse(fs.readFileSync(path.join(S,'checks.json'),'utf8'));need(check.passed,'Reset/backoff tests required');
need(sha(fs.readFileSync(path.join(W,'src/modules/minecraft/services/rcon-service.ts')))===check.source_sha256,'Source changed after tests');
const source=fs.readFileSync(path.join(R,'.verification/social-economy-r1/bot-dist/modules/minecraft/services/rcon-service.js'),'utf8');
need(source.indexOf("candidate.on('error'")<source.indexOf('candidate.connect()')&&source.includes('await closeConnection(candidate)'),'Fresh emitted lifecycle fix required');
const {obfuscatorConfig}=require(path.join(W,'scripts/obfuscate.js')),{verifyProtectedArtifact}=require(path.join(W,'scripts/verify-protected-artifact.js'));
const obfuscator=require(path.join(W,'node_modules/javascript-obfuscator'));
const expected=path.join(S,'expected'),protectedDir=path.join(S,'protected');fs.mkdirSync(expected,{recursive:true});fs.mkdirSync(protectedDir,{recursive:true});
fs.writeFileSync(path.join(expected,'rcon-service.js'),source);const bytes=obfuscator.obfuscate(source,obfuscatorConfig).getObfuscatedCode();fs.writeFileSync(path.join(protectedDir,'rcon-service.js'),bytes);
// Verify the real module entry point and dependency closure, retaining the
// previously accepted protected files and replacing only the patched service.
const protectedModule=path.join(S,'protected-module');fs.cpSync(path.join(R,'.verification/social-economy-r1/bot-protected/modules/minecraft'),protectedModule,{recursive:true});
fs.writeFileSync(path.join(protectedModule,'services/rcon-service.js'),bytes);verifyProtectedArtifact(path.join(R,'.verification/social-economy-r1/bot-dist/modules/minecraft'),protectedModule);
const hash=sha(Buffer.from(bytes)),tag='bublik-n-bot:rcon-reset-'+hash.slice(0,12),context=path.join(S,'context');fs.mkdirSync(path.join(context,'dist/modules/minecraft/services'),{recursive:true});
fs.writeFileSync(path.join(context,'dist/modules/minecraft/services/rcon-service.js'),bytes);
const revision=git('rev-parse','HEAD'),tree=git('rev-parse','HEAD^{tree}');
const parent=JSON.parse(fs.readFileSync(path.join(R,'.verification/social-economy-r1/bot-overlay.json'),'utf8')),files={...parent.files,'dist/modules/minecraft/services/rcon-service.js':hash};
const overlaySha256=sha(Buffer.from(JSON.stringify(files)));
fs.writeFileSync(path.join(context,'Dockerfile'),'FROM bublik-n-bot:minecraft-social-2aa4541cf749\nUSER root\nCOPY --chown=node:node dist/modules/minecraft/services/rcon-service.js /app/dist/modules/minecraft/services/rcon-service.js\nLABEL org.opencontainers.image.revision="'+revision+'" io.bublik.release.source-tree="'+tree+'" io.erez.minecraft.rcon-reset-base="'+base+'" io.erez.minecraft.overlay-sha256="'+overlaySha256+'"\nUSER node\n');
const fixture=fs.readFileSync(path.join(W,'tests/minecraft/fixtures/rcon-reset-child.ts'),'utf8').replace("'../../../src/modules/minecraft/services/rcon-service'","'/app/dist/modules/minecraft/services/rcon-service.js'");
fs.writeFileSync(path.join(S,'rcon-reset.cjs'),require(path.join(W,'node_modules/esbuild')).transformSync(fixture,{loader:'ts',format:'cjs',target:'node22'}).code);
const proof={prepared:true,tag,baseImage:'bublik-n-bot:minecraft-social-2aa4541cf749',baseImageId:'sha256:4f2368bde74f4ed591cc6868e7a736e56da572646afefb1fd67957939a144819',sourceRevision:revision,sourceTree:tree,baseRevision:base,path:'dist/modules/minecraft/services/rcon-service.js',sha256:hash,overlaySha256,sourceSha256:check.source_sha256,fixtureSha256:sha(fs.readFileSync(path.join(S,'rcon-reset.cjs'))),protectedRuntime:true,schemaChanges:false,gameChanges:false};
fs.writeFileSync(path.join(S,'candidate.json'),JSON.stringify(proof,null,2)+'\n');console.log(JSON.stringify({prepared:true,tag,changedRuntimeFiles:1,sourceRevision:revision}));
