from pathlib import Path
import json
root=Path(__file__).resolve().parents[1]/'src/main/resources/assets/interstice/lang'
ru=dict(workbench='Бортовой верстак',grindstone='Ремонтное точило',stonecutter='Бортовой камнерез',cargo_port='Загрузочный люк',cabin_doors='Двери рубки',fuel_intake='Уголь · оба двигателя',hold_hatch='Люк в трюм',cargo_crate='Грузовой ящик',access_unavailable='Хранилище пока недоступно',opening_occupied='Проём занят — закрыть нельзя',crate_number='Ящик %s',loading_hint='Выберите ящик в этом отсеке',stairs_hint='Спуск в трюм — через кормовой люк',action='ПКМ — %s',open_action='ПКМ — открыть: %s',close_action='ПКМ — закрыть: %s',sign_cargo_port='ЗАГРУЗКА',sign_cabin_doors='ДВЕРИ',sign_fuel_intake='УГОЛЬ',sign_hold_hatch='ТРЮМ',sign_cargo_crate='ГРУЗ')
en=dict(workbench='Ship workbench',grindstone='Repair grindstone',stonecutter='Ship stonecutter',cargo_port='Cargo loading hatch',cabin_doors='Cabin doors',fuel_intake='Coal · both engines',hold_hatch='Hold access hatch',cargo_crate='Cargo crate',access_unavailable='Storage is not available yet',opening_occupied='Opening occupied — cannot close',crate_number='Crate %s',loading_hint='Choose a crate in this bay',stairs_hint='Use the aft hatch to enter the hold',action='Use — %s',open_action='Use — open: %s',close_action='Use — close: %s',sign_cargo_port='LOAD',sign_cabin_doors='DOORS',sign_fuel_intake='COAL',sign_hold_hatch='HOLD',sign_cargo_crate='CARGO')
for lang,strings in [('ru_ru',ru),('en_us',en)]:
    path=root/(lang+'.json');data=json.loads(path.read_text(encoding='utf-8'))
    data.update({'interstice.skat.'+k:v for k,v in strings.items()})
    data['container.interstice.skat_fuel_bunker']='Уголь · оба двигателя' if lang=='ru_ru' else 'Coal · both engines'
    path.write_text(json.dumps(data,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
