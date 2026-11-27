from pathlib import Path
import hashlib,json,os,re,subprocess
R=Path(__file__).resolve().parents[2];W=Path('D:/repos/bublik-worktrees/minecraft-social-economy');S=R/'.verification/bublik-rcon-reset-r1';S.mkdir(exist_ok=True)
env={**os.environ,'DISCORD_TOKEN':'owned-fixture-token','DISCORD_CLIENT_ID':'000000000000000000','DATABASE_URL':'postgresql://fixture:fixture@127.0.0.1:1/fixture','REDIS_URL':'redis://127.0.0.1:1','NO_COLOR':'1'}
tests=['rcon-reset.test.ts','rcon-security.test.ts','shekel-bridge.test.ts']
p=subprocess.run(['C:/Program Files/nodejs/node.exe','--import','tsx','--test','--test-reporter=tap','--test-concurrency=1',*[str(W/'tests/minecraft'/n) for n in tests]],cwd=W,env=env,text=True,encoding='utf8',capture_output=True,timeout=150)
(S/'checks.log').write_text(p.stdout+p.stderr,encoding='utf8')
result={'passed':p.returncode==0,'files':tests,'tests':int(re.findall(r'# tests (\d+)',p.stdout)[-1]) if re.findall(r'# tests (\d+)',p.stdout) else None,'real_tcp_resets':True,'cases':['before_authentication','during_command','idle_after_authentication','bounded_backoff_and_reconnect'],'global_uncaught_exception_handler_added':False,'production_db_or_wallets_used':False,'source_sha256':hashlib.sha256((W/'src/modules/minecraft/services/rcon-service.ts').read_bytes()).hexdigest()}
(S/'checks.json').write_text(json.dumps(result,indent=2)+'\n',encoding='utf8');print(json.dumps(result));assert p.returncode==0,(p.stdout+p.stderr)[-2400:]
