"""Reclaim only one unused, immutable and registry-recoverable Docker image cache."""
from pathlib import Path
import sys,json
R=Path(__file__).resolve().parents[2];sys.path.insert(0,str(R/'tools/vehicle-audio'));from relay import remote
result=json.loads(remote('''import subprocess,json,urllib.request,urllib.parse,hashlib,shutil
r=lambda a:subprocess.check_output(a,text=True).strip()
tag='ghcr.io/navelil/erez-platform:692e60ad848180dfdb0addaa7a5624c9f1e54d70'
x=json.loads(r(['docker','image','inspect',tag]))[0]
expected='sha256:1bedbc3d56b4ea9b4abb4723baa373ea6433479f59da1477f3e6ba8d177223a1'
assert x['Id']==expected and x['RepoTags']==[tag]
digest='ghcr.io/navelil/erez-platform@'+expected;assert digest in x['RepoDigests']
all_containers=r(['docker','ps','-aq']).split()
assert all(c['Image']!=expected for c in json.loads(r(['docker','inspect',*all_containers])))
token_url='https://ghcr.io/token?'+urllib.parse.urlencode(dict(service='ghcr.io',scope='repository:navelil/erez-platform:pull'))
auth=json.loads(__import__('pathlib').Path('/root/.docker/config.json').read_text())['auths']['ghcr.io']['auth']
token=json.load(urllib.request.urlopen(urllib.request.Request(token_url,headers={'Authorization':'Basic '+auth}),timeout=15))['token']
url='https://ghcr.io/v2/navelil/erez-platform/manifests/'+expected
req=urllib.request.Request(url,headers={'Authorization':'Bearer '+token,'Accept':'application/vnd.oci.image.index.v1+json, application/vnd.oci.image.manifest.v1+json, application/vnd.docker.distribution.manifest.list.v2+json, application/vnd.docker.distribution.manifest.v2+json'})
with urllib.request.urlopen(req,timeout=15) as response:
 raw=response.read(2*1024*1024);assert response.headers.get('Docker-Content-Digest')==expected
assert 'sha256:'+hashlib.sha256(raw).hexdigest()==expected
manifest=json.loads(raw);assert manifest.get('manifests') or manifest.get('layers')
before=shutil.disk_usage('/var/www/erezcraft').free
# No force, prune, volumes or containers; Docker itself rejects a concurrently used image.
r(['docker','image','rm',tag])
after=shutil.disk_usage('/var/www/erezcraft').free
assert after>2*1024**3+50*1024**2
print(json.dumps(dict(passed=True,removed_unused_image_cache=expected,registry_exact_digest_verified=True,disk_before=before,disk_after=after,user_data_or_releases_removed=False,containers_removed=False)))
'''))
(R/'.verification/social-economy-r1/release-cache.json').write_text(json.dumps(result,indent=2)+'\n',encoding='utf8');print(json.dumps(result))
