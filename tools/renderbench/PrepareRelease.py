"""Prepare alpha44 tools from the proven alpha43 workflow; does not publish."""
from pathlib import Path
ROOT=Path(__file__).resolve().parents[2];OLD=ROOT/'tools/vehicle-contacts';NEW=ROOT/'tools/industrial-release';NEW.mkdir(exist_ok=True)
def common(t):return t.replace('vehicle-contacts-release','industrial-performance-release').replace('roads-contacts-alpha43','industrial-performance-alpha44').replace('techmagic-0-1-0-alpha-43-roads-contacts','techmagic-0-1-0-alpha-44-industrial-performance')
t=(OLD/'release.mjs').read_text(encoding='utf-8');start=t.index('const accepted=');end=t.index('const config=',start)
t=t[:start]+'''const accepted=await load(path.join(project,'docs/verification/INDUSTRIAL_PERFORMANCE_RELEASE_ACCEPTANCE.json')),core=await load(path.join(project,'.verification/renderbench-r1/final-candidate.json'));
need(accepted.passed&&accepted.candidate.sha256===core.sha256,'Final native/cold/industrial acceptance gates');
'''+t[end:]
t=common(t)
t=t.replace("catalog.sequence===42","catalog.sequence===43").replace("releaseId==='techmagic-0-1-0-alpha-42-hummer'","releaseId==='techmagic-0-1-0-alpha-43-roads-contacts'").replace("old.sequence===42","old.sequence===43").replace('Expected alpha42','Expected alpha43')
t=t.replace(".verification/hummer-release/client",".verification/vehicle-contacts-release/client")
t=t.replace('marker.deliveryRelease===42','marker.deliveryRelease===43').replace('marker.deliveryRelease=43','marker.deliveryRelease=44').replace("marker.packVersion='0.1.0-alpha.43'","marker.packVersion='0.1.0-alpha.44'")
t=t.replace('sequence:43','sequence:44').replace('sourceSequence:42','sourceSequence:43').replace('result.catalog.sequence===43','result.catalog.sequence===44')
t=t.replace('RD01 roads and bridges; vehicle collision response - EREZ Dev','Create workshop and optimized Hummer/RD01 rendering - EREZ Dev').replace('SIGNED_ROADS_CONTACTS_SEQUENCE43_READY','SIGNED_INDUSTRIAL_PERFORMANCE_SEQUENCE44_READY')
(NEW/'release.mjs').write_text(t,encoding='utf-8')
t=common((OLD/'Publish.py').read_text(encoding='utf-8')).replace('(42,43)','(43,44)').replace("['sequence']==43","['sequence']==44").replace("['sequence']==42","['sequence']==43").replace('sequence=43','sequence=44')
(NEW/'Publish.py').write_text(t,encoding='utf-8')
t=common((OLD/'delivery.py').read_text(encoding='utf-8')).replace('roads-contacts-delivery-check','industrial-performance-delivery-check');(NEW/'delivery.py').write_text(t,encoding='utf-8')
t=(OLD/'DeliveryCheck.rs').read_text(encoding='utf-8').replace('vehicle-contacts-release','industrial-performance-release')
t=t.replace('techmagic-0-1-0-alpha-43-roads-contacts','NEW_RELEASE').replace('techmagic-0-1-0-alpha-42-hummer','techmagic-0-1-0-alpha-43-roads-contacts').replace('NEW_RELEASE','techmagic-0-1-0-alpha-44-industrial-performance')
t=t.replace('old.sequence,42','old.sequence,43').replace('manifest.sequence,43','manifest.sequence,44').replace('.verification/hummer-release/client','.verification/vehicle-contacts-release/client').replace('interstice-0.7.0-preview.146-hummer-r1.jar','interstice-0.7.0-preview.149-vehicle-contacts.jar').replace('"old_sequence":42,"sequence":43','"old_sequence":43,"sequence":44').replace('ROADS_CONTACTS_42_TO_43','INDUSTRIAL_PERFORMANCE_43_TO_44')
(NEW/'DeliveryCheck.rs').write_text(t,encoding='utf-8')
t=common((OLD/'Deploy.py').read_text(encoding='utf-8')).replace('core149 deployment','core154 deployment')
t=t.replace('interstice-0.7.0-preview.147-hummer-commands.jar','interstice-0.7.0-preview.149-vehicle-contacts.jar').replace('1e2d540f2e5a57f8b282f3b824837f5c46de20079a109939a84fe9370275a6cf','1fa3ac98f42845e0ad36077c93fc879cf48bfd65b1bc532a7255498832133d5a')
t=t.replace("ROOT/'docs/verification/VEHICLE_CONTACTS.json'","ROOT/'docs/verification/INDUSTRIAL_PERFORMANCE_RELEASE_ACCEPTANCE.json'")
old="players=rcon('list');rcon('save-all flush');subprocess.run(['docker','stop','-t','40',C],check=True,capture_output=True,text=True,timeout=45)"
new="""players=rcon('list');rcon('save-all flush')
# Atomic server-thread condition prevents the list/stop login race. No player is kicked.
import time
policy=json.loads(run(['docker','inspect',C]))[0]['HostConfig']['RestartPolicy'];original_policy=policy['Name'] or 'no'
if original_policy=='on-failure' and policy.get('MaximumRetryCount',0):original_policy+=':'+str(policy['MaximumRetryCount'])
subprocess.run(['docker','update','--restart=no',C],check=True,capture_output=True)
try:
 try:rcon('execute unless entity @a run stop')
 except subprocess.CalledProcessError:pass # RCON may close during the successful normal stop.
 for _ in range(35):
  if run(['docker','inspect','--format','{{.State.Status}}',C])=='exited':break
  time.sleep(1)
 if run(['docker','inspect','--format','{{.State.Status}}',C])!='exited':
  subprocess.run(['docker','update','--restart='+original_policy,C],check=True,capture_output=True)
  print(json.dumps(dict(installed=False,deferred_players_present=True,players=rcon('list'),production_changed=False)));raise SystemExit(0)
except BaseException:
 subprocess.run(['docker','update','--restart='+original_policy,C],check=True,capture_output=True);raise
(stage/'restart-policy.json').write_text(json.dumps(policy))"""
assert old in t;t=t.replace(old,new)
t=t.replace("(stage/'installed.json').write_text(json.dumps(receipt,indent=2));subprocess.run", "receipt['empty_server_atomic_stop']=True;(stage/'installed.json').write_text(json.dumps(receipt,indent=2));subprocess.run(['docker','update','--restart='+original_policy,C],check=True,capture_output=True);subprocess.run")
t=t.replace("if saved.exists():saved.rename(old)\n subprocess.run", "if saved.exists():saved.rename(old)\n subprocess.run(['docker','update','--restart='+original_policy,C],check=True,capture_output=True)\n subprocess.run")
(NEW/'Deploy.py').write_text(t,encoding='utf-8')
print('ALPHA44_TOOLS_PREPARED_NO_PUBLICATION')
