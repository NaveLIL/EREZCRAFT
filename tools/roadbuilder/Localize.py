"""Merge only RD01 keys/events into the current resources."""
from pathlib import Path
import json
ROOT=Path(__file__).resolve().parents[2];AS=ROOT/'src/main/resources/assets/interstice'
ru={
 'block.interstice.rd01_part':'Дорожный укладчик RD-01','block.interstice.rd01_controller':'RD-01 · управление','block.interstice.rd01_wheel_mount':'RD-01 · подвеска',
 'block.interstice.asphalt_road':'Асфальтовое полотно','block.interstice.road_foundation':'Уплотнённое основание','block.interstice.bridge_road_deck':'Несущий настил','block.interstice.road_bridge_support':'Мостовая опора','block.interstice.road_fill':'Уплотнённая насыпь',
 'item.interstice.rd01_blueprint':'Чертёж EREZ RD-01','item.interstice.rd01_tire':'Шина RD-01','item.interstice.road_mix':'Дорожная смесь','item.interstice.road_bridge_module':'Мостовой элемент','key.interstice.rd01_panel':'Панель RD-01',
}
strings={
 'inventory':'RD-01 · запасы','creative_blueprint':'Пока чертёж доступен только в творческом режиме.','created':'EREZ RD-01 готов. ПКМ по ступеням — за руль; V — панель.','create_failed':'Не удалось собрать RD-01. Площадка не изменена либо сборка отменена.',
 'site_required':'Нужна свободная загруженная площадка примерно 7 × 13 блоков. /erezvehicle admin spawn rd01 <x> <y> <z>',
 'overlap':'Здесь уже находится другая машина.','occupied':'Освободи площадку от игроков, мобов и предметов.','safe_exit':'Для водителя нет безопасного места рядом.',
 'tab.work':'Работа','tab.route':'Трасса','tab.stock':'Запасы','tab.road':'Дорога','tab.machine':'Машина',
 'survey':'Проверить','start':'Пуск','pause':'Пауза','auto_toggle':'Ручное ведение / автопилот','auto_on':'Автопилот по обследованному участку','auto_off':'Водитель ведёт · автоматическая укладка',
 'engine':'Двигатель','parking':'Ручник','lights':'Освещение','door':'Дверь кабины','tools':'Поднять инструменты','service':'Сервисный люк','access':'Доступ','exit':'Покинуть место',
 'stock.fill':'Насыпь','stock.base':'Щебень','stock.surface':'Смесь','stock.bridge':'Мост','stock.fuel':'Топливо','stock.output':'Грунт/выход',
 'grade.down8':'Спуск 1:8','grade.down16':'Спуск 1:16','grade.flat':'Ровно','grade.up16':'Подъём 1:16','grade.up8':'Подъём 1:8',
 'progress':'Уложено %s / %s м · основание %s м','stock_short':'Щебень %s · смесь %s · мост %s',
 'route_summary':'Полотно %s м · подготовка и выезд %s м','estimate':'Основа ≈%s · смесь ≈%s · мост ≈%s',
 'straight_route':'Покрытие 5 м + обочины по 1 м; материалы учтены в плане.',
 'road_width':'Покрытие 5 м · две обочины по 1 м','road_profile':'Пологие уклоны и переходы для длинного кузова',
 'road_layers':'Основание → смесь → уплотнение катком','road_static':'Готовое полотно не требует постоянного тика.',
 'machine_state':'Двигатель %s · режим %s · топливо %s с','controls':'WASD · пробел: тормоз / отмена автоматики · Esc: закрыть',
}
status={
 'idle':'Готов к переезду','surveying':'Обследование трассы…','ready':'Участок проверен · можно начинать','working':'Укладка дорожного полотна','preparing':'Подготовка пути перед колёсами','complete':'Дорога готова · машина остановлена',
 'operator_paused':'Пауза оператора','parked':'Стояночный тормоз','engine_off':'Двигатель выключен','fuel_empty':'Закончилось топливо',
 'project_changed':'Проект изменён · проверь участок','no_project':'Сначала создай и проверь проект','driver_missing':'Нет водителя или потеряна связь',
 'reload_paused':'Загрузка завершена · продолжение только по команде','journal_invalid':'Ошибка сохранённой операции · работа заблокирована',
 'align_heading':'Для участка выровняй машину по северу/югу/востоку/западу','start_on_land':'Начинать нужно на твёрдом основании',
 'unloaded':'Впереди незагруженный участок · ожидание','protected_block':'Территория или блок защищены','foundation_too_deep':'Нет досягаемой опоры: нужен другой проект перехода',
 'different_road':'Впереди дорога с другим профилем','obstacle':'В рабочей полосе препятствие','slope':'Превышен допустимый уклон','under_fluid':'Полотно оказалось ниже жидкости',
 'cut_too_high':'Выемка слишком высокая · измени маршрут','foundation_changed':'Основание изменилось после проверки','occupied':'В рабочей зоне игрок или моб',
 'left_route':'Машина вышла из рабочего коридора','output_full':'Заполнен отсек собранного грунта','bridge_stop':'Остановка для установки мостовой секции','bridge_install':'Монтаж опор и настила',
 'material_0':'Недостаточно материала для насыпи','material_1':'Закончился щебень','material_2':'Закончилась дорожная смесь','material_3':'Не хватает мостовых элементов','materials':'Недостаточно материалов',
 'world_changed':'Мир изменился во время операции · проверь участок','placement_rejected':'Установка блока отклонена','finish_reservation':'Сначала заверши зарезервированную операцию',
}
strings['cancel_project']='Отменить проект'
status['cancelled']='Проект отменён · готовая дорога сохранена'
status['cancel_inventory_full']='Для возврата материалов освободи отсеки и выход'
status['stop_vehicle']='Сначала останови машину'
status['fluid_clearance']='Подними покрытие выше жидкости и гребня волн'
status['tree_too_large']='Дерево слишком большое или связано с соседними — нужна ручная расчистка'
status['tree_not_natural']='Древесина без признаков дерева — требуется ручная проверка'
status['vehicle_obstacle']='В рабочей зоне другая машина'
strings.update(chain_on='Продолжать трассу: да',chain_off='Продолжать трассу: нет',chain_progress='Всего %s м · участок %s/%s м')
ru.update({'interstice.rd01.'+k:v for k,v in strings.items()});ru.update({'interstice.rd01.status.'+k:v for k,v in status.items()})
en={'item.interstice.rd01_blueprint':'EREZ RD-01 Blueprint','item.interstice.rd01_tire':'RD-01 Tyre','item.interstice.road_mix':'Road Mixture','item.interstice.road_bridge_module':'Bridge Element','block.interstice.asphalt_road':'Asphalt Road','block.interstice.road_foundation':'Compacted Road Base','block.interstice.bridge_road_deck':'Bridge Deck','block.interstice.road_bridge_support':'Bridge Support','block.interstice.road_fill':'Compacted Fill','block.interstice.rd01_part':'EREZ RD-01','block.interstice.rd01_controller':'RD-01 Controller','block.interstice.rd01_wheel_mount':'RD-01 Suspension','key.interstice.rd01_panel':'RD-01 Panel'}
for locale,values in [('ru_ru',ru),('en_us',{**ru,**en})]:
 p=AS/'lang'/f'{locale}.json';d=json.loads(p.read_text(encoding='utf-8'));d.update(values);p.write_text(json.dumps(d,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
p=AS/'sounds.json';d=json.loads(p.read_text(encoding='utf-8'));events=json.loads((ROOT/'art/audio/rd01-v1/sounds.json').read_text(encoding='utf-8'));d.update(events);p.write_text(json.dumps(d,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
p=ROOT/'src/main/resources/data/minecraft/tags/block/mineable/pickaxe.json';p.parent.mkdir(parents=True,exist_ok=True);d=json.loads(p.read_text(encoding='utf-8')) if p.exists() else {'replace':False,'values':[]}
for name in ['asphalt_road','road_foundation','bridge_road_deck','road_bridge_support','road_fill']:
 if 'interstice:'+name not in d['values']:d['values'].append('interstice:'+name)
p.write_text(json.dumps(d,indent=2)+'\n',encoding='utf-8')
print(json.dumps({'language_keys':len(ru),'sound_events':len(events)}))
