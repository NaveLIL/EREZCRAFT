"""Compile original lessons and an exact beta.14 recipe index for Heracles and the in-game guide."""
import argparse
from collections import Counter
import gzip
import hashlib
import html
import json
from pathlib import Path
import re
import shutil


ROOT = Path(__file__).resolve().parents[2]
WORK = ROOT / 'integrations/ntm-course'
BASE = ROOT / '.verification/port-market/launcher-trial-4/source/config/heracles'
OUTPUT = ROOT / '.verification/ntm-course/generated'
LEGACY = {'erez_ntm_intro', 'erez_geiger', 'erez_dose', 'erez_reactor'}
IDS = re.compile(r'[a-z0-9_.-]+')
RESOURCE = re.compile(r'[a-z0-9_.-]+:[a-z0-9_./-]+')


def read(path):
    return json.loads(path.read_text(encoding='utf-8-sig'))


def write(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')


def digest(path):
    with path.open('rb') as stream:
        return hashlib.file_digest(stream, 'sha256').hexdigest()


def lesson_tasks(lesson):
    tasks = {}
    for task in lesson['tasks']:
        ident = task['id']
        assert IDS.fullmatch(ident) and ident not in tasks, (lesson['id'], ident)
        kind = task['type']
        title = task.get('title', '')
        if kind == 'item':
            assert RESOURCE.fullmatch(task['item']), (lesson['id'], task)
            amount = task.get('count', 1)
            assert isinstance(amount, int) and 0 < amount < 65_536
            tasks[ident] = {'type': 'heracles:item', 'title': title, 'item': task['item'],
                            'amount': amount, 'collection': 'AUTOMATIC'}
        elif kind == 'advancement':
            assert RESOURCE.fullmatch(task['advancement']), (lesson['id'], task)
            tasks[ident] = {'type': 'heracles:advancement', 'title': title, 'advancements': [task['advancement']]}
        else:
            assert kind == 'check', (lesson['id'], task)
            tasks[ident] = {'type': 'heracles:check', 'title': title}
    assert tasks, lesson['id']
    return tasks


def instruction_inputs(lesson_ids):
    combined = {}
    for file in sorted((WORK / 'lessons').glob('*-instructions.json')):
        for lesson, data in read(file).items():
            assert lesson in lesson_ids and lesson not in combined, (file.name, lesson)
            assert set(data) == {'prepare', 'steps', 'success', 'faults', 'next'}, (file.name, lesson)
            assert isinstance(data['success'], str) and data['success'].strip(), lesson
            for key in ('prepare', 'steps'):
                assert isinstance(data[key], list) and data[key] and all(
                    isinstance(line, str) and line.strip() for line in data[key]), (lesson, key)
            assert isinstance(data['faults'], list) and data['faults'], lesson
            for fault in data['faults']:
                assert set(fault) == {'symptom', 'action'} and all(
                    isinstance(text, str) and text.strip() for text in fault.values()), lesson
            assert isinstance(data['next'], list) and data['next'] and len(set(data['next'])) == len(data['next']), lesson
            assert all(target in lesson_ids and target != lesson for target in data['next']), lesson
            combined[lesson] = data
    missing = set(lesson_ids) - combined.keys()
    assert not missing, f'Lessons without instructions: {sorted(missing)}'
    return combined


def completion_hints(tasks, names):
    lines = []
    for task in tasks.values():
        title = task.get('title', '')
        if task['type'] == 'heracles:item':
            name = names.get(task['item'], task['item'])
            lines.append(f'Книга проверит, есть ли в инвентаре «{name}» ×{task["amount"]}.')
        elif task['type'] == 'heracles:check':
            lines.append(f'Открой «Задачи» и отметь «{title}».' if title else 'Открой «Задачи» и отметь выполненный пункт.')
        elif task['type'] == 'heracles:advancement':
            lines.append(f'Игра сама засчитает действие «{title}».' if title else 'Игра засчитает выполненное действие автоматически.')
        else:
            raise ValueError(f'Unsupported course task type: {task["type"]}')
    return lines


def lesson_dependencies(entry):
    ident = entry['id']
    if ident in LEGACY:
        # Retain task keys, criteria and prerequisite IDs saved on existing worlds.
        previous = read(BASE / 'quests' / f'{ident}.json')
        return previous['dependencies'], previous['tasks']
    return list(entry.get('requires', [])), lesson_tasks(entry)


def quest(entry, chapter, row, media, names, dependencies, tasks, instructions, destinations):
    lesson_id = entry['id']
    assert RESOURCE.fullmatch(entry['icon']), lesson_id
    description = [*entry['body'][:1], '', '## Подготовь', *[f'• {line}' for line in instructions['prepare']],
                   '', '## По шагам', *[f'{number}. {line}' for number, line in enumerate(instructions['steps'], 1)]]
    figures = []
    for picture in entry.get('images', []):
        image_id = picture['id']
        assert image_id in media, (lesson_id, image_id)
        description.extend(['', f'<img src="erez_ntm:textures/course/{image_id}.png" width="100%" '
                            f'alt="{html.escape(picture["alt"], quote=True)}"/>'])
        figures.append(image_id)
    description.extend(['', '## Что должно получиться', instructions['success'],
                        '', '## Как засчитывается', *completion_hints(tasks, names)])
    if len(entry['body']) > 1:
        description.extend(['', '## Как это работает', *entry['body'][1:]])
    description.extend(['', '## Если застрял', *[f'**{fault["symptom"]}** {fault["action"]}'
                                                 for fault in instructions['faults']], '', '## Куда дальше'])
    for target_id, title, group in destinations:
        chapter_label = ' · ' + group.partition(' · ')[0] if group != chapter else ''
        description.extend([f'• [{title}](erezquest:{target_id}){chapter_label}', ''])
    description.pop()
    # The bundled Hermes build's code font accessor fails in this NeoForge pack.
    description = [line.replace('`', '') for line in description]
    icon = {'type': 'heracles:item', 'item': {'id': entry['icon']}}
    x = (row % 5) * 53 - 106
    y = (row // 5) * 43
    return ({
        'display': {'title': json.dumps({'text': entry['title']}, ensure_ascii=False), 'icon': icon,
                    'description': description, 'groups': {chapter: {'position': [x, y]}}},
        'settings': {'individual_progress': True, 'repeatable': False, 'unlockNotification': False},
        'dependencies': dependencies,
        'tasks': tasks,
        'rewards': {},
    }, figures)


def loaded_recipes(index, names):
    rows = []
    seen = set()
    for item in index['recipes']:
        status = item['status']
        if status not in {'active', 'dynamic'}:
            continue
        key = item['id']
        assert RESOURCE.fullmatch(key) and key not in seen, key
        seen.add(key)
        group = item['group'] or 'crafting'
        if group not in names:
            names[group] = group.replace('_', ' ')
        assert isinstance(item['inputs'], list) and all(isinstance(i, str) for i in item['inputs']), key
        assert isinstance(item['outputs'], list) and all(isinstance(i, str) for i in item['outputs']), key
        data = item.get('data')
        inputs, outputs = recipe_slots(item)
        def identifiers(slots):
            return list(dict.fromkeys(part['id'] for slot in slots for part in slot))
        rows.append({'id': key, 'group': group, 'type': item['type'], 'status': status,
                     'origin': item['origin'], 'inputs': identifiers(inputs), 'outputs': identifiers(outputs),
                     'inputSlots': inputs, 'outputSlots': outputs, 'data': data, 'special': item.get('special')})
    assert rows, 'A verified live RecipeManager export is required for the player index'
    return sorted(rows, key=lambda row: (row['group'], row['id']))


def item_choices(value, copies=1):
    """One slot can accept alternatives. Preserve counts and item-state restrictions."""
    if isinstance(value, str):
        assert RESOURCE.fullmatch(value.lstrip('#')), value
        return [{'id': value, 'count': copies}]
    if isinstance(value, list):
        return [part for option in value for part in item_choices(option, copies)]
    copies *= value.get('count', 1)
    kind = value.get('type')
    if kind == 'hbm:fluid_content':
        return [{'id': value['fluid'], 'count': copies, 'containerMb': value['amount']}]
    if kind == 'neoforge:difference':
        return [dict(part, exclude=value['subtracted']) for part in item_choices(value['base'], copies)]
    if 'tag' in value:
        choices = item_choices('#' + value['tag'], copies)
    else:
        field = next((k for k in ('ingredient', 'base', 'items', 'ingredients', 'children', 'item', 'id') if k in value), None)
        if field is None:
            raise ValueError(f'Unsupported item ingredient: {value}')
        choices = item_choices(value[field], copies)
    for part in choices:
        if any(k in value for k in ('components', 'predicates', 'strict')):
            part['state'] = True
        if 'chance' in value:
            part['chance'] = value['chance']
    return choices


def recipe_slots(row):
    data = row['data'] or {}
    inputs, outputs = [], []
    pattern = ''.join(data.get('pattern', []))
    for character, copies in Counter(pattern.replace(' ', '')).items():
        inputs.append(item_choices(data['key'][character], copies))
    for field in ('input_items', 'ingredients', 'pcb', 'solder'):
        inputs.extend(item_choices(v) for v in data.get(field, []))
    for field in ('ingredient', 'targets'):
        if field in data:
            inputs.append(item_choices(data[field]))
    if 'result' in data:
        result = data['result']
        if isinstance(result, dict) and 'tag' in result and row.get('result'):
            result = row['result']  # The server resolved this output tag to one actual item.
        outputs.append(item_choices(result))
    for value in [*data.get('output_items', []), *data.get('results', [])]:
        if isinstance(value, list):
            outputs.append([dict(part, weight=option['weight']) for option in value
                            for part in item_choices(option['data'])])
        else:
            outputs.append(item_choices(value))
    for field, slots in (('input_fluids', inputs), ('output_fluids', outputs)):
        for fluid in data.get(field, []):
            if fluid['type'] == 'minecraft:empty':
                continue
            amount = fluid['amount']
            unit = 'mb'
            if field == 'input_fluids' and data['type'] == 'hbm:silex':
                amount = data['fluid_consumed']
            if field == 'input_fluids' and data['type'] == 'hbm:fusion':
                unit = 'mb_tick'
            slots.append([{'id': fluid['type'], 'count': amount, 'unit': unit, 'pressure': fluid.get('pressure', 0)}])
    # The SILEX dissolves a solid in peroxide when loaded. Its internal solution can feed several outputs.
    if data['type'] == 'hbm:silex' and data.get('input_items') and not data.get('input_fluids'):
        inputs.append([{'id': 'hbm:peroxide', 'count': data['fluid_produced'], 'unit': 'mb_silex_load'}])
    if data['type'] == 'hbm:electrolyser_metal':
        inputs.append([{'id': 'hbm:nitric_acid', 'count': 100, 'unit': 'mb'}])
    if data['type'] == 'hbm:rotary_furnace':
        inputs.append([{'id': 'hbm:steam', 'count': data['steam'], 'unit': 'mb_base_tick'}])
    for field, slots in (('input_materials', inputs), ('output_materials', outputs), ('output_material', outputs),
                         ('output_material_2', outputs), ('materials', outputs)):
        materials = data.get(field, [])
        for material in materials if isinstance(materials, list) else [materials]:
            slots.append([{'id': 'material:' + material['material'], 'count': material['amount'], 'unit': 'material'}])
    if data['type'] == 'hbm:rotary_furnace':
        outputs.append([{'id': 'hbm:spentsteam', 'count': 1, 'unit': 'mb_per_100_steam'}])
    if not inputs:
        inputs.extend([{'id': ref}] for ref in row['inputs'])
    if not outputs:
        outputs.extend([{'id': ref}] for ref in row['outputs'])
    return inputs, outputs


def armory_index(index, recipes, names):
    catalog = read(WORK / 'lessons/armory-catalog.json')
    registered = set(index['runtime']['items'])
    outputs = Counter(item for recipe in recipes for item in set(recipe['outputs']))
    items = []
    seen = set()
    for group in catalog['groups']:
        title = group['title']
        assert title.strip() and group['items'], title
        for item in group['items']:
            assert item in registered and item not in seen, item
            seen.add(item)
            name = index['localization'][item]
            assert name['ru_ru'] and name['en_us'], item
            names[item] = re.sub('§[0-9a-fk-or]', '', name['ru_ru'], flags=re.I)
            english = re.sub('§[0-9a-fk-or]', '', name['en_us'], flags=re.I)
            items.append({'id': item, 'group': title, 'english': english, 'recipeCount': outputs[item]})
    return items


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('index', type=Path)
    args = parser.parse_args()
    index = read(args.index)
    assert index['coverage']['runtimeEvidenceBound'] is True
    study = read(WORK / 'lessons/chapters.json')
    groups = read(WORK / 'groups.ru.json')
    recipes = loaded_recipes(index, groups)
    recipe_groups = {recipe['group'] for recipe in recipes}
    media = {picture.stem: picture for picture in (WORK / 'media').glob('*.png')}
    assert media
    names = {key: value['ru_ru'] for key, value in index['localization'].items() if isinstance(value.get('ru_ru'), str)}
    # Vanilla quest requirements may fall outside the NTM recipe index.
    names.setdefault('minecraft:writable_book', 'Книга и перо')
    assert len(recipes) == index['coverage']['active'] + index['coverage']['dynamic'], 'Recipe count mismatch'

    chapters = study['chapters']
    registered = {path.stem for path in (BASE / 'quests').glob('*.json')}
    lessons = {lesson['id']: (lesson['title'], chapter['title']) for chapter in chapters for lesson in chapter['lessons']}
    instructions = instruction_inputs(lessons)
    task_data = {lesson['id']: lesson_dependencies(lesson) for chapter in chapters for lesson in chapter['lessons']}
    quest_ids = set()
    dependencies = {}
    figures_in_course = set()
    seen_groups = set()
    faq = []
    generated_quests = OUTPUT / 'config/heracles/quests'
    assert not (registered - LEGACY) & {lesson['id'] for chapter in chapters for lesson in chapter['lessons']}
    for chapter in chapters:
        assert chapter['title'] not in seen_groups
        seen_groups.add(chapter['title'])
        for row, lesson in enumerate(chapter['lessons']):
            ident = lesson['id']
            assert IDS.fullmatch(ident) and ident not in quest_ids, ident
            quest_ids.add(ident)
            previous, tasks = task_data[ident]
            instructions_for_lesson = instructions[ident]
            following = instructions_for_lesson['next']
            entry, figures = quest(lesson, chapter['title'], row, media, names, previous, tasks, instructions_for_lesson,
                                   [(target, *lessons[target]) for target in following])
            figures_in_course.update(figures)
            dependencies[ident] = entry['dependencies']
            write(generated_quests / f'{ident}.json', entry)
            for question in lesson.get('faq', []):
                faq.append({'chapter': chapter['title'], 'lesson': ident, 'question': question['question'],
                            'answer': question['answer'], 'image': figures[0] if figures else None})
            for fault in instructions_for_lesson['faults']:
                faq.append({'chapter': chapter['title'], 'lesson': ident, 'question': fault['symptom'],
                            'answer': fault['action'], 'image': figures[0] if figures else None})

    assert LEGACY <= quest_ids, 'Retain the currently shipped NTM quests'
    visited = set()

    def visit(ident, path):
        if ident in visited or ident not in dependencies:
            return
        assert ident not in path, f'Quest dependency cycle: {path + [ident]}'
        for prerequisite in dependencies[ident]:
            assert prerequisite in registered | quest_ids, (ident, prerequisite)
            visit(prerequisite, path + [ident])
        visited.add(ident)

    for ident in dependencies:
        visit(ident, [])

    existing_groups = (BASE / 'groups.txt').read_text(encoding='utf-8-sig').splitlines()
    chapters_names = [chapter['title'] for chapter in chapters]
    combined = list(dict.fromkeys([name for name in existing_groups if name != 'Безопасность NTM'] + chapters_names))
    (OUTPUT / 'config/heracles/groups.txt').write_text('\n'.join(combined) + '\n', encoding='utf-8')
    resources = OUTPUT / 'resources/assets/erez_ntm'
    pictures = resources / 'textures/course'
    pictures.mkdir(parents=True, exist_ok=True)
    for identifier in figures_in_course:
        shutil.copyfile(media[identifier], pictures / media[identifier].name)
    armory = armory_index(index, recipes, names)
    course_data = {'version': 'NTM Decentralized Edition 1.0.0-beta.14', 'groups': groups,
                   'names': names, 'recipes': recipes, 'questions': faq, 'armory': armory}
    packed = resources / 'course/guide.json.gz'
    packed.parent.mkdir(parents=True, exist_ok=True)
    packed.write_bytes(gzip.compress(json.dumps(course_data, ensure_ascii=False, separators=(',', ':')).encode('utf-8'), mtime=0))

    taught_groups = {group for chapter in chapters for lesson in chapter['lessons'] for group in lesson.get('families', [])}
    proof = {'recipes': len(recipes), 'runtimeRecipeGroups': sorted(recipe_groups), 'lessonFamilies': sorted(taught_groups),
             'recipeGroupsLinkedToLessons': sorted(recipe_groups & taught_groups), 'recipeGroupsInIndex': sorted(recipe_groups - taught_groups),
             'chapters': len(chapters), 'lessons': len(quest_ids), 'questions': len(faq), 'figures': sorted(figures_in_course),
             'armoryItems': len(armory),
             'operatingInstructions': sorted(instructions), 'completionHints': len(quest_ids),
             'legacyQuestIds': sorted(LEGACY), 'guideSha256': digest(packed), 'indexSha256': digest(args.index)}
    write(OUTPUT / 'course-proof.json', proof)
    print(f"{len(recipes)} recipes, {len(quest_ids)} lessons, {len(faq)} explanations, {len(figures_in_course)} diagrams")


if __name__ == '__main__':
    main()
