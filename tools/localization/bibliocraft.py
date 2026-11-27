"""Generate and validate the Bibliocraft Legacy Russian language file (1.21.1-1.6.5)."""

import argparse
import json
import re
from pathlib import Path
from zipfile import ZipFile


WOOD = {
    "acacia": "акации", "bamboo": "бамбука", "birch": "берёзы", "cherry": "вишни",
    "crimson": "багрового дерева", "dark_oak": "тёмного дуба", "jungle": "тропического дерева",
    "mangrove": "мангрового дерева", "oak": "дуба", "spruce": "ели", "warped": "искажённого дерева",
}

FINISH = {
    "black": "чёрной", "blue": "синей", "brown": "коричневой", "cyan": "бирюзовой",
    "gray": "серой", "green": "зелёной", "light_blue": "голубой", "light_gray": "светло-серой",
    "lime": "лаймовой", "magenta": "пурпурной", "orange": "оранжевой", "pink": "розовой",
    "purple": "фиолетовой", "red": "красной", "white": "белой", "yellow": "жёлтой",
}

FURNITURE = {
    "bookcase": "Книжный шкаф", "fancy_armor_stand": "Стойка для брони", "fancy_clock": "Настольные часы",
    "fancy_crafter": "Стол для крафта", "fancy_sign": "Декоративная табличка",
    "grandfather_clock": "Напольные часы", "label": "Этикетка", "potion_shelf": "Полка для зелий",
    "shelf": "Полка", "table": "Стол", "tool_rack": "Стойка для инструментов",
    "wall_fancy_clock": "Настенные часы", "wall_fancy_sign": "Настенная декоративная табличка",
    "display_case": "Витрина", "wall_display_case": "Настенная витрина", "seat": "Стул",
    "seat_back": "Спинка стула", "fancy_seat_back": "Фигурная спинка стула", "flat_seat_back": "Плоская спинка стула",
    "raised_seat_back": "Приподнятая спинка стула", "small_seat_back": "Короткая спинка стула",
    "tall_seat_back": "Высокая спинка стула",
}

HARDWARE = {
    "clipboard": "Планшет для записей", "cookie_jar": "Банка для печенья", "desk_bell": "Настольный звонок",
    "dinner_plate": "Тарелка", "disc_rack": "Стойка для пластинок", "wall_disc_rack": "Настенная стойка для пластинок",
    "fancy_gold_lamp": "Декоративная золотая лампа", "fancy_gold_lantern": "Декоративный золотой фонарь",
    "fancy_iron_lamp": "Декоративная железная лампа", "fancy_iron_lantern": "Декоративный железный фонарь",
    "gold_chain": "Золотая цепь", "gold_lantern": "Золотой фонарь", "gold_soul_lantern": "Золотой фонарь душ",
    "iron_fancy_armor_stand": "Железная стойка для брони", "iron_printing_table": "Железный печатный стол",
    "printing_table": "Печатный стол", "soul_fancy_gold_lantern": "Декоративный золотой фонарь душ",
    "soul_fancy_iron_lantern": "Декоративный железный фонарь душ", "sword_pedestal": "Пьедестал для меча",
    "typewriter": "Пишущая машинка", "typewriter.no_paper": "Вставьте бумагу в пишущую машинку.",
    "big_book": "Большая книга", "written_big_book": "Большая книга", "lock_and_key": "Замок с ключом",
    "lock_and_key.locked": "Закрыто на ключ: %s.", "lock_and_key.unlocked": "Открыто: %s.",
    "lock_and_key.no_custom_name": "Переименуйте замок с ключом, прежде чем ставить его на блок.",
    "plumb_line": "Отвес", "plumb_line.distance": "Глубина: %s", "redstone_book": "Книга о редстоуне",
    "redstone_book.title": "Редстоун. Том 1",
    "redstone_book.text": ("Книжный шкаф с этой книгой подаёт сигнал редстоуна. Сила сигнала зависит от ячейки. "
                           "В верхней левой ячейке (1) сигнала нет. В ячейке 2 сила сигнала равна 1. "
                           "Каждая следующая ячейка увеличивает её на 1, до 15 в нижней правой ячейке (16)."),
    "slotted_book": "Книга с ячейками", "slotted_book.text": "В этой книге можно спрятать ценности среди других книг.",
    "stockroom_catalog": "Каталог запасов",
    "stockroom_catalog.add_container": "Содержимое %s добавлено в каталог запасов.",
    "stockroom_catalog.remove_container": "Содержимое %s убрано из каталога запасов.",
    "tape_measure": "Рулетка", "tape_measure.distance": "Расстояние: %s бл. (X: %s, Y: %s, Z: %s)",
    "tape_reel": "Лента для рулетки", "typewriter_page": "Машинописная страница",
}

COLORS = {
    "aqua": "Бирюзовый", "black": "Чёрный", "blue": "Синий", "dark_aqua": "Тёмно-бирюзовый",
    "dark_blue": "Тёмно-синий", "dark_gray": "Тёмно-серый", "dark_green": "Тёмно-зелёный",
    "dark_purple": "Тёмно-фиолетовый", "dark_red": "Тёмно-красный", "gold": "Золотой", "gray": "Серый",
    "green": "Зелёный", "light_purple": "Светло-фиолетовый", "red": "Красный", "white": "Белый", "yellow": "Жёлтый",
}

CONFIG = {
    "compatibility": "Совместимость", "compatibility.jei": "JEI",
    "compatibility.jei.show_color_types": "Все цвета в JEI",
    "compatibility.jei.show_color_types.tooltip": "Показывать в JEI все цвета или только белый.",
    "compatibility.jei.show_wood_types": "Все породы дерева в JEI",
    "compatibility.jei.show_wood_types.tooltip": "Показывать в JEI все породы дерева или только дуб.",
    "compatibility.jei.tooltip": "Параметры отображения предметов в JEI.",
    "compatibility.tooltip": "Параметры совместимости с другими модами.",
    "cosmetic": "Оформление", "cosmetic.enable_pride": "Оформление в честь Прайда",
    "cosmetic.enable_pride.tooltip": "Показывать праздничное оформление в месяц Прайда.",
    "cosmetic.enable_pride_always": "Оформление в честь Прайда круглый год",
    "cosmetic.enable_pride_always.tooltip": "Продлевает показ на весь год, если праздничное оформление включено.",
    "cosmetic.tooltip": "Настройки оформления.",
}

CONTAINERS = {
    "bookcase": "Книжный шкаф", "cookie_jar": "Банка для печенья", "disc_rack": "Стойка для пластинок",
    "fancy_armor_stand": "Стойка для брони", "fancy_crafter": "Крафт", "label": "Этикетка",
    "potion_shelf": "Полка для зелий", "printing_table": "Печатный стол", "shelf": "Полка",
    "tool_rack": "Стойка для инструментов",
}

GUI = {
    "clock.add_trigger": "Добавить событие", "clock.delete_trigger": "Удалить событие",
    "clock.edit_trigger": "Изменить событие", "clock.emit_redstone": "Подать сигнал редстоуна",
    "clock.emit_sound": "Воспроизвести звук", "clock.hours": "Часы", "clock.hours_hint": "чч",
    "clock.minutes": "Минуты", "clock.minutes_hint": "мм", "clock.tick": "Включить тиканье",
    "clock.time": "Время:", "clock.time_separator": ":", "clock.title": "Часы", "clock.triggers": "События",
    "fancy_sign.title": "Декоративная табличка", "fancy_text_area.alignment": "Изменить выравнивание",
    "fancy_text_area.bold": "Полужирный", "fancy_text_area.bold.short": "Ж", "fancy_text_area.color_hint": "#RRGGBB",
    "fancy_text_area.italic": "Курсив", "fancy_text_area.italic.short": "К",
    "fancy_text_area.mode": "Переключить тень и свечение", "fancy_text_area.narration": "Область текста",
    "fancy_text_area.obfuscated": "Шифрованный", "fancy_text_area.obfuscated.short": "Ш",
    "fancy_text_area.scale_down": "-", "fancy_text_area.scale_down.tooltip": "Уменьшить текст",
    "fancy_text_area.scale_up": "+", "fancy_text_area.scale_up.tooltip": "Увеличить текст",
    "fancy_text_area.strikethrough": "Зачёркнутый", "fancy_text_area.strikethrough.short": "З",
    "fancy_text_area.underlined": "Подчёркнутый", "fancy_text_area.underlined.short": "П",
    "formatted_line.alignment.center": "По центру", "formatted_line.alignment.left": "По левому краю",
    "formatted_line.alignment.right": "По правому краю", "formatted_line.mode.glowing": "Со свечением",
    "formatted_line.mode.normal": "Обычный", "formatted_line.mode.shadow": "С тенью",
    "printing_table.add_experience": "Вложить опыт", "printing_table.mode": "Режим: %s",
    "printing_table.mode.bind": "Переплёт", "printing_table.mode.clone": "Копирование",
    "printing_table.mode.merge": "Объединение", "stockroom_catalog.count": "×%s",
    "stockroom_catalog.distance": "Расстояние: %s бл.", "stockroom_catalog.locate": "Показать на месте",
    "stockroom_catalog.remove": "Убрать из каталога", "stockroom_catalog.search": "Поиск",
    "stockroom_catalog.show_containers": "Показать хранилища", "stockroom_catalog.show_items": "Показать предметы",
    "stockroom_catalog.sort": "Сортировка: %s", "stockroom_catalog.sorting.container.alphabetical_asc": "А–Я",
    "stockroom_catalog.sorting.container.alphabetical_desc": "Я–А", "stockroom_catalog.sorting.container.distance_asc": "<-->",
    "stockroom_catalog.sorting.container.distance_desc": "-><-", "stockroom_catalog.sorting.item.alphabetical_asc": "А–Я",
    "stockroom_catalog.sorting.item.alphabetical_desc": "Я–А", "stockroom_catalog.sorting.item.count_asc": "1–99",
    "stockroom_catalog.sorting.item.count_desc": "99–1", "typewriter.title": "Пишущая машинка",
}

JEI = {
    "all_colors": "Можно изготовить в любом цвете.",
    "all_colors_and_wood_types": "Можно изготовить в любом цвете и из любой породы дерева.",
    "all_wood_types": "Можно изготовить из любой породы дерева.", "category.printing_table": "Печатный стол",
    "requires_experience": "Для этого рецепта требуется опыт.",
}

SUBTITLES = {
    "clock.chime": "Часы бьют", "clock.tick": "Часы тикают", "clock.tock": "Часы тикают",
    "desk_bell": "Звенит настольный звонок", "display_case.close": "Витрина закрывается",
    "display_case.open": "Витрина открывается", "tape_measure.close": "Лента рулетки втягивается",
    "tape_measure.open": "Лента рулетки выдвигается", "typewriter.add_paper": "Вставляют бумагу в пишущую машинку",
    "typewriter.chime": "Звенит пишущая машинка", "typewriter.take_page": "Достают страницу из пишущей машинки",
    "typewriter.type": "Стучат клавиши пишущей машинки", "typewriter.typing": "Стучат клавиши пишущей машинки",
}

TAGS = {
    "bookcases": "Книжные шкафы", "display_cases": "Витрины", "fancy_armor_stands": "Стойки для брони",
    "fancy_armor_stands.wood": "Деревянные стойки для брони", "fancy_clocks": "Декоративные часы",
    "fancy_lamps": "Декоративные лампы", "fancy_lamps.gold": "Декоративные золотые лампы",
    "fancy_lamps.iron": "Декоративные железные лампы", "fancy_lanterns": "Декоративные фонари",
    "fancy_lanterns.gold": "Декоративные золотые фонари", "fancy_lanterns.iron": "Декоративные железные фонари",
    "fancy_signs": "Декоративные таблички", "grandfather_clocks": "Напольные часы", "labels": "Этикетки",
    "potion_shelves": "Полки для зелий", "printing_tables": "Печатные столы", "seat_backs": "Спинки стульев",
    "seats": "Стулья", "shelves": "Полки", "tables": "Столы", "tool_racks": "Стойки для инструментов",
    "typewriters": "Пишущие машинки", "printing_table_cloning_blacklist": "Чары, запрещённые для копирования",
    "bookcase_books": "Книги для книжных шкафов", "cookie_jar_cookies": "Печенье для банок",
    "disc_rack_discs": "Пластинки для стоек", "fancy_sign_wax": "Воск для декоративных табличек",
    "potion_shelf_potions": "Зелья для полок", "sword_pedestal_swords": "Мечи для пьедесталов",
    "tool_rack_tools": "Инструменты для стоек", "typewriter_paper": "Бумага для пишущих машинок",
}

PLACEHOLDER = re.compile(r"%(?:\d+\$)?s|%%")


def extract_prefix(key, choices):
    for prefix in sorted(choices, key=len, reverse=True):
        if key.startswith(prefix + "_"):
            return choices[prefix], key[len(prefix) + 1:]
    return None, key


def translate(key):
    if key == "itemGroup.bibliocraft":
        return "Bibliocraft"
    if key.startswith("color."):
        return COLORS[key.removeprefix("color.")]
    category, key = key.split(".bibliocraft.", 1)
    if category in ("block", "item"):
        finish, key = extract_prefix(key, FINISH)
        wood, key = extract_prefix(key, WOOD)
        name = FURNITURE.get(key) or HARDWARE[key]
        if wood:
            name += f" из {wood}"
        if finish:
            name += f" с {finish} отделкой"
        return name
    groups = {"config": CONFIG, "container": CONTAINERS, "gui": GUI, "jei": JEI, "subtitles": SUBTITLES}
    return (TAGS if category.startswith("tag.") else groups[category])[key]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("jar", type=Path)
    parser.add_argument("destination", type=Path)
    parser.add_argument("--check", action="store_true")
    args = parser.parse_args()

    with ZipFile(args.jar) as upstream:
        english = json.loads(upstream.read("assets/bibliocraft/lang/en_us.json"))
    if len(english) != 2021:
        raise ValueError(f"Expected 2021 upstream keys, got {len(english)}")
    russian = {key: translate(key) for key in english}
    for key, text in russian.items():
        if not text or PLACEHOLDER.findall(text) != PLACEHOLDER.findall(english[key]):
            raise ValueError(f"Invalid translation of {key}")
    content = json.dumps(russian, ensure_ascii=False, indent=2) + "\n"
    if args.check:
        if args.destination.read_bytes() != content.encode("utf-8"):
            raise ValueError("The generated Russian language file is out of date")
    else:
        args.destination.parent.mkdir(parents=True, exist_ok=True)
        args.destination.write_bytes(content.encode("utf-8"))
    print(f"Verified {len(russian)} translations and their format placeholders.")


if __name__ == "__main__":
    main()
