"""Build a local, reviewable Discord text package. Never connects to Discord."""
import copy
import hashlib
import json
import re
import zipfile
from collections import Counter
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / 'docs/announcement'
PROFILE = ROOT / '.verification/social-native-r3'
MODS = ROOT / '.verification/social-economy-r1/client/mods'
COLOR = 0x9DBFCB
PREFIX = 'erez:guide:v1:'

def read_json(path):
    return json.loads(path.read_text(encoding='utf-8-sig'))

def write_json(name, data):
    (OUT/name).write_text(json.dumps(data, ensure_ascii=False, indent=2)+'\n', encoding='utf-8')

def u16(text):
    return len(text.encode('utf-16-le'))//2

def key_text(raw):
    tokens = raw.split(':')
    key = tokens[0]
    specials = {'key.keyboard.unknown':'Не назначено', 'key.mouse.left':'ЛКМ',
        'key.mouse.right':'ПКМ', 'key.mouse.middle':'СКМ',
        'key.keyboard.left.shift':'Левый Shift', 'key.keyboard.right.shift':'Правый Shift',
        'key.keyboard.left.control':'Левый Ctrl', 'key.keyboard.right.control':'Правый Ctrl',
        'key.keyboard.left.alt':'Левый Alt', 'key.keyboard.right.alt':'Правый Alt',
        'key.keyboard.space':'Пробел', 'key.keyboard.right.bracket':']',
        'key.keyboard.backslash':'\\', 'key.keyboard.slash':'/',
        'key.keyboard.apostrophe':"'", 'key.keyboard.grave.accent':'`'}
    shown = specials.get(key, key.removeprefix('key.keyboard.').replace('keypad.', 'Num ').replace('.', ' ').upper())
    mods = {'CONTROL':'Ctrl', 'SHIFT':'Shift', 'ALT':'Alt', 'NONE':''}
    return ' + '.join([mods.get(t,t) for t in tokens[1:] if mods.get(t,t)]+[shown])

def load_languages():
    en, ru, sources = {}, {}, {}
    packs = list(sorted(MODS.glob('*.jar')))
    packs += list(sorted((ROOT/'.verification/social-economy-r1/client/resourcepacks').glob('*.zip')))
    # Asset translations are labels only. Never export account or gameplay state.
    for jar in packs:
        with zipfile.ZipFile(jar) as z:
            for name in z.namelist():
                if not re.fullmatch(r'assets/[^/]+/lang/(en_us|ru_ru)\.json', name):
                    continue
                try:
                    data = json.loads(z.read(name).decode('utf-8-sig'))
                except (UnicodeError, ValueError):
                    continue
                if not isinstance(data, dict):
                    continue
                lang = ru if name.endswith('ru_ru.json') else en
                for k,v in data.items():
                    if isinstance(v,str):
                        lang[k]=v
                        sources[k]=name.split('/')[1]
    vanilla = {'key.attack':'Атаковать / разрушить', 'key.use':'Использовать предмет / поставить блок',
        'key.forward':'Движение вперёд', 'key.left':'Движение влево', 'key.back':'Движение назад',
        'key.right':'Движение вправо', 'key.jump':'Прыжок', 'key.sneak':'Красться / выйти с места',
        'key.sprint':'Спринт', 'key.drop':'Выбросить предмет', 'key.inventory':'Инвентарь',
        'key.chat':'Чат', 'key.playerlist':'Список игроков', 'key.pickItem':'Выбрать блок',
        'key.command':'Ввести команду', 'key.socialInteractions':'Социальные взаимодействия',
        'key.screenshot':'Скриншот', 'key.togglePerspective':'Переключить вид',
        'key.smoothCamera':'Плавная камера', 'key.fullscreen':'Полный экран',
        'key.spectatorOutlines':'Контуры в наблюдении', 'key.swapOffhand':'Другая рука',
        'key.saveToolbarActivator':'Сохранение панели Creative', 'key.loadToolbarActivator':'Загрузка панели Creative',
        'key.advancements':'Достижения'}
    vanilla.update({f'key.hotbar.{n}':f'Слот панели {n}' for n in range(1,10)})
    ru.update(vanilla)
    return en, ru, sources

def controls():
    en,ru,owners = load_languages()
    rows=[]
    for line in (PROFILE/'options.txt').read_text(encoding='utf-8-sig').splitlines():
        if not line.startswith('key_'):
            continue
        key,raw=line[4:].split(':',1)
        rows.append({'id':key, 'name':ru.get(key,en.get(key,key)),
            'category':owners.get(key,'Minecraft' if key in ru else 'Прочее'),
            'binding':raw,'display':key_text(raw),'source':'Контрольный профиль alpha.46, options.txt'})
    assert len({r['id'] for r in rows})==len(rows)
    # These registered defaults were verified in the actual distributed JAR bytecode.
    # They were missing from the saved options snapshot, so never call them saved bindings.
    extra=[('key.couplesmod.open_gui','Couples Mod: экран отношений','couplesmod','key.keyboard.g'),
        ('key.emotecraft.fastchoose','Emotecraft: колесо эмоций','emotecraft','key.keyboard.b'),
        ('key.emotecraft.stop','Emotecraft: остановить эмоцию','emotecraft','key.keyboard.unknown')]
    for key,name,category,raw in extra:
        if not any(r['id']==key for r in rows):
            rows.append({'id':key,'name':name,'category':category,'binding':raw,'display':key_text(raw),
                'source':'Заводское назначение из байткода JAR; проверить личный профиль'})
    counts=Counter(r['binding'] for r in rows if r['binding']!='key.keyboard.unknown')
    for r in rows:
        r['shared_binding']=counts[r['binding']]>1 if r['binding']!='key.keyboard.unknown' else False
    return rows

def chunks(lines, limit=2450):
    result=[]
    part=[]
    for line in lines:
        if part and u16('\n'.join(part+[line]))>limit:
            result.append('\n'.join(part))
            part=[]
        assert u16(line)<=limit
        part.append(line)
    if part:
        result.append('\n'.join(part))
    return result

def btn(label,section,page=0,style=2,**kwargs):
    return {'type':2,'style':style,'label':label,'custom_id':f'{PREFIX}{section}:{page}',**kwargs}

def row(*children):
    return {'type':1,'components':list(children)}

def link(label,url):
    return {'type':2,'style':5,'label':label,'url':url}

def validate_message(payload, ids):
    assert 'flags' not in payload or not payload['flags'] & 32768, 'Legacy embeds must not use Components V2'
    assert u16(payload.get('content',''))<=2000
    embeds=payload.get('embeds',[])
    assert len(embeds)<=10
    total=0
    for e in embeds:
        assert u16(e.get('title',''))<=256
        assert u16(e.get('description',''))<=4096
        assert len(e.get('fields',[]))<=25
        total+=u16(e.get('title',''))+u16(e.get('description',''))
        for f in e.get('fields',[]):
            assert u16(f['name'])<=256 and u16(f['value'])<=1024
            total+=u16(f['name'])+u16(f['value'])
        total+=u16(e.get('footer',{}).get('text',''))+u16(e.get('author',{}).get('name',''))
    assert total<=6000
    assert len(payload.get('components',[]))<=5
    for r in payload.get('components',[]):
        assert r['type']==1
        children=r['components']
        if children[0]['type']==3:
            assert len(children)==1
            select=children[0]
            assert 1<=len(select['options'])<=25
            assert u16(select['custom_id'])<=100
            for option in select['options']:
                assert u16(option['label'])<=100 and u16(option['value'])<=100
                assert option['value'] in ids
        else:
            assert 1<=len(children)<=5
            for b in children:
                assert b['type']==2 and u16(b['label'])<=80
                if b['style']==5:
                    assert b['url'].startswith('https://') and 'custom_id' not in b
                else:
                    assert b['custom_id'] in ids and u16(b['custom_id'])<=100
    return total

def build():
    data=read_json(OUT/'content.ru.json')
    sections=copy.deepcopy(data['sections'])
    keys=controls()
    mods=sorted(p.name for p in MODS.glob('*.jar'))
    assert len(mods)==95, 'Reconcile actual released inventory before regenerating'
    key_section=next(s for s in sections if s['id']=='keys')
    lines=[]
    for category in dict.fromkeys(r['category'] for r in keys):
        lines.append(f'\n**{category}**')
        for k in (r for r in keys if r['category']==category):
            label=re.sub(r'§.', '', k['name']).replace('\n',' ')
            default_note=' [назначение мода]' if 'байткода' in k['source'] else ''
            # Literal backticks cannot surround the grave-accent key.
            shown=k['display'].replace('`','обратный апостроф')
            lines.append(f'• **{label}** — {shown}{default_note}')
    for index,body in enumerate(chunks(lines)):
        key_section['pages'].append({'title':f'Полный реестр клавиш · {index+1}',
            'body':'Снимок назначений контрольного профиля; «назначение мода» проверено отдельно. Личные значения могут отличаться.\n'+body})
    mod_section=next(s for s in sections if s['id']=='mods')
    for i,body in enumerate(chunks([f'{n+1:02}. {m}' for n,m in enumerate(mods)],1900)):
        mod_section['pages'].append({'title':f'Все 95 клиентских JAR · {i+1}', 'body':body})
    select={'type':3,'custom_id':PREFIX+'select','placeholder':'Другой раздел справочника',
        'options':[{'label':s['label'],'value':f'{PREFIX}{s["id"]}:0','emoji':{'name':s['emoji']}} for s in sections]}
    ids={f'{PREFIX}{s["id"]}:{i}' for s in sections for i in range(len(s['pages']))}|{PREFIX+'home:0'}
    main={'embeds':[{'title':data['main']['title'],'description':data['main']['description'],
        'color':COLOR,'footer':{'text':data['main']['footer']}}], 'allowed_mentions':{'parse':[]},
        'components':[
            row(link('Скачать лаунчер','https://launcher.erezcraft.com/'),btn('Как зайти','start',style=1),btn('Управление','keys',style=1)),
            row(btn('Междуморье','world'),btn('Производство','industry'),btn('Магия и быт','magic')),
            row(btn('Транспорт','vehicles'),btn('Экономика · ₪','economy'),btn('Семьи и территория','family')),
            row(btn('Голос и радио','voice'),btn('Персонаж и фото','avatar'),btn('Discord и Bublik','discord')),
            row(btn('Состав сборки','mods'),btn('Помощь и настройки','help'),link('Статус сервера','https://discord.com/channels/1389991640151621643/1530284121622843472'))]}
    pages={}
    text_parts=['EREZCRAFT — ГОТОВЫЕ ТЕКСТЫ ДЛЯ DISCORD','Основа: alpha.46. Автор: EREZ Dev.',
        'СЛУЖЕБНО: ниже текст карточек; номера разделов и маршруты не вставлять в description.\n',
        'ОСНОВНОЙ ЭМБЕД',data['main']['title'],data['main']['description'],data['main']['footer']]
    for s in sections:
        text_parts.append('\n'+'='*60+'\nКНОПКА: '+s['label'])
        for i,page in enumerate(s['pages']):
            route=f'{PREFIX}{s["id"]}:{i}'
            nav=row(btn('← Назад',s['id'],max(0,i-1),disabled=i==0),
                btn('Разделы','home'),btn('Далее →',s['id'],min(len(s['pages'])-1,i+1),disabled=i==len(s['pages'])-1))
            payload={'embeds':[{'title':page['title'],'description':page['body'],'color':COLOR,
                'footer':{'text':f'EREZ Dev · alpha.46 · {s["label"]} · {i+1}/{len(s["pages"])}'}}],
                'components':[nav,row(select)],'allowed_mentions':{'parse':[]}}
            pages[route]=payload
            text_parts += [f'\n[{i+1}/{len(s["pages"])}] {page["title"]}',page['body']]
    pages[PREFIX+'home:0']={'embeds':[{'title':'Справочник EREZCRAFT',
        'description':'Выбери раздел в списке ниже. Ответы видны только тебе; листай страницы кнопками.\n\n'+
            '\n'.join(s['emoji']+' '+s['label'] for s in sections), 'color':COLOR,'footer':{'text':'EREZ Dev · alpha.46'}}],
        'components':[row(select)],'allowed_mentions':{'parse':[]}}
    counts=[validate_message(main,ids)]+[validate_message(p,ids) for p in pages.values()]
    for p in [main,*pages.values()]:
        serialized=json.dumps(p,ensure_ascii=False)
        assert not re.search(r'100\.75\.|192\.168\.|/opt/|RCON_PASSWORD|AUTH_TOKEN|DISCORD_TOKEN|erezsocial_bridge',serialized)
        assert '/openpac' not in serialized
        assert all(serialized.count(x)%2==0 for x in ['```'])
    payloads={'schema':1,'release':data['release'],'format':'Discord legacy embeds + components',
        'announcement':main,'pages':pages,
        'dispatch':{'button_prefix':PREFIX,'section_select_id':PREFIX+'select',
            'first_response':'reply with this page and flags=64 (ephemeral)',
            'navigation':'update the same private message; select value is the page route',
            'publication':'Content only. No bot handler or public message has been deployed.'}}
    write_json('discord-payloads.json',payloads)
    write_json('keybindings.json',{'scope':'Saved KeyMapping entries plus separately verified Couples/Emotecraft defaults. Not every internal widget or private input configuration.',
        'profile':'Isolated alpha.46 verification profile; inherited preferences, not factory defaults.', 'bindings':keys})
    (OUT/'01-main-embed.txt').write_text(data['main']['title']+'\n\n'+data['main']['description']+'\n\n'+data['main']['footer']+'\n',encoding='utf-8')
    (OUT/'02-all-messages.txt').write_text('\n\n'.join(text_parts)+'\n',encoding='utf-8')
    (OUT/'03-all-keybindings.txt').write_text('КЛАВИШИ ALPHA.46\nСнимок контрольного профиля; это не единые заводские настройки.\n'+
        'Дополнительные назначения Couples / Emotecraft проверены в JAR и помечены отдельно.\n'+
        'Интерфейсы и собственные конфигурации модов описаны также в разделе «Управление».\n\n'+
        '\n'.join(f'{k["category"]} | {k["name"]} | {k["display"]} | {k["id"]} | {k["source"]}' for k in keys)+'\n',encoding='utf-8')
    (OUT/'04-modlist.txt').write_text('ALPHA.46 — 95 КЛИЕНТСКИХ JAR, ВКЛЮЧАЯ БИБЛИОТЕКИ\n\n'+'\n'.join(mods)+'\n',encoding='utf-8')
    receipt={'validated':True,'release':data['release'],'sections':len(sections),
        'detail_pages':sum(len(s['pages']) for s in sections),'root_buttons':15,
        'registered_options_entries':sum('options.txt' in k['source'] for k in keys),
        'extra_jar_defaults':sum('байткода' in k['source'] for k in keys),'client_jars':len(mods),
        'max_embed_total_utf16':max(counts),'all_routes_resolve':True,'discord_limits_valid':True,
        'public_messages_sent':0,'runtime_deployed':False,'minecraft_launched':False,
        'options_source_sha256':hashlib.sha256((PROFILE/'options.txt').read_bytes()).hexdigest(),
        'content_sha256':hashlib.sha256((OUT/'content.ru.json').read_bytes()).hexdigest(),
        'limitations':['Content and payload validation; no live Discord interaction test or new gameplay test.',
            'Main server availability must be verified separately before announcing an immediate opening.',
            'All-key list covers the saved KeyMapping snapshot plus named defaults, not every custom input subsystem.']}
    write_json('validation.json',receipt)
    members=['content.ru.json','discord-payloads.json','keybindings.json','01-main-embed.txt',
        '02-all-messages.txt','03-all-keybindings.txt','04-modlist.txt','05-operator-notes.txt','validation.json']
    with zipfile.ZipFile(OUT/'erezcraft-announcement-alpha46.zip','w',compression=zipfile.ZIP_DEFLATED) as z:
        for name in members:
            z.write(OUT/name,name)
    with zipfile.ZipFile(OUT/'erezcraft-announcement-alpha46.zip') as z:
        assert z.testzip() is None and set(z.namelist())==set(members)
    print(json.dumps(receipt))

if __name__=='__main__':
    build()
