"""Record alpha43 only when public signatures, installer and main server agree."""
from pathlib import Path
import base64,hashlib,json,socket,struct,time,urllib.request
from cryptography.hazmat.primitives.asymmetric.ed25519 import Ed25519PublicKey
ROOT=Path(__file__).resolve().parents[2];STAGE=ROOT/'.verification/vehicle-contacts-release'
load=lambda p:json.loads(p.read_text(encoding='utf8'))
report={name:load(STAGE/(file+'.json')) for name,file in [('publication','published'),('server','server-deployed'),('delivery','delivery'),('https_stage','https-staged'),('disk_housekeeping','files-disk-housekeeping')]}
contacts=load(ROOT/'docs/verification/VEHICLE_CONTACTS.json');roads=load(ROOT/'docs/verification/RD01_THREE_BUILDERS.json')
assert report['publication']['sequence']==43 and report['server']['passed'] and report['delivery']['passed'] and contacts['passed'] and roads['passed']
config=load(Path('D:/repos/erezcraft/config/launcher.downloads.json'));key=Ed25519PublicKey.from_public_bytes(base64.b64decode(config['publicKey']))
def decode(raw):
 e=json.loads(raw);b=base64.b64decode(e['payload']);key.verify(base64.b64decode(e['signature']),b);return json.loads(b)
catalog=decode(urllib.request.urlopen(config['catalogUrl'],timeout=25).read());assert catalog['sequence']==43
s=next(s for s in catalog['servers'] if s['id']=='archipelago');raw=urllib.request.urlopen(s['manifestUrl'],timeout=25).read();assert hashlib.sha256(raw).hexdigest()==s['manifestSha256'];m=decode(raw);assert m['sequence']==43
core=next(f for f in m['files'] if f['path'].startswith('mods/interstice-'));assert core['sha256']==report['server']['jar_sha256']==report['publication']['core_sha256']==contacts['candidate']['sha256']
assert core['sha256']=='1fa3ac98f42845e0ad36077c93fc879cf48bfd65b1bc532a7255498832133d5a'
def varint(v):
 b=bytearray()
 while True:
  n=v&127;v>>=7;b.append(n|(128 if v else 0))
  if not v:return bytes(b)
def exact(sock,n):
 b=b''
 while len(b)<n:
  x=sock.recv(n-len(b));assert x,'Game status closed';b+=x
 return b
def readint(sock):
 value=0
 for i in range(5):
  b=exact(sock,1)[0];value|=(b&127)<<(7*i)
  if not b&128:return value
 raise ValueError('Status varint')
host='mc.erezcraft.com';h=host.encode();payload=b'\0'+varint(767)+varint(len(h))+h+struct.pack('>H',25565)+b'\1';started=time.monotonic()
with socket.create_connection((host,25565),timeout=8) as sock:
 sock.settimeout(8);sock.sendall(varint(len(payload))+payload+b'\1\0');length=readint(sock);assert 0<length<2000000;assert readint(sock)==0;n=readint(sock);status=json.loads(exact(sock,n))
assert status['version']['protocol']==767
report['public_game_status']=dict(host=host,port=25565,version=status['version'],online=status['players']['online'],max=status['players']['max'],roundtrip_ms=round((time.monotonic()-started)*1000,1))
report.update(passed=True,date='2026-11-01',sequence=43,core=core,client_jars=81,managed_files=91,unchanged_client_files=89,server_jars=69,unchanged_server_jars=68,owner_profile_modified=False,backups_created=False,contacts_evidence='VEHICLE_CONTACTS.json',roads_evidence='RD01_THREE_BUILDERS.json',limits=['No ten-player capacity or natural Survival acceptance','Contact native R8 used prior driver resolver; final isolated dedicated R14 verified exact published JAR','Existing unloaded user vehicles were not forcibly loaded or moved'])
(ROOT/'docs/verification/ROADS_CONTACTS_RELEASE.json').write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n',encoding='utf8')
note='> 01.11.2026: опубликована **alpha.43 / sequence43**, клиент и основной сервер **preview.149-vehicle-contacts**, UI **0.5.0** прежний. RD01: дороги, мосты, расчистка деревьев/руды, запасы и последовательные проекты; три строителя ×100 м dedicated и ×128 м native, холодное сохранение и мост над нижним токсином PASS. Hummer/Eitan/Skat: разделение с существами, ограниченные наезды и защита пассажиров; dedicated R14 точного JAR, native R8 с описанной разницей резолвера водителя PASS. Installer42→43/ремонт/повтор PASS, основной сервер healthy/69JAR, 68 остальных прежние; клиент81JAR/91файл/89 прежних. Миры, настройки, OP и допуск сохранены; копий нет. Нужен полный перезапуск Minecraft через лаунчер. Capacity10 и естественный Survival не измерены. Следующая публикация sequence>43. [Отчёт](LINK).\n\n'
for name,link in [('AGENTS.md','docs/ROADS_CONTACTS_RELEASE.md'),('README.md','docs/ROADS_CONTACTS_RELEASE.md'),('docs/HANDOFF.md','ROADS_CONTACTS_RELEASE.md'),('docs/progress/AUTONOMOUS.md','../ROADS_CONTACTS_RELEASE.md')]:
 p=ROOT/name;old=p.read_text(encoding='utf8');n=note.replace('LINK',link)
 if not old.startswith(n):p.write_text(n+old,encoding='utf8')
print(json.dumps(dict(passed=True,sequence=43,main_health=report['server']['health'],public_game_status=report['public_game_status'],delivery_passed=True)))
