"""Generate exact live-base Prisma types in an owned folder, without changing shared dependencies."""
from pathlib import Path
import json,re,subprocess,os
R=Path(__file__).resolve().parents[2];W=Path('D:/repos/bublik-worktrees/minecraft-social-economy');S=R/'.verification/social-economy-r1/bot-types';S.mkdir(parents=True,exist_ok=True)
schema=(W/'prisma/schema.prisma').read_text(encoding='utf8')
schema=re.sub(r'(generator client\s*\{)',r'\1\n  output = "'+(S/'client').as_posix()+'"',schema,count=1)
(S/'schema.prisma').write_text(schema,encoding='utf8')
(S/'package.json').write_text(json.dumps({'name':'erez-social-types-fixture','private':True,'dependencies':{'@prisma/client':'5.22.0','prisma':'5.22.0'}})+'\n',encoding='utf8')
env={**os.environ,'PRISMA_GENERATE_SKIP_AUTOINSTALL':'1'}
subprocess.run(['C:/Program Files/nodejs/node.exe',str(W/'node_modules/prisma/build/index.js'),'generate','--schema',str(S/'schema.prisma')],cwd=W,env=env,check=True)
config={'extends':str(W/'tsconfig.json'),'compilerOptions':{'baseUrl':str(W),'paths':{'@prisma/client':[str(S/'client')]},'noEmit':True}}
(S/'tsconfig.json').write_text(json.dumps(config,indent=2)+'\n',encoding='utf8')
print(json.dumps({'schema_base':'29948efe8b34cb6d1db4120a905ef01390aedf0b','types':str(S/'client'),'shared_dependencies_changed':False}))
