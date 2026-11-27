"""Final delta over measured 153: clarify the verified basin output topology."""
from pathlib import Path
import hashlib,io,json,zipfile
ROOT=Path(__file__).resolve().parents[2];STAGE=ROOT/'.verification/renderbench-r1'
sha=lambda b:hashlib.sha256(b).hexdigest()
base=json.loads((STAGE/'shader-candidate.json').read_text())
assert sha(Path(base['jar']).read_bytes())==base['sha256']
with zipfile.ZipFile(base['jar']) as z:old={n:z.read(n) for n in z.namelist()}
new=dict(old);version='0.7.0-preview.154-industrial-performance'
for lang in ['ru_ru','en_us']:
 n=f'assets/interstice/lang/{lang}.json';value=json.loads((ROOT/'src/main/resources'/n).read_text(encoding='utf-8'));previous=json.loads(old[n]);changed={k for k in value if value[k]!=previous.get(k)}
 assert changed=={'journal.interstice.industrial_safety'},changed
 new[n]=(json.dumps(value,ensure_ascii=False,indent=2)+'\n').encode()
for n in ['META-INF/neoforge.mods.toml','META-INF/MANIFEST.MF']:new[n]=old[n].replace(base['version'].encode(),version.encode())
changed=[n for n in old if new[n]!=old[n]]
assert set(changed)=={'META-INF/neoforge.mods.toml','assets/interstice/lang/ru_ru.json','assets/interstice/lang/en_us.json'}
buf=io.BytesIO()
with zipfile.ZipFile(buf,'w',zipfile.ZIP_DEFLATED) as z:
 for n,b in sorted(new.items()):i=zipfile.ZipInfo(n,(2026,11,2,0,0,0));i.compress_type=zipfile.ZIP_DEFLATED;z.writestr(i,b)
digest=sha(buf.getvalue());jar=STAGE/f'interstice-{version}-{digest[:10]}.jar';jar.write_bytes(buf.getvalue())
info=dict(version=version,jar=str(jar),sha256=digest,base_sha256=base['sha256'],changed_existing=changed,preserved=sum(new[n]==v for n,v in old.items()),all_classes_models_textures_recipes_preserved=True,production_changed=False)
(STAGE/'final-candidate.json').write_text(json.dumps(info,indent=2)+'\n');print(json.dumps(info))
