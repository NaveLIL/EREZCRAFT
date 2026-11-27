from pathlib import Path
import os,json,subprocess
R=Path(__file__).resolve().parents[2];W=Path('D:/repos/bublik-worktrees/minecraft-social-economy');S=R/'.verification/social-economy-r1'
env={**os.environ,'DISCORD_TOKEN':'owned-test-token','DISCORD_CLIENT_ID':'000000000000000000','DATABASE_URL':'postgresql://fixture:fixture@127.0.0.1:1/unavailable','REDIS_URL':'redis://127.0.0.1:1','NO_COLOR':'1'}
tests=[str(p.relative_to(W)) for p in (W/'tests/minecraft').glob('*.test.ts')]
r=subprocess.run(['C:/Program Files/nodejs/node.exe',str(W/'node_modules/tsx/dist/cli.mjs'),'--test',*tests],cwd=W,env=env,encoding='utf8',errors='replace',capture_output=True)
(S/'bot-unit-tests.log').write_text(r.stdout+r.stderr,encoding='utf8')
result={'passed':r.returncode==0,'test_files':len(tests),'tail':(r.stdout+r.stderr).splitlines()[-35:]};(S/'bot-unit-tests.json').write_text(json.dumps(result,indent=2)+'\n',encoding='utf8');print(json.dumps(result));raise SystemExit(r.returncode)
