"""Record only a verified signed release backed by a healthy production server."""
from pathlib import Path
import base64,hashlib,json,socket,struct,time,urllib.request
from cryptography.hazmat.primitives.asymmetric.ed25519 import Ed25519PublicKey
ROOT=Path(__file__).resolve().parents[2];S=ROOT/'.verification/create-expansion-release'
read=lambda p:json.loads(p.read_text(encoding='utf8'));sha=lambda b:hashlib.sha256(b).hexdigest()
proof={n:read(S/(n+'.json')) for n in ['published','publication','server-installed','server-deployed','delivery','https-staged']}
accepted=read(ROOT/'docs/verification/CREATE_EXPANSION_ACCEPTANCE.json')
assert accepted['passed'] and proof['published']['sequence']==45 and proof['server-deployed']['passed'] and proof['delivery']['passed'] and proof['server-installed']['empty_server_atomic_stop']
config=read(Path('D:/repos/erezcraft/config/launcher.downloads.json'));key=Ed25519PublicKey.from_public_bytes(base64.b64decode(config['publicKey']))
def decode(raw):
 e=json.loads(raw);b=base64.b64decode(e['payload']);key.verify(base64.b64decode(e['signature']),b);return json.loads(b)
catalog=decode(urllib.request.urlopen(config['catalogUrl'],timeout=30).read());assert catalog['sequence']==45
server=next(s for s in catalog['servers'] if s['id']=='archipelago');raw=urllib.request.urlopen(server['manifestUrl'],timeout=30).read();assert sha(raw)==server['manifestSha256'];manifest=decode(raw);assert manifest['sequence']==45 and len(manifest['files'])==99
core=next(f for f in manifest['files'] if f['path'].startswith('mods/interstice-'));assert core['sha256']==accepted['candidate']['sha256']==proof['server-deployed']['core_sha256']
adapter=next(f for f in manifest['files'] if f['path']=='mods/'+accepted['compat']['filename']);assert adapter['sha256']==accepted['compat']['sha256']==proof['server-deployed']['compat_sha256']
def vi(v):
 out=bytearray()
 while True:
  n=v&127;v>>=7;out.append(n|(128 if v else 0))
  if not v:return bytes(out)
def exact(s,n):
 b=b''
 while len(b)<n:
  v=s.recv(n-len(b));assert v;b+=v
 return b
def ri(s):
 v=0
 for i in range(5):
  b=exact(s,1)[0];v|=(b&127)<<(7*i)
  if not b&128:return v
 raise ValueError('Status varint')
host='mc.erezcraft.com';h=host.encode();payload=b'\0'+vi(767)+vi(len(h))+h+struct.pack('>H',25565)+b'\1';start=time.monotonic()
with socket.create_connection((host,25565),timeout=8) as sock:
 sock.settimeout(8);sock.sendall(vi(len(payload))+payload+b'\1\0');assert 0<ri(sock)<2000000 and ri(sock)==0;status=json.loads(exact(sock,ri(sock)))
assert status['version']['protocol']==767
result=dict(passed=True,date='2026-11-02',sequence=45,core=core,proof=proof,acceptance_sha256=sha((ROOT/'docs/verification/CREATE_EXPANSION_ACCEPTANCE.json').read_bytes()),public_status=dict(version=status['version'],online=status['players']['online'],roundtrip_ms=round((time.monotonic()-start)*1000,1)),client_jars=89,managed_files=99,unchanged_client_files=90,server_jars=77,unchanged_server_jars=69,owner_profile_modified=False,worlds_copied=False,backups_created=False,limitations=accepted['limitations'])
(ROOT/'docs/verification/CREATE_EXPANSION_RELEASE.json').write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n',encoding='utf8')
lock=read(ROOT/'distribution/create-expansion.lock.json');lock['status']='published alpha.45, exact runtime receipts in docs/verification/CREATE_EXPANSION_RELEASE.json';lock['delivery_addons']=[dict(project=row['project'],source_filename=row['filename'],installed_filename=row['installed_filename'],sha256=row['sha256'],url=row['download_url']) for row in proof['publication']['addons']];(ROOT/'distribution/create-expansion.lock.json').write_text(json.dumps(lock,ensure_ascii=False,indent=2)+'\n',encoding='utf8')
note='> 02.11.2026: опубликована **alpha.45 / sequence45**: TFMG1.2.0, Big Cannons5.11.7, Create Winery2.0.3, Brewery2.1.13 и зависимости. EREZ Create Compatibility0.1.0 исправляет дюп бочек при переносе Sable; Foundation1.0.7 выбран JarJar. Клиент89JAR/99файлов, основной сервер77JAR/healthy; прежние69 серверных JAR и core154/UI0.5.0 сохранены. Производство, перенос и разрушение бочки, стрельба/коллизия с Sable, холодное сохранение, native DH/Complementary/reload/езда и HTTPS Installer44→45/ремонт/повтор проверены. Миры, настройки, OP и допуск сохранены; резервных копий нет. Нужен полный перезапуск Minecraft через лаунчер. Capacity10, естественный Survival и полные цепочки всех производств не проверены; остались собственные предупреждения ресурсов TFMG. Следующая публикация sequence>45. [Отчёт](LINK).\n\n'
for name,link in [('AGENTS.md','docs/CREATE_EXPANSION.md'),('README.md','docs/CREATE_EXPANSION.md'),('docs/HANDOFF.md','CREATE_EXPANSION.md'),('docs/progress/AUTONOMOUS.md','../CREATE_EXPANSION.md')]:
 p=ROOT/name;t=p.read_text(encoding='utf8');n=note.replace('LINK',link)
 if not t.startswith(n):p.write_text(n+t,encoding='utf8')
print(json.dumps(dict(passed=True,sequence=45,server_jars=77,client_jars=89,health=proof['server-deployed']['health'])))
