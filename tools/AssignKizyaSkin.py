"""Assign the personal PNG through Drasl's supported API; credentials stay on VPS."""
from pathlib import Path
import subprocess,json,hashlib
ROOT=Path(__file__).resolve().parents[1];STAGE=ROOT/'.verification/avatar-pk03-release'
ART=Path('D:/repos/Blender/creations/28_kizya_skin');skin=ART/'exports/Kizya_Pink_PK03_slim_64x64.png'
sha=hashlib.sha256(skin.read_bytes()).hexdigest()
assert sha=='659896ce1124445a6aa865d0d223d4244f5e39aefa42db6cc2ba060acffc701d'
native=json.loads((STAGE/'native.json').read_text());assert native['passed'] and native['visual_gate_passed'] and native['skin_sha256']==sha
transport=['-i','C:/Users/Dimon/.ssh/erez_vps_193_148_59_26_ed25519','-o','IdentitiesOnly=yes','-o','UserKnownHostsFile=C:/Users/Dimon/.ssh/known_hosts_erez_vps','-o','HostKeyAlias=193.148.59.26','-o','StrictHostKeyChecking=yes','-o','BatchMode=yes']
host='root@193.148.59.26'
subprocess.run(['scp','-q',*transport,str(skin),host+':/tmp/erez-kizya-PK03.png'],check=True,timeout=30)
code=r'''
from pathlib import Path
import urllib.request,sqlite3,json,hashlib,base64,subprocess,datetime
from cryptography.hazmat.primitives.serialization import load_pem_public_key
from cryptography.hazmat.primitives.asymmetric.padding import PKCS1v15
from cryptography.hazmat.primitives.hashes import SHA1
target='f644c73e-3c3f-4bbd-83e5-074e8c552b31';origin='https://auth.erezcraft.com'
c=sqlite3.connect('file:/opt/erezcraft/auth/data/drasl/drasl.db?mode=ro',uri=True)
def state():return {r[0]:r[1:] for r in c.execute('select uuid,name,skin_hash,skin_model,cape_hash from players')}
before=state();assert before[target][0]=='kizya'
credential=c.execute('select u.api_token from users u join players p on p.user_uuid=u.uuid where p.uuid=?',(target,)).fetchone()[0]
assert credential,'Personal API authorization unavailable'
ip=subprocess.check_output(['docker','inspect','--format','{{range .NetworkSettings.Networks}}{{.IPAddress}}{{end}}','erezcraft-auth-drasl-1'],text=True).strip()
base='http://'+ip+':25585';route='/drasl/api/v3/players/'+target
def api(data=None):
 req=urllib.request.Request(base+route,data=None if data is None else json.dumps(data).encode(),method='GET' if data is None else 'PATCH',headers={'Authorization':'Bearer '+credential,'Content-Type':'application/json'})
 with urllib.request.urlopen(req,timeout=20) as response:return json.load(response)
current=api();assert current['uuid']==target and current['name']=='kizya'
png=Path('/tmp/erez-kizya-PK03.png').read_bytes();assert hashlib.sha256(png).hexdigest()==EXPECTED
updated=api(dict(skinBase64=base64.b64encode(png).decode(),skinModel='slim'))
assert updated['uuid']==target and updated['skinModel']=='slim' and updated['capeUrl']==current['capeUrl']
after=state();assert all(after[k]==v for k,v in before.items() if k!=target) and before.keys()==after.keys()
assert after[target][0]==before[target][0] and after[target][-1]==before[target][-1]
with urllib.request.urlopen(origin+'/authlib-injector',timeout=20) as r:metadata=json.load(r)
with urllib.request.urlopen(origin+'/session/minecraft/profile/'+target.replace('-','')+'?unsigned=false',timeout=20) as r:profile=json.load(r)
prop=next(p for p in profile['properties'] if p['name']=='textures')
load_pem_public_key(metadata['signaturePublickey'].encode()).verify(base64.b64decode(prop['signature']),prop['value'].encode(),PKCS1v15(),SHA1())
textures=json.loads(base64.b64decode(prop['value']))['textures'];texture=textures['SKIN'];assert texture['metadata']['model']=='slim' and texture['url'].startswith(origin+'/textures/')
with urllib.request.urlopen(texture['url'],timeout=20) as r:delivered=r.read(65537)
assert hashlib.sha256(delivered).hexdigest()==EXPECTED and delivered==png
report=dict(assigned=True,revision='PK03',utc=datetime.datetime.now(datetime.timezone.utc).isoformat(),name='kizya',uuid=target,variant='slim',signed_public_profile=True,signature_cryptographically_verified=True,texture_url=texture['url'],source_sha256=EXPECTED,delivered_sha256=hashlib.sha256(delivered).hexdigest(),other_profiles_unchanged=True,other_profiles_checked=len(before)-1,cape_preserved=True,api_used=True,database_modified_directly=False,backups_created=False,server_restarted=False)
print(json.dumps(report))
'''.replace('EXPECTED',repr(sha))
run=subprocess.run(['ssh',*transport,host,'python3','-'],input=code,capture_output=True,text=True,encoding='utf8',timeout=60)
assert run.returncode==0,run.stderr[-1600:]
d=json.loads(run.stdout);(STAGE/'skin-assigned.json').write_text(json.dumps(d,indent=2)+'\n',encoding='utf8');print(json.dumps(d))
