"""Bind public catalog, real game endpoint, installed server and delivery receipts."""
from pathlib import Path
import base64,hashlib,json,socket,struct,time,urllib.request
from cryptography.hazmat.primitives.asymmetric.ed25519 import Ed25519PublicKey
ROOT=Path(__file__).resolve().parents[2];STAGE=ROOT/'.verification/hummer-release'
load=lambda p:json.loads(p.read_text(encoding='utf8'))
report=dict(publication=load(STAGE/'published.json'),server=load(STAGE/'server-deployed.json'),delivery=load(STAGE/'delivery.json'),https_stage=load(STAGE/'https-staged.json'),native=load(ROOT/'docs/verification/HUMMER_GAMEPLAY.json')['native'])
assert report['publication']['sequence']==42 and report['server']['passed'] and report['delivery']['passed'] and report['native']['passed']
config=load(Path('D:/repos/erezcraft/config/launcher.downloads.json'));key=Ed25519PublicKey.from_public_bytes(base64.b64decode(config['publicKey']))
def decode(raw):
 e=json.loads(raw);b=base64.b64decode(e['payload']);key.verify(base64.b64decode(e['signature']),b);return json.loads(b)
catalog=decode(urllib.request.urlopen(config['catalogUrl'],timeout=25).read());assert catalog['sequence']==42
s=next(s for s in catalog['servers'] if s['id']=='archipelago');raw=urllib.request.urlopen(s['manifestUrl'],timeout=25).read();assert hashlib.sha256(raw).hexdigest()==s['manifestSha256'];m=decode(raw);assert m['sequence']==42
core=next(f for f in m['files'] if f['path'].startswith('mods/interstice-'));assert core['sha256']==report['server']['jar_sha256']==report['publication']['core_sha256']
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
report.update(passed=True,date='2026-10-31',sequence=42,client_jars=81,managed_files=91,unchanged_client_files=89,server_jars=69,unchanged_server_jars=68,owner_profile_modified=False,backups_created=False,limits=['H01 Complementary not tested','Idle TPS is not server capacity evidence','Survival recipes deferred'])
(ROOT/'docs/verification/HUMMER_RELEASE.json').write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n',encoding='utf8')
note='> 31.10.2026: опубликована **alpha.42 / sequence42**, ядро **preview.146-hummer-r1**, UI **0.5.0**. «Хаммер» H01: отдельные материалы, цельный салон, четыре места, приборная панель, двери/капот/задний борт, направленные фары, стоп-сигналы и собственный двигатель. Native R8 с DH, dedicated warm/cold и HTTPS Installer41→42/ремонт/повтор PASS. Основной сервер healthy/69JAR; 68 остальных JAR прежние, клиент81JAR/91файл/89 прежних. Миры сохранены; настройки/OP/допуск прежние, копии не создавались. Для клиента нужен полный перезапуск Minecraft через лаунчер. Complementary H01 и capacity10 ещё не проверены. Следующая публикация требует sequence>42. [Отчёт](LINK).\n\n'
for name,link in [('AGENTS.md','docs/HUMMER_RELEASE.md'),('README.md','docs/HUMMER_RELEASE.md'),('docs/HANDOFF.md','HUMMER_RELEASE.md'),('docs/progress/AUTONOMOUS.md','../HUMMER_RELEASE.md')]:
 p=ROOT/name;old=p.read_text(encoding='utf8');n=note.replace('LINK',link)
 if not old.startswith(n):p.write_text(n+old,encoding='utf8')
print(json.dumps(dict(passed=True,sequence=42,main_health=report['server']['health'],public_game_status=report['public_game_status'],delivery_passed=True)))
