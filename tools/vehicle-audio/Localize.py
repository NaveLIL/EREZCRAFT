from pathlib import Path
import json
root=Path(__file__).resolve().parents[2]
ru={'front_seat_required':'Нужно переднее место экипажа','radio':'Радио','radio_volume':'Громкость радио: %s%%','radio_off':'Радио выключено','radio_engine_off':'Для радио включите двигатель','radio_connecting':'Подключение к станции…','radio_playing':'Прямой эфир','radio_reconnecting':'Нет связи · повторное подключение','radio_disabled':'Интернет-радио отключено в настройках','blocked':'Есть препятствие','opening':'Открывается','closing':'Закрывается'}
en={'front_seat_required':'Use a front crew seat','radio':'Radio','radio_volume':'Radio volume: %s%%','radio_off':'Radio off','radio_engine_off':'Start the engine to use the radio','radio_connecting':'Connecting to station…','radio_playing':'Live broadcast','radio_reconnecting':'Connection lost · reconnecting','radio_disabled':'Internet radio disabled in settings','blocked':'Obstructed','opening':'Opening','closing':'Closing'}
for lang,words in [('ru_ru',ru),('en_us',en)]:
 p=root/f'src/clientUi/resources/assets/erezcraft_ui/lang/{lang}.json';d=json.loads(p.read_text('utf8'));d.update({'vehicle.erezcraft_ui.'+k:v for k,v in words.items()})
 names={'engine':'Двигатель Эйтана','tyres':'Шины по грунту','hydraulic':'Гидравлика аппарели','hinge':'Поворот металлического люка','latch':'Защёлка люка','radio':'Бортовое радио'} if lang=='ru_ru' else {'engine':'Eitan engine','tyres':'Tyres rolling','hydraulic':'Ramp hydraulics','hinge':'Metal hatch moving','latch':'Hatch latch','radio':'Vehicle radio'}
 d.update({'subtitles.erezcraft_ui.vehicle_'+k:v for k,v in names.items()})
 config={'vehicleSounds':'Звуки техники','vehicleSoundVolume':'Громкость техники','vehicleRadio':'Разрешить интернет-радио техники','radioVolume':'Громкость бортового радио'} if lang=='ru_ru' else {'vehicleSounds':'Vehicle sounds','vehicleSoundVolume':'Vehicle sound volume','vehicleRadio':'Allow vehicle internet radio','radioVolume':'Vehicle radio volume'}
 d.update({'config.erezcraft_ui.'+k:v for k,v in config.items()});p.write_text(json.dumps(d,ensure_ascii=False,indent=2)+'\n',encoding='utf8')
