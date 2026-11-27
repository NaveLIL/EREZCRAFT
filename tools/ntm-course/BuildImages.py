"""Render the original Russian diagrams used by the EREZCRAFT NTM lessons."""

import argparse
from functools import lru_cache
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont


ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "integrations/ntm-course/media"
SIZE = (800, 342)
BG = "#111d23"
PANEL = "#1f3037"
EDGE = "#35484f"
INK = "#f4eee1"
SECONDARY = "#b4c8cc"
TEAL = "#73c9c1"
AMBER = "#eab977"
WATER = "#8ac4e4"


DIAGRAMS = {
    "armory_jei_lookup": (
        "Поиск и закладки в JEI", TEAL,
        (
            ("tag", "Название", ("Введи имя", "в поиске JEI")),
            ("bookmark", "Клавиша A", ("Сохрани", "в закладки")),
            ("book", "Клавиша R", ("Проверь", "рецепты")),
        ),
    ),
    "radiation": (
        "Радиация в NTM", AMBER,
        (
            ("meter", "Показания", ("Измерь фон", "на месте")),
            ("walk", "Дистанция", ("Отойди от", "источника")),
            ("shield", "Доза", ("Проверь дозу", "у персонажа")),
        ),
    ),
    "shredder_io": (
        "Измельчитель", TEAL,
        (
            ("apple", "Вход", ("Яблоко", "для проверки")),
            ("blades", "Машина", ("Заряд и ножи", "в двух слотах")),
            ("pile", "Выход", ("Забери сахар", "из слота")),
        ),
    ),
    "electric_press": (
        "Электрический пресс", TEAL,
        (
            ("ingot", "Вход", ("Свинцовый", "слиток")),
            ("press", "Машина", ("Энергия и", "штамп пластин")),
            ("sheet", "Выход", ("Свинцовая", "пластина")),
        ),
    ),
    "energy": (
        "Проверка питания", AMBER,
        (
            ("generator", "Источник", ("Проверь", "запас энергии")),
            ("cable", "Связь", ("Кабель и", "сторона блока")),
            ("meter", "Приёмник", ("Проверь заряд", "в интерфейсе")),
        ),
    ),
    "zirnox_io": (
        "Пар в ZIRNOX", WATER,
        (
            ("tank", "Запасы", ("Проверь воду", "и CO₂")),
            ("meter", "Контроль", ("Следи за", "нагревом")),
            ("steam", "Выход", ("Следи за", "отводом пара")),
        ),
    ),
    "automation": (
        "Автоматизация", TEAL,
        (
            ("crate", "Подача", ("Подведи сырьё", "ко входу")),
            ("machine", "Обработка", ("Одна пробная", "партия")),
            ("crate", "Выдача", ("Освободи", "место в выходе")),
        ),
    ),
    "me_import": (
        "Первая партия в МЭ", TEAL,
        (
            ("machine", "Станок", ("Из яблока", "делает сахар")),
            ("crate", "Сундук", ("Воронка снизу", "отводит сахар")),
            ("cable", "МЭ-сеть", ("Шина импорта", "на сундуке")),
        ),
    ),
    "materials": (
        "Свинец из других модов", TEAL,
        (
            ("ingot", "Слиток", ("Mekanism", "или MI")),
            ("tag", "Общий тег", ("Рецепт ищет", "любой свинец")),
            ("sheet", "NTM", ("Пресс выдаёт", "пластину")),
        ),
    ),
    "oil": (
        "Переработка нефти", WATER,
        (
            ("tank", "Подача", ("Горячая", "сырая нефть")),
            ("machine", "Завод", ("Проверь", "запасы энергии")),
            ("steam", "Выходы", ("4 фракции", "и сера")),
        ),
    ),
    "missile_launch": (
        "Пуск ракеты NTM", AMBER,
        (
            ("rocket", "Ракета", ("Вставь в слот", "пусковой")),
            ("target", "Цель", ("Координаты", "X и Z")),
            ("cable", "Пуск", ("Статус «Готов»", "и редстоун")),
        ),
    ),
    "missile_intercept": (
        "Перехват по радару", TEAL,
        (
            ("radar", "Радар", ("Проверь метку", "летящей цели")),
            ("cable", "Связь", ("Соединитель", "в слот 1–8")),
            ("target", "Перехват", ("Метка цели", "и цифра слота")),
        ),
    ),
    "fallout_response": (
        "Выход из зоны NTM", WATER,
        (
            ("meter", "Фон", ("Счётчик", "Гейгера")),
            ("walk", "Отход", ("Туда, где", "ниже фон")),
            ("shield", "Доза", ("Повтори замер", "дозиметром")),
        ),
    ),
    "zirnox_turbine": (
        "От ZIRNOX до накопителя", TEAL,
        (
            ("steam", "ZIRNOX", ("Перегретый", "пар")),
            ("turbine", "Турбина", ("Горячий пар", "на выходе")),
            ("battery", "Батарея", ("HE с торца", "за турбиной")),
        ),
    ),
    "steam_return": (
        "Как вернуть воду", WATER,
        (
            ("turbine", "Турбины", ("Пар проходит", "три ступени")),
            ("tank", "Конденсат", ("Принимает пар", "низк. давления")),
            ("drop", "Вода", ("Сначала в бак", "для проверки")),
        ),
    ),
    "reactor_stop": (
        "Остановка игровой АЭС", AMBER,
        (
            ("meter", "Стоп", ("Из меню", "реактора")),
            ("tank", "Контур", ("Оставь отвод", "и охлаждение")),
            ("battery", "Замеры", ("Сравни тепло,", "пар и заряд")),
        ),
    ),
    "pwr_heat_route": (
        "Выход тепла из ВВЭР", WATER,
        (
            ("drop", "Люк ВВЭР", ("Горячий", "хладагент")),
            ("generator", "Тепло", ("Передаёт TU", "в бойлер")),
            ("steam", "Бойлер", ("Вода на входе", "пар на выходе")),
        ),
    ),
    "oil_field": (
        "От залежи до цистерны", AMBER,
        (
            ("meter", "Поиск", ("Детектор над", "карманом")),
            ("pumpjack", "Добыча", ("Качалка", "с питанием HE")),
            ("tank", "Отвод", ("Нефть и газ", "в разные баки")),
        ),
    ),
    "oil_heat_route": (
        "Нагрев сырой нефти", AMBER,
        (
            ("drop", "Нефть", ("Холодная", "к нагревателю")),
            ("heater", "Нагрев", ("Зона тепла", "под установкой")),
            ("tank", "Буфер", ("Горячая нефть", "идёт на завод")),
        ),
    ),
    "oil_diesel_power": (
        "Нафта даёт дизель и HE", TEAL,
        (
            ("drop", "Нафта", ("Партия", "100 мБ")),
            ("machine", "Колонна", ("60 мБ дизеля", "+ 40 мБ мазута")),
            ("battery", "HE", ("Дизельный", "генератор")),
        ),
    ),
    "oil_hydro_route": (
        "Линия обессеривания", WATER,
        (
            ("tank", "Очистка", ("Сырая нефть", "и водород")),
            ("heater", "Завод", ("Нагрев, затем", "разделение")),
            ("machine", "Колонна", ("Улучш. дизель", "и авиатопливо")),
        ),
    ),
    "oil_flow_check": (
        "Где остановилась линия", TEAL,
        (
            ("tank", "Сырьё", ("Тип, объём", "и отправка")),
            ("machine", "Станок", ("Рецепт, HE", "или нагрев")),
            ("meter", "Выход", ("Проверь все", "баки фракций")),
        ),
    ),
    "factory_output_filter": (
        "Возврат результата в МЭ", TEAL,
        (
            ("crate", "Выдача", ("В выходной", "сундук")),
            ("tag", "Фильтр", ("Опилки или", "точный брикет")),
            ("cable", "МЭ", ("Шина импорта", "вносит в сеть")),
        ),
    ),
    "factory_recovery": (
        "Где завис заказ", AMBER,
        (
            ("meter", "Статус", ("Какой предмет", "ждёт МЭ")),
            ("machine", "Станок", ("Проверь HE,", "вход и штамп")),
            ("crate", "Возврат", ("Сундук и шина", "фильтр и канал")),
        ),
    ),
    "space_missions": (
        "Два режима «Союза»", TEAL,
        [
            ("rocket", "Старт", ("Ракета «Союз»", "и площадка")),
            ("target", "Груз", ("Капсула по X/Z", "вернёт ракету")),
            ("radar", "Орбита", ("Спутник", "со своим ID")),
        ],
    ),
    "soyuz_supply": (
        "Ракета и ядро", AMBER,
        [
            ("crate", "Детали", ("Оболочки, LDE", "и симуляции")),
            ("rocket", "Сборка", ("Ракета", "6 000 тиков")),
            ("target", "Ядро", ("Площадка", "1 200 тиков")),
        ],
    ),
    "soyuz_platform_map": (
        "Площадка по высоте", AMBER,
        [
            ("crate", "Настил", ("Бетон Y=0…2", "настил Y=3…4")),
            ("target", "Север", ("Стойка Z=−7", "верх Y=38")),
            ("rocket", "Юг", ("Башня Z=6…8", "верх Y=51")),
        ],
    ),
    "soyuz_fuel": (
        "Заправка «Союза»", TEAL,
        [
            ("drop", "Керосин", ("Лёгкая нефть", "до 128 000 мБ")),
            ("drop", "Кислород", ("Из воды", "до 128 000 мБ")),
            ("rocket", "Энергия", ("750 000 HE", "на старт")),
        ],
    ),
    "soyuz_cargo_route": (
        "Первый грузовой рейс", TEAL,
        [
            ("target", "Отметка", ("ПКМ по месту", "сверьте X/Z")),
            ("rocket", "Взлёт", ("Ракета и груз", "600 тиков")),
            ("crate", "Посадка", ("В капсуле", "груз и ракета")),
        ],
    ),
    "soyuz_orbit_link": (
        "Один ID лаборатории", TEAL,
        [
            ("rocket", "Спутник", ("Назначьте ID", "до запуска")),
            ("radar", "Станция", ("ПКМ ID-чипом", "выдаёт данные")),
            ("crate", "Док", ("Чип в слот", "груз с орбиты")),
        ],
    ),
    "space_lab_queue": (
        "Сборка в 0G", AMBER,
        [
            ("rocket", "Доставка", ("Два запуска", "с одним ID")),
            ("radar", "Сборка", ("Одна плата", "3 600 тиков")),
            ("crate", "Возврат", ("Запрос дока", "на выдачу")),
        ],
    ),
    "late_alloy_route": (
        "От сплава к пластине", AMBER,
        (
            ("machine", "Тигель", ("Сталь", "и кадмий")),
            ("crate", "Литьё", ("Литые плиты", "из сплава")),
            ("machine", "Сварка", ("Две плиты", "и кислород")),
        ),
    ),
    "late_bscco_route": (
        "Сверхпроводник BSCCO", TEAL,
        (
            ("crate", "Кальцит", ("Стронций", "и кальций")),
            ("machine", "Тигель", ("Висмут", "и медь")),
            ("cable", "Провод", ("Плотная форма", "для BSCCO")),
        ),
    ),
    "late_cft_route": (
        "От сажи к CFT", TEAL,
        (
            ("drop", "Раствор", ("Мелкая сажа", "и растворитель")),
            ("machine", "SILEX", ("Видимый луч", "даёт фуллерен")),
            ("crate", "Кристалл", ("4 фуллерена", "и 1 000 мБ БТК")),
        ),
    ),
    "fusion_links": (
        "Три узла термояда", AMBER,
        (
            ("machine", "Клистрон", ("X +12", "нос на восток")),
            ("target", "Тор", ("В центре", "порты на Y +2")),
            ("drop", "Бойлер", ("Z +12", "нос на юг")),
        ),
    ),
    "fusion_steam_route": (
        "Паровой контур", TEAL,
        (
            ("target", "Тор", ("Плазма", "на один порт")),
            ("drop", "Бойлер", ("Вода → пар", "Отдельный бак")),
            ("machine", "Турбина", ("HE на выходе", "отвод пара")),
        ),
    ),
    "fusion_forge_route": (
        "Работа кузницы", AMBER,
        (
            ("target", "Плазма", ("Минимум", "500 000 TU")),
            ("machine", "Кузница", ("Отдельные HE", "и две плиты")),
            ("crate", "Сварка", ("Одна медная", "плита")),
        ),
    ),
}

TORUS_LAYERS = (
    (
        "000033333330000",
        "000311111113000",
        "003111111111300",
        "031111111111130",
        "311113333311113",
        "311133333331113",
        "311133333331113",
        "311133333331113",
        "311133333331113",
        "311133333331113",
        "311113333311113",
        "031111111111130",
        "003111111111300",
        "000311111113000",
        "000033333330000",
    ),
    (
        "000011333110000",
        "000111111111000",
        "001122222221100",
        "011211111112110",
        "112111111111211",
        "112113333311211",
        "312113333311213",
        "312113333311213",
        "312113333311213",
        "112113333311211",
        "112111111111211",
        "011211111112110",
        "001122222221100",
        "000111111111000",
        "000011333110000",
    ),
    (
        "000011333110000",
        "000122222221000",
        "001222222222100",
        "012222222222210",
        "122211111112221",
        "122213333312221",
        "322213333312223",
        "322213333312223",
        "322213333312223",
        "122213333312221",
        "122211111112221",
        "012222222222210",
        "001222222222100",
        "000122222221000",
        "000011333110000",
    ),
)

OIL_PRIMARY = (
    ("Тяжёлая нефть", "50 мБ", AMBER),
    ("Нафта", "25 мБ", TEAL),
    ("Лёгкая нефть", "15 мБ", WATER),
    ("Попутный\nнефтяной газ", "10 мБ", SECONDARY),
)


LAYOUTS = {
    "pwr_test_layout": (
        "Учебный корпус ВВЭР",
        "Средний слой, вид сверху. Север вверху.",
        (
            ("", "О", "Л", "О", ""),
            ("О", "И", "Т", "Х", "О"),
            ("К", "С", "Р", "С", "О"),
            ("", "О", "Л", "О", ""),
        ),
        {
            "О": ("Обшивка", EDGE),
            "К": ("Контроллер", AMBER),
            "Л": ("Люк доступа", WATER),
            "И": ("Источник", AMBER),
            "Т": ("Внутренний теплообменник", TEAL),
            "Х": ("Каналы с охладителем", WATER),
            "С": ("Топливный стержень", AMBER),
            "Р": ("Регулирующие стержни", TEAL),
        },
        "Контроллер слева смотрит на запад.",
        "Сверху и снизу закрой обе внутренние строки обшивкой.",
    ),
    "rbmk_console_layout": (
        "Колонны учебного РБМК",
        "Основания колонн, вид сверху. Север вверху.",
        (
            ("", "Р", ""),
            ("Т", "П", ""),
            ("", "Р", ""),
        ),
        {
            "Р": ("Регулирующие стержни", TEAL),
            "Т": ("Топливный канал", AMBER),
            "П": ("Паровой канал", WATER),
        },
        "Основания колонн на одной высоте.",
        "Выбери центральную клетку для привязки консоли.",
    ),
}

FACTORY_FLOWS = {
    "factory_channels": (
        "Две линии питания завода",
        (
            (("Питание МЭ",), ("Кабель МЭ",), ("Процессор,", "терминал и шины")),
            (("Генератор NTM",), ("Провод HE",), ("Измельчитель", "и электропресс")),
        ),
        "Сундуки и воронки связывают обработку и автокрафт.",
    ),
    "factory_two_patterns": (
        "Два шаблона обработки",
        (
            (("Дубовые доски ×1",), ("Измельчитель",), ("Опилки ×1",)),
            (("Опилки ×1",), ("Электропресс",), ("Древесный брикет ×1",)),
        ),
        "Лезвия и плоский штамп заранее установлены в станках.",
    ),
    "factory_me_loop": (
        "Два возврата в МЭ",
        (
            (("МЭ выдаёт", "доски"), ("Поставщик", "и воронка"), ("Измельчитель",), ("Шина импорта", "вернёт опилки")),
            (("МЭ выдаёт", "опилки"), ("Поставщик", "и воронка"), ("Электропресс",), ("Шина импорта", "вернёт брикеты")),
        ),
        "Обе стадии засчитывает один процессор создания.",
    ),
    "factory_magnetron": (
        "Полуфабрикаты для магнетрона",
        (
            (("Медный слиток ×1",), ("Пресс пластины",), ("Медная пластина ×1",)),
            (("Вольфрамовый", "слиток ×1"), ("Пресс провода",), ("Тонкие провода ×8",)),
        ),
        "Один магнетрон требует три пластины и четыре провода.",
    ),
}


def icon(draw, x, y, name, color):
    """Draw an original symbol around a fixed 64-pixel square."""
    def line(points, width=5):
        draw.line([(x + px, y + py) for px, py in points], fill=color, width=width, joint="curve")

    def box(x0, y0, x1, y1, radius=6, width=4):
        draw.rounded_rectangle((x + x0, y + y0, x + x1, y + y1), radius=radius, outline=color, width=width)

    def oval(x0, y0, x1, y1, width=4):
        draw.ellipse((x + x0, y + y0, x + x1, y + y1), outline=color, width=width)

    if name == "meter":
        box(4, 10, 60, 54)
        draw.arc((x + 14, y + 20, x + 50, y + 50), 180, 360, fill=color, width=4)
        line(((32, 36), (43, 23)), 4)
        line(((23, 46), (41, 46)), 3)
    elif name == "walk":
        oval(27, 5, 40, 18)
        line(((34, 22), (31, 38), (43, 55)))
        line(((30, 40), (19, 55)))
        line(((22, 36), (30, 25), (46, 37)))
    elif name == "shield":
        line(((32, 7), (54, 16), (51, 35), (45, 48), (32, 57), (19, 48), (13, 35), (10, 16), (32, 7)))
        line(((21, 32), (30, 41), (45, 24)), 4)
    elif name == "apple":
        oval(8, 22, 39, 55)
        oval(27, 22, 56, 55)
        draw.rectangle((x + 25, y + 31, x + 38, y + 45), fill=PANEL)
        line(((32, 23), (34, 12), (44, 7)), 4)
    elif name == "blades":
        for yy in (16, 45):
            line(((6, yy), (14, yy - 7), (20, yy), (28, yy - 7), (34, yy), (42, yy - 7), (50, yy), (58, yy - 7)), 4)
            line(((6, yy + 8), (58, yy + 8)), 4)
    elif name == "pile":
        for px, py in ((23, 23), (36, 23), (47, 34), (17, 35), (29, 38), (43, 47), (20, 49), (33, 51)):
            draw.rectangle((x + px, y + py, x + px + 5, y + py + 5), fill=color)
        line(((11, 57), (55, 57)), 3)
    elif name in {"ingot", "sheet"}:
        polygon = ((8, 42), (18, 22), (50, 22), (56, 40), (44, 49), (20, 49)) if name == "ingot" else (
            (6, 36), (45, 20), (59, 28), (19, 48), (6, 41),
        )
        line((*polygon, polygon[0]))
        if name == "ingot":
            line(((20, 32), (45, 32)), 3)
    elif name == "press":
        box(7, 10, 57, 54, 4)
        line(((13, 20), (51, 20)))
        line(((32, 22), (32, 34)))
        line(((20, 36), (44, 36)))
        line(((18, 46), (46, 46)), 3)
    elif name == "generator":
        box(9, 15, 52, 50)
        line(((54, 27), (59, 27), (59, 38), (54, 38)), 4)
        line(((33, 21), (24, 33), (34, 33), (28, 44)), 4)
    elif name == "cable":
        line(((4, 44), (19, 44), (19, 20), (44, 20), (44, 44), (59, 44)), 5)
        line(((4, 39), (4, 49)), 4)
        line(((59, 39), (59, 49)), 4)
    elif name == "tank":
        box(13, 12, 51, 55, 11)
        line(((22, 7), (42, 7)), 4)
        line(((19, 37), (30, 34), (37, 38), (45, 35)), 3)
        line(((19, 44), (45, 44)), 3)
    elif name == "steam":
        for xx in (15, 31, 47):
            line(((xx, 51), (xx - 4, 41), (xx + 4, 33), (xx, 23), (xx + 4, 14)), 4)
    elif name == "crate":
        box(10, 12, 54, 54, 3)
        line(((11, 15), (52, 52)), 3)
        line(((11, 52), (52, 15)), 3)
    elif name == "machine":
        box(9, 12, 55, 54, 7)
        oval(18, 21, 35, 38, 4)
        line(((38, 42), (47, 42)), 4)
        line(((13, 52), (13, 58)), 4)
        line(((51, 52), (51, 58)), 4)
    elif name == "bookmark":
        line([(16, 8), (48, 8), (48, 56), (32, 45), (16, 56), (16, 8)], 4)
    elif name == "book":
        line([(32, 17), (21, 11), (5, 11), (5, 47), (21, 47), (32, 53),
              (43, 47), (59, 47), (59, 11), (43, 11), (32, 17), (32, 53)], 4)
    elif name == "tag":
        line(((9, 31), (32, 8), (50, 8), (57, 15), (57, 33), (34, 56), (9, 31)))
        oval(39, 14, 49, 24, 3)
    elif name == "rocket":
        line(((24, 43), (24, 23), (32, 8), (40, 23), (40, 43), (24, 43)))
        line(((24, 35), (15, 46), (15, 52), (25, 49)), 4)
        line(((40, 35), (49, 46), (49, 52), (39, 49)), 4)
        line(((32, 50), (32, 58)), 4)
    elif name == "target":
        oval(13, 13, 51, 51, 4)
        line(((5, 32), (23, 32)), 4)
        line(((41, 32), (59, 32)), 4)
        line(((32, 5), (32, 23)), 4)
        line(((32, 41), (32, 59)), 4)
    elif name == "radar":
        oval(9, 9, 55, 55, 4)
        oval(20, 20, 44, 44, 3)
        line(((32, 32), (49, 15)), 4)
        oval(43, 36, 50, 43, 3)
    elif name == "turbine":
        oval(7, 7, 57, 57, 4)
        for blade in (
            ((32, 32), (28, 12), (39, 15), (42, 23), (32, 32)),
            ((32, 32), (49, 39), (40, 47), (32, 44), (32, 32)),
            ((32, 32), (16, 44), (13, 32), (21, 27), (32, 32)),
        ):
            line(blade, 3)
    elif name == "battery":
        box(15, 13, 49, 55, 5)
        line(((24, 7), (40, 7)), 4)
        line(((34, 18), (25, 34), (37, 34), (29, 48)), 4)
    elif name == "drop":
        line(((32, 9), (16, 31), (14, 43), (21, 53), (32, 56), (43, 53), (50, 43), (48, 31), (32, 9)), 4)
        line(((23, 41), (28, 47)), 3)
    elif name == "pumpjack":
        line(((12, 55), (52, 55)), 4)
        line(((19, 54), (24, 26), (29, 54)), 4)
        line(((9, 22), (24, 26), (49, 14), (54, 21)), 5)
        line(((52, 23), (52, 51)), 3)
        oval(8, 26, 18, 36, 3)
    elif name == "heater":
        box(12, 41, 52, 56)
        line(((21, 35), (16, 30), (21, 23), (17, 15)), 4)
        line(((33, 35), (28, 29), (34, 22), (30, 12)), 4)
        line(((45, 35), (40, 29), (46, 21), (43, 15)), 4)
    else:
        raise ValueError(f"Unknown diagram icon {name}")


def arrow(draw, x, y, color):
    draw.line((x, y, x + 16, y), fill=color, width=4)
    draw.line((x + 10, y - 7, x + 17, y, x + 10, y + 7), fill=color, width=4, joint="curve")


def render(heading, tone, steps, regular, bold):
    @lru_cache
    def font(size, emphasize=False):
        return ImageFont.truetype(str(bold if emphasize else regular), size)

    img = Image.new("RGB", SIZE, BG)
    draw = ImageDraw.Draw(img)
    draw.rectangle((0, 0, 799, 4), fill=tone)
    if draw.textlength(heading, font=font(51, True)) > 742:
        raise ValueError(f"Heading too wide: {heading!r}")
    draw.text((29, 20), heading, font=font(51, True), fill=INK)
    draw.line((29, 89, 770, 89), fill=EDGE, width=2)
    for i, (symbol, title, body) in enumerate(steps):
        x = 28 + 259 * i
        draw.rounded_rectangle((x, 108, x + 225, 314), radius=12, fill=PANEL, outline=EDGE, width=2)
        draw.line((x + 15, 112, x + 210, 112), fill=tone, width=3)
        icon(draw, x + 81, 124, symbol, tone)
        if draw.textlength(title, font=font(36, True)) > 201:
            raise ValueError(f"Title too wide: {title!r}")
        draw.text((x + 112, 207), title, font=font(36, True), fill=INK, anchor="mt")
        for line_number, detail in enumerate(body):
            label_font = font(28)
            if draw.textlength(detail, font=label_font) > 201:
                raise ValueError(f"Label too wide: {detail!r}")
            draw.text((x + 112, 256 + line_number * 29), detail, font=label_font, fill=SECONDARY, anchor="mt")
        if i + 1 < len(steps):
            arrow(draw, x + 233, 170, tone)
    return img


def workshop_route(regular, bold):
    steps = (
        ("Железная", "наковальня"),
        ("Пресс", "на топливе"),
        ("Доменная", "печь"),
        ("Стальная", "наковальня"),
        ("Сборочная", "машина"),
        ("Измельчитель", "и электропресс"),
    )
    img = Image.new("RGB", (800, 386), BG)
    draw = ImageDraw.Draw(img)
    heading = ImageFont.truetype(str(bold), 51)
    number = ImageFont.truetype(str(bold), 27)
    body = ImageFont.truetype(str(regular), 26)
    draw.rectangle((0, 0, 799, 4), fill=TEAL)
    draw.text((29, 20), "Путь до мастерской", font=heading, fill=INK)
    draw.line((29, 89, 770, 89), fill=EDGE, width=2)
    for i, lines in enumerate(steps):
        row = i // 3
        column = i % 3 if row == 0 else 2 - i % 3
        x, y = 28 + 259 * column, 108 + row * 132
        draw.rounded_rectangle((x, y, x + 225, y + 112), radius=11, fill=PANEL, outline=EDGE, width=2)
        draw.text((x + 12, y + 10), str(i + 1), font=number, fill=TEAL)
        for line_number, detail in enumerate(lines):
            if draw.textlength(detail, font=body) > 205:
                raise ValueError(f"Workshop route label too wide: {detail!r}")
            draw.text((x + 112, y + 44 + line_number * 29), detail, font=body, fill=INK, anchor="mt")
        if i < 2:
            arrow(draw, x + 233, y + 60, TEAL)
        elif i == 2:
            cx = x + 112
            draw.line((cx, y + 114, cx, y + 128), fill=TEAL, width=3)
            draw.line((cx - 6, y + 121, cx, y + 128, cx + 6, y + 121), fill=TEAL, width=3, joint="curve")
        elif i < 5:
            draw.line((x - 25, y + 60, x - 8, y + 60), fill=TEAL, width=4)
            draw.line((x - 18, y + 53, x - 25, y + 60, x - 18, y + 67), fill=TEAL, width=4, joint="curve")
    return img


def column_layout(heading, orientation, board, legend, subtitle, footer, regular, bold):
    img = Image.new("RGB", (800, 382), BG)
    draw = ImageDraw.Draw(img)
    heading_font = ImageFont.truetype(str(bold), 46)
    label_font = ImageFont.truetype(str(regular), 22)
    cell_font = ImageFont.truetype(str(bold), 27)
    if draw.textlength(heading, font=heading_font) > 742:
        raise ValueError(f"Heading too wide: {heading!r}")
    draw.text((29, 15), heading, font=heading_font, fill=INK)
    draw.text((30, 73), orientation, font=label_font, fill=SECONDARY)
    columns = len(board[0])
    for row_number, row in enumerate(board):
        for column, cell in enumerate(row):
            x = 30 + 56 * (column + (5 - columns) // 2)
            y = 106 + 49 * row_number
            draw.rounded_rectangle((x, y, x + 49, y + 44), radius=6, outline=EDGE,
                                   fill=PANEL if cell else BG, width=2)
            if cell:
                draw.text((x + 25, y + 22), cell, font=cell_font, fill=INK if cell == "О" else legend[cell][1],
                          anchor="mm")
    for index, (symbol, (label, color)) in enumerate(legend.items()):
        y = 106 + 25 * index
        draw.text((344, y), symbol, font=label_font, fill=INK if symbol == "О" else color)
        draw.text((378, y), label, font=label_font, fill=INK)
    draw.line((30, 310, 770, 310), fill=EDGE)
    for index, caption in enumerate((subtitle, footer)):
        if draw.textlength(caption, font=label_font) > 740:
            raise ValueError(f"Caption too wide: {caption!r}")
        draw.text((30, 320 + 25 * index), caption, font=label_font, fill=SECONDARY)
    return img


def torus_layers(regular, bold):
    img = Image.new("RGB", (800, 382), BG)
    draw = ImageDraw.Draw(img)
    title_font = ImageFont.truetype(str(bold), 43)
    layer_font = ImageFont.truetype(str(bold), 22)
    legend_font = ImageFont.truetype(str(regular), 20)
    draw.text((28, 15), "Пять слоёв основной камеры", font=title_font, fill=INK)
    draw.text((29, 75), "Восток →   Юг ↓   Одно деление = один блок", font=legend_font, fill=SECONDARY)
    colors = {"0": PANEL, "1": TEAL, "2": AMBER, "3": WATER, "core": INK}
    labels = ("A · Y=0 и 4", "Б · Y=1 и 3", "В · Y=2")
    for index, (layer, label) in enumerate(zip(TORUS_LAYERS, labels, strict=True)):
        panel_x = 53 + 264 * index
        draw.text((panel_x, 105), label, font=layer_font, fill=INK)
        for z in range(15):
            for x in range(15):
                color = "core" if index == 0 and x == z == 7 else layer[x][z]
                origin_x, origin_y = panel_x + x * 13, 138 + z * 13
                draw.rectangle((origin_x, origin_y, origin_x + 11, origin_y + 11), fill=colors[color])
    legend = ((29, "1", "Сварная катушка"), (244, "2", "Защитный слой"),
              (436, "3", "Жидкостный узел"), (641, "core", "Ядро на Y=0"))
    for x, color, label in legend:
        draw.rectangle((x, 347, x + 13, 360), fill=colors[color])
        draw.text((x + 20, 342), label, fill=INK, font=legend_font)
    return img


def refinery_batch(regular, bold):
    img = Image.new("RGB", SIZE, BG)
    draw = ImageDraw.Draw(img)
    heading = ImageFont.truetype(str(bold), 47)
    label_font = ImageFont.truetype(str(regular), 23)
    amount_font = ImageFont.truetype(str(bold), 34)
    draw.text((28, 20), "Четыре фракции нефти", font=heading, fill=INK)
    draw.text((30, 87), "На 100 мБ горячей сырой нефти", font=label_font, fill=SECONDARY)
    for index, (label, amount, color) in enumerate(OIL_PRIMARY):
        x = 29 + 189 * index
        draw.rounded_rectangle((x, 132, x + 174, 273), radius=10, outline=EDGE, fill=PANEL, width=2)
        draw.line((x + 12, 145, x + 162, 145), fill=color, width=3)
        draw.text((x + 87, 160), amount, font=amount_font, fill=color, anchor="mt")
        for line_number, line in enumerate(label.splitlines()):
            draw.text((x + 87, 211 + line_number * 25), line, font=label_font, fill=INK, anchor="mt")
    draw.text((30, 295), "Одна сера за 10 порций, пока есть место в слоте.", font=label_font, fill=SECONDARY)
    return img


def armory_tooltip(regular, bold):
    img = Image.new("RGB", SIZE, BG)
    draw = ImageDraw.Draw(img)
    heading = ImageFont.truetype(str(bold), 44)
    label = ImageFont.truetype(str(regular), 25)
    value = ImageFont.truetype(str(bold), 31)
    draw.text((29, 17), "Как узнать предмет по ID", font=heading, fill=INK)
    draw.text((30, 79), "Включи расширенные подсказки клавишами F3 + H.", font=label, fill=SECONDARY)
    draw.rounded_rectangle((30, 145, 397, 291), radius=7, fill="#191425", outline="#705092", width=3)
    for y, text, note, tone in ((173, "Тау-пушка", "Название на русском", INK),
                                (226, "hbm:gun_tau", "Точный ID предмета", TEAL)):
        draw.text((53, y), text, font=value, fill=tone)
        draw.line((370, y + 20, 444, y + 20), fill=EDGE, width=3)
        draw.ellipse((441, y + 17, 447, y + 23), fill=tone)
        draw.text((462, y + 1), note, font=label, fill=tone)
    return img


def factory_flow(heading, rows, caption, regular, bold):
    img = Image.new("RGB", SIZE, BG)
    draw = ImageDraw.Draw(img)
    title_font = ImageFont.truetype(str(bold), 43)
    label_font = ImageFont.truetype(str(regular), 21)
    if draw.textlength(heading, font=title_font) > 742:
        raise ValueError(f"Heading too wide: {heading!r}")
    draw.text((29, 20), heading, font=title_font, fill=INK)
    for row_index, (row, color) in enumerate(zip(rows, (TEAL, AMBER), strict=True)):
        gap = 20
        width = (742 - gap * (len(row) - 1)) // len(row)
        y = 99 + 92 * row_index
        for index, labels in enumerate(row):
            x = 29 + (width + gap) * index
            draw.rounded_rectangle((x, y, x + width, y + 74), radius=8, outline=EDGE, fill=PANEL, width=2)
            draw.line((x + 14, y + 9, x + width - 14, y + 9), fill=color, width=2)
            for line_index, label in enumerate(labels):
                if draw.textlength(label, font=label_font) > width - 12:
                    raise ValueError(f"Label too wide: {label!r}")
                draw.text((x + width // 2, y + (35 if len(labels) == 1 else 22) + 24 * line_index),
                          label, font=label_font, fill=INK, anchor="mt")
            if index + 1 < len(row):
                draw.text((x + width + gap // 2, y + 40), "→", font=label_font, fill=color, anchor="mm")
    draw.text((29, 299), caption, font=label_font, fill=SECONDARY)
    return img


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--font", default=Path("C:/Windows/Fonts/segoeui.ttf"), type=Path)
    parser.add_argument("--bold-font", default=Path("C:/Windows/Fonts/segoeuib.ttf"), type=Path)
    parser.add_argument("--diagram", action="append",
                        choices=(*DIAGRAMS, *LAYOUTS, *FACTORY_FLOWS, "assembly", "oil_primary_yield",
                                 "fusion_torus_layers", "armory_tooltip"))
    args = parser.parse_args()
    OUT.mkdir(parents=True, exist_ok=True)
    for diagram, (heading, tone, steps) in DIAGRAMS.items():
        if args.diagram and diagram not in args.diagram:
            continue
        render(heading, tone, steps, args.font, args.bold_font).save(OUT / f"{diagram}.png", optimize=True)
        print(diagram)
    for diagram, layout in LAYOUTS.items():
        if not args.diagram or diagram in args.diagram:
            column_layout(*layout, args.font, args.bold_font).save(OUT / f"{diagram}.png", optimize=True)
            print(diagram)
    for diagram, flow in FACTORY_FLOWS.items():
        if not args.diagram or diagram in args.diagram:
            factory_flow(*flow, args.font, args.bold_font).save(OUT / f"{diagram}.png", optimize=True)
            print(diagram)
    if not args.diagram or "assembly" in args.diagram:
        workshop_route(args.font, args.bold_font).save(OUT / "assembly.png", optimize=True)
        print("assembly")
    if not args.diagram or "oil_primary_yield" in args.diagram:
        refinery_batch(args.font, args.bold_font).save(OUT / "oil_primary_yield.png", optimize=True)
        print("oil_primary_yield")
    if not args.diagram or "fusion_torus_layers" in args.diagram:
        torus_layers(args.font, args.bold_font).save(OUT / "fusion_torus_layers.png", optimize=True)
        print("fusion_torus_layers")
    if not args.diagram or "armory_tooltip" in args.diagram:
        armory_tooltip(args.font, args.bold_font).save(OUT / "armory_tooltip.png", optimize=True)
        print("armory_tooltip")


if __name__ == "__main__":
    main()
