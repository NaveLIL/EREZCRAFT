"""Prepare immutable alpha47 bytes and source offers; no signing or publication."""
from pathlib import Path
import argparse,hashlib,json,shutil,subprocess,sys,zipfile
R=Path(__file__).resolve().parents[2];S=R/'.verification/ntm-r1'
load=lambda p:json.loads(p.read_text(encoding='utf-8'))
sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
p=argparse.ArgumentParser();p.add_argument('--name',default='client-candidate-release47');a=p.parse_args()
assert a.name.startswith('client-candidate-release47') and a.name.replace('-','').isalnum()
target=S/a.name
assert not target.exists(),'Never silently replace a prepared release'
subprocess.run([sys.executable,str(R/'tools/ntm/PreparePack.py'),'--name',target.name,'--vehicle-core'],check=True)
core=load(S/'vehicle-core-candidate.json');compat=load(S/'compat-candidate.json');ntm=load(S/'candidate.json')
for pattern,name,digest in [('interstice-*.jar','interstice-'+core['version']+'.jar',core['sha256']),('erez-ntm-compat-*.jar','erez-ntm-compat-0.1.0.jar',compat['sha256'])]:
    old=next((target/'mods').glob(pattern));assert sha(old)==digest;dest=old.with_name(name)
    if old!=dest:assert not dest.exists();old.rename(dest)
cw=next((target/'mods').glob('colorwheel-*.jar'));cw.rename(cw.with_name('colorwheel-neoforge-1.3.2-mc1.21.1.jar'))
marker=target/'config/erezcraft-pack.json';data=load(marker);data.update(packVersion='0.1.0-alpha.47',deliveryRelease=47,interstice=core['version']);marker.write_text(json.dumps(data,indent=2)+'\n',encoding='utf-8')
social=target/'config/erez-social.json';data=load(social);assert data==dict(economyBridge=False,chatBridge=False,packVersion='0.1.0-alpha.46');data['packVersion']='0.1.0-alpha.47';social.write_text(json.dumps(data,indent=2)+'\n',encoding='utf-8')
offers=S/('source-offers-'+a.name.removeprefix('client-candidate-'));assert not offers.exists();offers.mkdir()
upstream=S/'upstream-source.zip';assert upstream.is_file()
with zipfile.ZipFile(upstream) as z:
    assert all(any(n.endswith('/'+wanted) for n in z.namelist()) for wanted in ['NOTICE.md','LICENSE','LICENSE.LESSER','LICENSES/LicenseRef-NTM-DE-Assets.txt'])
upname='ntm-de-beta14-'+ntm['source_commit']+'-'+sha(upstream)+'.zip';shutil.copyfile(upstream,offers/upname)
addon=offers/'erez-ntm-compat-0.1.0-source.zip'
files={p.relative_to(R).as_posix():p.read_bytes() for p in (R/'integrations/ntm-compat').rglob('*') if p.is_file()}
for p in [R/'tools/ntm/BuildCompat.py',R/'tools/ntm/ExactFmaCheck.java',R/'tools/ntm/DecayCheck.java']:
    if p.exists():files[p.relative_to(R).as_posix()]=p.read_bytes()
license_path=R/'integrations/ntm-compat/LICENSE'
files['LICENSE']=license_path.read_bytes();assert b'Apache License' in files['LICENSE']
with zipfile.ZipFile(addon,'w') as z:
    for name,raw in sorted(files.items()):
        entry=zipfile.ZipInfo(name,(2026,11,6,0,0,0));entry.compress_type=zipfile.ZIP_DEFLATED;entry.external_attr=0o644<<16;z.writestr(entry,raw)
addonname='erez-ntm-compat-0.1.0-source-'+sha(addon)+'.zip';addon.rename(offers/addonname)
notice=target/'config/erezcraft-notices/ntm.txt';notice.parent.mkdir(exist_ok=True)
notice.write_text('''EREZCRAFT alpha.47: NTM integration

NTM: Decentralized Edition beta.14 by SecretAgent12 and upstream contributors.
The official JAR is distributed unchanged as a separate file.
Project: https://github.com/SecretAgent12/NTM-Decentralized-Edition
Release: https://www.curseforge.com/minecraft/mc-mods/ntm-decentralized-edition/files/9434569
Source commit: '''+ntm['source_commit']+'''
Corresponding upstream source, licenses, copyright and asset notices:
https://files.erezcraft.com/sources/'''+upname+'''

EREZ NTM Compatibility is a community addon by EREZ Dev, not made by
SecretAgent12 and not affiliated with NTM: Decentralized Edition.
Separate addon source (Apache-2.0):
https://files.erezcraft.com/sources/'''+addonname+'''

NTM code: LGPL-3.0-only with the upstream additional terms and third-party
exceptions. Original NTM: DE media have their own asset license; see the
complete source archive. No NTM media are copied into the EREZ addon.
Colorwheel by its contributors: https://modrinth.com/mod/colorwheel
''',encoding='utf-8')
files={p.relative_to(target).as_posix():sha(p) for folder in ['mods','config','resourcepacks','shaderpacks'] for p in (target/folder).rglob('*') if p.is_file()}
owned=target/'.owned-ntm-candidate';assert owned.read_text().startswith('Unsigned local pack;');owned.unlink()
base=load(R/'.verification/social-economy-r1/client-candidate.json')['files']
unchanged=sum(files.get(n)==h for n,h in base.items());assert len(files)==117 and unchanged==108
assert len(list((target/'mods').glob('*.jar')))==98
receipt=dict(root=str(target),files=files,client_jars=98,sequence=47,base_sequence=46,base_files_preserved=unchanged,core=core,compat=compat,ntm=ntm,source_offers=[dict(path=str(p),sha256=sha(p),bytes=p.stat().st_size,url='https://files.erezcraft.com/sources/'+p.name) for p in sorted(offers.glob('*.zip'))],published=False)
(S/'release47-candidate.json').write_text(json.dumps(receipt,indent=2)+'\n',encoding='utf-8')
print(json.dumps({k:v for k,v in receipt.items() if k not in ['files','core','compat','ntm','source_offers']}))
