/** Retain the exact live image and replace only the changed protected Minecraft module files. */
const fs=require('node:fs'),path=require('node:path'),crypto=require('node:crypto'),cp=require('node:child_process');
const root='D:/repos/Minecraft/EREZCRAFT',stage=path.join(root,'.verification/social-economy-r1'),work='D:/repos/bublik-worktrees/minecraft-social-economy';
const obfuscator=require(path.join(work,'node_modules/javascript-obfuscator'));
const {obfuscatorConfig}=require(path.join(work,'scripts/obfuscate.js'));
const {verifyProtectedArtifact}=require(path.join(work,'scripts/verify-protected-artifact.js'));
const need=(ok,reason)=>{if(!ok)throw Error(reason);};
const git=(...args)=>cp.execFileSync('git.exe',['-C',work,...args],{encoding:'utf8'}).trim();
const base='29948efe8b34cb6d1db4120a905ef01390aedf0b',revision=git('rev-parse','HEAD'),tree=git('rev-parse','HEAD^{tree}');
git('merge-base','--is-ancestor',base,'HEAD');
need(git('status','--porcelain','--','src/modules/minecraft','tests/minecraft')==='','Committed scoped source required');
const changed=git('diff','--name-only',base,'HEAD','--','src/modules/minecraft').split(/\r?\n/).filter(Boolean);
need(changed.length>5&&changed.every(n=>n.startsWith('src/modules/minecraft/')&&n.endsWith('.ts')),'Scoped TS overlay only');
const source=path.join(stage,'bot-dist/modules/minecraft'),protectedDir=path.join(stage,'bot-protected/modules/minecraft');
function visit(dir){for(const name of fs.readdirSync(dir)){const file=path.join(dir,name),rel=path.relative(source,file);if(fs.statSync(file).isDirectory()){visit(file);continue;}if(!name.endsWith('.js'))throw Error('Unexpected emitted artifact');const output=path.join(protectedDir,rel);fs.mkdirSync(path.dirname(output),{recursive:true});fs.writeFileSync(output,obfuscator.obfuscate(fs.readFileSync(file,'utf8'),obfuscatorConfig).getObfuscatedCode());}}
visit(source);verifyProtectedArtifact(source,protectedDir);
const sha=data=>crypto.createHash('sha256').update(data).digest('hex'),context=path.join(stage,'bot-image-context');
const files={};
for(const name of changed){const rel=name.slice(4).replace(/\.ts$/,'.js'),bytes=fs.readFileSync(path.join(stage,'bot-protected',rel)),target=path.join(context,'dist',rel);need(!bytes.includes(Buffer.from('sourceMappingURL=')),'No source maps');fs.mkdirSync(path.dirname(target),{recursive:true});fs.writeFileSync(target,bytes);files['dist/'+rel]=sha(bytes);}
const digest=sha(Buffer.from(JSON.stringify(files))),tag='bublik-n-bot:minecraft-social-'+digest.slice(0,12);
const dockerfile='FROM bublik-n-bot:pb-squad-control-29948ef\nUSER root\nCOPY --chown=node:node dist/modules/minecraft/ /app/dist/modules/minecraft/\nLABEL org.opencontainers.image.revision="'+revision+'" io.bublik.release.source-tree="'+tree+'" io.bublik.release.base-commit="'+base+'" io.erez.minecraft.source-base="'+base+'" io.erez.minecraft.overlay-sha256="'+digest+'"\nUSER node\n';
fs.writeFileSync(path.join(context,'Dockerfile'),dockerfile);
const proof={prepared:true,runtimeVerified:false,baseRevision:base,sourceRevision:revision,sourceTree:tree,baseImage:'bublik-n-bot:pb-squad-control-29948ef',baseImageId:'sha256:e8097d495ecd87fc50187392d75108aae3126470fa97864b5d22189d7839baff',tag,overlaySha256:digest,files,sourceFiles:changed,sourceSha256:Object.fromEntries(changed.map(n=>[n,sha(fs.readFileSync(path.join(work,n)))])),obfuscatorSeed:obfuscatorConfig.seed,otherModulesReplaced:false,schemaMigrations:false};
fs.writeFileSync(path.join(stage,'bot-overlay.json'),JSON.stringify(proof,null,2)+'\n');console.log(JSON.stringify({prepared:true,files:changed.length,tag,otherModulesReplaced:false}));
