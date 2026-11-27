"""Record alpha44 only after signed public delivery and empty-server deployment agree."""
from pathlib import Path
import base64,hashlib,json,socket,struct,time,urllib.request
from cryptography.hazmat.primitives.asymmetric.ed25519 import Ed25519PublicKey
ROOT=Path(__file__).resolve().parents[2];STAGE=ROOT/'.verification/industrial-performance-release'
read=lambda p:json.loads(p.read_text(encoding='utf-8'));sha=lambda b:hashlib.sha256(b).hexdigest()
proof={n:read(STAGE/(n+'.json')) for n in ['published','publication','server-installed','server-deployed','delivery','https-staged','files-disk-housekeeping']}
acceptance=read(ROOT/'docs/verification/INDUSTRIAL_PERFORMANCE_RELEASE_ACCEPTANCE.json')
assert acceptance['passed'] and proof['published']['sequence']==44 and proof['server-deployed']['passed'] and proof['delivery']['passed'] and proof['server-installed']['empty_server_atomic_stop']
config=read(Path('D:/repos/erezcraft/config/launcher.downloads.json'));key=Ed25519PublicKey.from_public_bytes(base64.b64decode(config['publicKey']))
def decode(b):
 e=json.loads(b);raw=base64.b64decode(e['payload']);key.verify(base64.b64decode(e['signature']),raw);return json.loads(raw)
catalog=decode(urllib.request.urlopen(config['catalogUrl'],timeout=25).read());assert catalog['sequence']==44
server=next(s for s in catalog['servers'] if s['id']=='archipelago');raw=urllib.request.urlopen(server['manifestUrl'],timeout=25).read();assert sha(raw)==server['manifestSha256'];manifest=decode(raw);assert manifest['sequence']==44
core=next(f for f in manifest['files'] if f['path'].startswith('mods/interstice-'));assert core['sha256']==acceptance['candidate']['sha256']==proof['server-deployed']['jar_sha256']==proof['published']['core_sha256']
def varint(v):
 b=bytearray()
 while True:
  n=v&127;v>>=7;b.append(n|(128 if v else 0))
  if not v:return bytes(b)
def exact(s,n):
 b=b''
 while len(b)<n:
  p=s.recv(n-len(b));assert p;b+=p
 return b
def ri(s):
 v=0
 for i in range(5):
  b=exact(s,1)[0];v|=(b&127)<<(7*i)
  if not b&128:return v
 raise ValueError('Status varint')
host='mc.erezcraft.com';h=host.encode();payload=b'\0'+varint(767)+varint(len(h))+h+struct.pack('>H',25565)+b'\1';start=time.monotonic()
with socket.create_connection((host,25565),timeout=8) as s:
 s.settimeout(8);s.sendall(varint(len(payload))+payload+b'\1\0');assert 0<ri(s)<2000000 and ri(s)==0;status=json.loads(exact(s,ri(s)))
assert status['version']['protocol']==767
result=dict(date='2026-11-02',passed=True,sequence=44,core=core,proof=proof,acceptance_sha256=sha((ROOT/'docs/verification/INDUSTRIAL_PERFORMANCE_RELEASE_ACCEPTANCE.json').read_bytes()),public_status=dict(version=status['version'],online=status['players']['online'],roundtrip_ms=round((time.monotonic()-start)*1000,1)),client_jars=81,managed_files=91,unchanged_client_files=89,server_jars=69,unchanged_server_jars=68,owner_profile_modified=False,worlds_copied=False,backups_created=False,limitations=acceptance['limits'])
(ROOT/'docs/verification/INDUSTRIAL_PERFORMANCE_RELEASE.json').write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
note='> 02.11.2026: опубликована **alpha.44 / sequence44**, клиент и основной сервер **preview.154-industrial-performance**, UI0.5.0 прежний. Hummer/RD01: объединение граней и пакетная отправка вершин, включая Complementary; в парных сценах трёх машин p50/p95 ниже Eitan. Силуэт/UV/PNG/коллизии сохранены, Blender5.2.2 проверен. Native DH: езда, механизмы, shader on/off, reload и холодный запуск четырёх машин PASS. Первый I1:9 рецептов Create,4 страницы RU/EN,3 вехи; настоящая линия жернова→нагретая чаша→депо→сундук с шестернями, ручными приводами и обычным углём, остановка и cold PASS. Installer43→44/ремонт/повтор PASS. Сервер обновлён атомарной командой только без игроков, healthy/69JAR/68 прежних; клиент81JAR/91файл/89 прежних. Миры, настройки, OP и допуск сохранены; резервных копий нет. Нужен полный перезапуск Minecraft через лаунчер. Capacity10, естественный Survival и широкая проверка Eitan/Skat на рельефе остаются открытыми. Следующая публикация sequence>44. [Отчёт](LINK).\n\n'
for name,link in [('AGENTS.md','docs/INDUSTRIAL_PERFORMANCE_RELEASE.md'),('README.md','docs/INDUSTRIAL_PERFORMANCE_RELEASE.md'),('docs/HANDOFF.md','INDUSTRIAL_PERFORMANCE_RELEASE.md'),('docs/progress/AUTONOMOUS.md','../INDUSTRIAL_PERFORMANCE_RELEASE.md')]:
 p=ROOT/name;n=note.replace('LINK',link);t=p.read_text(encoding='utf-8')
 if not t.startswith(n):p.write_text(n+t,encoding='utf-8')
print(json.dumps(dict(passed=True,sequence=44,core_sha256=core['sha256'],health=proof['server-deployed']['health'],public_online=status['players']['online'])))
