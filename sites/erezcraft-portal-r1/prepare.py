"""Prepare review assets and the verified alpha.46 guide; no remote writes."""
from pathlib import Path
from PIL import Image
import json,shutil,zipfile
SITE=Path(__file__).resolve().parent
ROOT=SITE.parents[1]
ASSETS=SITE/'dist/assets'
ASSETS.mkdir(parents=True,exist_ok=True)
source=ROOT/'.verification/social-economy-r1/client/mods/erezcraft-client-ui-0.5.0.jar'
images={
 'eitan.webp':ROOT/'art/sources/erez-studio/31_eitan_apc/preview/eitan_E01_hero.png',
 'hummer.webp':ROOT/'.verification/hummer-native-r8/screenshots/hummer-service.png',
 'skat.webp':ROOT/'art/sources/erez-studio/25_skat/preview/skat_SK03_hero.png',
}
provenance=[]
with zipfile.ZipFile(source) as z:
 for name,member in [('hero.webp','group.png'),('friends.webp','friends.png')]:
  import io
  with Image.open(io.BytesIO(z.read('assets/erezcraft_ui/brand/'+member))) as image:
   image=image.convert('RGB');image.thumbnail((1920,1200));image.save(ASSETS/name,'WEBP',quality=88)
  provenance.append({'file':name,'source':str(source.relative_to(ROOT))+'!assets/erezcraft_ui/brand/'+member,'kind':'Minecraft screenshot'})
for name,p in images.items():
 with Image.open(p) as image:
  image=image.convert('RGB');image.thumbnail((1500,1100));image.save(ASSETS/name,'WEBP',quality=88)
 provenance.append({'file':name,'source':str(p.relative_to(ROOT)),'kind':'Minecraft screenshot' if name=='hummer.webp' else 'Blender render'})
shutil.copyfile(ROOT/'art/branding/v1/erezcraft-emblem.svg',ASSETS/'emblem.svg')
# Remove only the four unused temporary extractions owned by this preparation.
for name in ['friends.png','group.png','logo.png','emblem.png']:
 p=ASSETS/name
 assert p.resolve().parent==ASSETS.resolve()
 p.unlink(missing_ok=True)
content=json.loads((ROOT/'docs/announcement/content.ru.json').read_text(encoding='utf-8'))
payload=json.loads((ROOT/'docs/announcement/discord-payloads.json').read_text(encoding='utf-8'))
sections=[]
for section in content['sections']:
 pages=[]
 for route,message in payload['pages'].items():
  if route.startswith('erez:guide:v1:'+section['id']+':'):
   e=message['embeds'][0];pages.append({'title':e['title'],'body':e['description']})
 sections.append({**section,'pages':pages})
family=next(s for s in sections if s['id']=='family')
family['pages'].append({'title':'Как дать доступ к своему привату','body':'Открой My Player Config → Player Groups. Создай группу и добавь участника через Include Player. Затем в настройках своего участка найди Full Access и выбери созданную группу. Само добавление в группу ещё не выдаёт разрешений.\n\nЕсли поле недоступно или не удаётся выбрать группу, обратись к администрации: разрешения части параметров определяет сервер. Общую защиту от всех игроков отключать не нужно. Семья /family и группы привата пока настраиваются отдельно.'})
(SITE/'dist/guide-data.js').write_text('window.EREZ_GUIDE = '+json.dumps(sections,ensure_ascii=False)+';',encoding='utf-8')
(SITE/'asset-sources.json').write_text(json.dumps(provenance,indent=2)+'\n',encoding='utf-8')
print(json.dumps({'guide_sections':len(sections),'guide_pages':sum(len(s['pages']) for s in sections),'image_bytes':sum(p.stat().st_size for p in ASSETS.iterdir()),'local_review_only':True}))
