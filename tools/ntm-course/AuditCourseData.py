"""Check a staged player book against the signed base, live recipes and rendered quest records."""
import argparse
import base64
from collections import Counter, defaultdict
import gzip
import hashlib
import json
from pathlib import Path
import re
from zipfile import ZipFile


ROOT = Path(__file__).resolve().parents[2]
WORK = ROOT / '.verification'
GUIDE = 'mods/erez-ntm-course-0.1.0.jar'
QUESTS = 'config/heracles/quests'
GROUPS = 'config/heracles/groups.txt'
HEADERS = ('Подготовь', 'По шагам', 'Что должно получиться', 'Как засчитывается', 'Если застрял', 'Куда дальше')


def read(path):
    return json.loads(path.read_text(encoding='utf-8-sig'))


def sha(path):
    with path.open('rb') as file:
        return hashlib.file_digest(file, 'sha256').hexdigest()


def unique(rows):
    result = {row['id']: row for row in rows}
    assert len(result) == len(rows), 'Duplicate IDs in records'
    return result


def inspect_quests(bundle, base, files, groups, guide):
    locations = defaultdict(set)
    links = {}
    recipes = {v for recipe in guide['recipes'] for v in recipe['outputs']}
    counts = Counter()
    lessons_by_task_types = Counter()
    item_ids = set()
    display = {}
    graph = {}
    section = {}
    figures = set()
    for path, source in files.items():
        if not path.startswith(QUESTS + '/'):
            continue
        quest = read(source)
        ident = source.stem
        graph[ident] = set(quest['dependencies'])
        page = quest['display']
        group_names = [group for group in page['groups'] if group.startswith('NTM ')]
        if not group_names:
            continue
        assert len(group_names) == 1 and group_names[0] in groups, ident
        group = group_names[0]
        point = tuple(page['groups'][group]['position'])
        assert point not in locations[group], (group, point)
        locations[group].add(point)
        title = json.loads(page['title'])['text']
        dest = (title, group)
        assert dest not in display, dest
        display[dest] = ident
        desc = page['description']
        offsets = [desc.index('## ' + header) for header in HEADERS]
        assert offsets == sorted(set(offsets)), ident
        for pos in offsets:
            assert desc[pos + 1].strip() and not desc[pos + 1].startswith('## '), ident
        section[ident] = desc[offsets[-1] + 1:]
        for line in desc:
            if '<img' in line:
                image = re.search(r'src="erez_ntm:textures/course/([a-z0-9_]+)\.png"', line)
                assert image and re.search(r'alt="[^"]+"', line), (ident, line)
                figures.add(image[1])
        lesson_task_types = set()
        for key, task in quest['tasks'].items():
            kind = task['type'].removeprefix('heracles:')
            counts[kind] += 1
            lesson_task_types.add(kind)
            if kind == 'advancement':
                for target in task['advancements']:
                    ns, name = target.split(':')
                    record = json.loads(bundle.read(f'data/{ns}/advancement/{name}.json'))
                    assert 'production' in record['criteria'], target
            elif kind == 'item':
                item_ids.add(task['item'])
                if task['item'].startswith('hbm:'):
                    assert task['item'] in recipes, (ident, key, task['item'])
                assert task['collection'] == 'AUTOMATIC' and task['amount'] > 0, (ident, key)
            else:
                assert kind == 'check', (ident, kind)
        lessons_by_task_types['+'.join(sorted(lesson_task_types))] += 1
        previous = base / path
        if previous.exists():
            saved = read(previous)
            assert set(saved['tasks']) == set(quest['tasks']), ident
            assert saved['dependencies'] == quest['dependencies'], ident
            for key, task in quest['tasks'].items():
                assert saved['tasks'][key]['type'] == task['type'], (ident, key)

    headings = {ident: key for key, ident in display.items()}
    clickable = 0
    for ident, lines in section.items():
        links[ident] = []
        new_format = lines[0].startswith('• [')
        if new_format:
            for line in filter(None, lines):
                link = re.fullmatch(r'• \[(.+?)\]\(erezquest:([a-z0-9_.-]+)\)(?: · (NTM \d+))?', line)
                assert link, (ident, line)
                text, target, chapter_label = link.groups()
                title, group = headings[target]
                expected_label = group.partition(' · ')[0] if group != headings[ident][1] else None
                assert text == title and chapter_label == expected_label, (ident, line, headings[target])
                links[ident].append(target)
                clickable += 1
        else:
            for line in lines:
                if not line:
                    break
                target = re.fullmatch(r'• «(.+)» · (.+)', line)
                assert target, (ident, line)
                links[ident].append(display[target.groups()])
        assert links[ident] and len(links[ident]) == len(set(links[ident])), ident
    reachable = set()
    stack = ['erez_ntm_intro']
    while stack:
        ident = stack.pop()
        if ident not in reachable:
            reachable.add(ident)
            stack.extend(links[ident])
    unlocked = set()
    while new := {key for key, deps in graph.items() if key not in unlocked and deps <= unlocked}:
        unlocked.update(new)
    assert links.keys() <= unlocked, 'Cycle or missing quest prerequisite'
    assert {name for name in groups if name.startswith('NTM ')} == set(locations)
    questions = guide['questions']
    assert {q['lesson'] for q in questions} == set(links), 'Missing or stale FAQ entry'
    for q in questions:
        assert q['question'].strip() and q['answer'].strip() and (q['image'] is None or q['image'] in figures)
    actual_images = {Path(name).stem for name in bundle.namelist()
                     if name.startswith('assets/erez_ntm/textures/course/') and name.endswith('.png')}
    assert actual_images == figures, 'Orphan or absent course image'
    return {'chapters': len(locations), 'lessons': len(links), 'sectionsPerLesson': len(HEADERS),
            'reachableByPrerequisites': len(set(links) & unlocked), 'reachableByReadingNext': len(reachable),
            'missingFromReadingRoute': sorted(links.keys() - reachable), 'clickableDestinations': clickable,
            'destinations': sum(map(len, links.values())), 'tasks': dict(counts),
            'lessonsByTaskTypes': dict(lessons_by_task_types),
            'distinctRequestedItems': len(item_ids), 'questions': len(questions), 'images': len(figures)}


def inspect_recipes(guide, runtime, index):
    observed = unique(runtime['recipes'])
    listed = unique(guide['recipes'])
    assert runtime['passed'] and set(observed) == set(listed)
    inactive = {r['id'] for r in index['recipes'] if r['status'] == 'not_loaded'}
    assert inactive.isdisjoint(listed)
    missing = defaultdict(set)
    tested = Counter()
    weighted_groups = 0
    checked_groups = 0
    for ident, row in listed.items():
        raw = observed[ident]
        assert row['type'] == raw['type'] and row['data'] == raw['data'], ident
        assert row['group'] in guide['groups'], row['group']
        has_slots = 'inputSlots' in row
        for group in raw['data'].get('output_items', []):
            if not isinstance(group, list):
                continue
            weighted_groups += 1
            if has_slots:
                expected_group = Counter((entry['data']['id'], entry['data'].get('count', 1), entry['weight'])
                                         for entry in group)
                assert any(Counter((v['id'], v.get('count', 1), v.get('weight')) for v in slot) == expected_group
                           for slot in row['outputSlots']), ident
                checked_groups += 1
        for prefix, fields in (('input', ['input_fluids', 'input_materials', 'pcb', 'solder']),
                               ('output', ['output_fluids', 'output_materials', 'output_material', 'output_material_2',
                                           'materials'])):
            expected = defaultdict(Counter)
            for field in fields:
                val = raw['data'].get(field, [])
                for entry in val if isinstance(val, list) else [val]:
                    if field.endswith('_fluids'):
                        name = entry['type']
                        if name == 'minecraft:empty':
                            if has_slots:
                                assert name not in row[prefix + 's'], ident
                            continue
                        intake = prefix == 'input'
                        silex = intake and row['type'] == 'hbm:silex'
                        quantity = raw['data']['fluid_consumed'] if silex else entry['amount']
                        unit = 'mb_tick' if intake and row['type'] == 'hbm:fusion' else 'mb'
                    elif 'material' in field:
                        name, quantity = 'material:' + entry['material'], entry['amount']
                        unit = 'material'
                    else:
                        name, quantity = entry['ingredient'], entry.get('count', 1)
                        unit = None
                    expected[name, unit, entry.get('pressure', 0)][field] += quantity
            for (name, unit, pressure), totals in expected.items():
                tested[prefix] += 1
                if has_slots:
                    # A single slot's alternatives describe one choice; they cannot contribute multiple copies.
                    quantity = sum(max((v.get('count', 1) for v in slot
                                        if v['id'] == name and v.get('unit') == unit and
                                        v.get('pressure', 0) == pressure), default=0) for slot in row[prefix + 'Slots'])
                else:
                    amount = row[prefix + 'Amounts'].get(name, {})
                    quantity = amount.get('count', 0)
                    if unit in ('mb', 'mb_tick') and not amount.get('fluid'):
                        quantity = 0
                # A material or fluid cannot be augmented by ordinary ingredient slots. PCB/solder can.
                expected_total = sum(totals.values())
                enough = quantity == expected_total if unit else quantity >= expected_total
                if name in row[prefix + 's'] and enough:
                    continue
                for field in totals:
                    missing[field].add(ident)
    return {'active': len(listed), 'disabledAbsentFromBook': len(inactive), 'rawRecipesEqual': len(observed),
            'groups': len({r['group'] for r in listed.values()}), 'machineTables': len(runtime['machineTables']),
            'quantitiesChecked': dict(tested), 'weightedGroups': weighted_groups, 'weightedGroupsEncoded': checked_groups,
            'recipesMissingQuantitiesByField': {k: len(v) for k, v in missing.items()},
            'recipesMissingAnyQuantity': len(set().union(*missing.values()))}


def inspect_armory(guide, runtime, index, receipt):
    items = unique(guide['armory'])
    assert len(items) == receipt['course']['armoryItems']
    registered = set(runtime['items'])
    indexed = Counter(item for recipe in index['recipes'] if recipe['status'] in ('active', 'dynamic')
                      for item in set(recipe['outputs']) if item in items)
    for ident, row in items.items():
        assert ident in registered and row['group'].strip(), ident
        names = index['localization'][ident]
        assert row['english'] == re.sub('§[0-9a-fk-or]', '', names['en_us'], flags=re.I), ident
        assert guide['names'][ident] == re.sub('§[0-9a-fk-or]', '', names['ru_ru'], flags=re.I), ident
        assert row['recipeCount'] == indexed[ident], (ident, row['recipeCount'], indexed[ident])
    families = ('hbm:gun_', 'hbm:ammo_standard_', 'hbm:ammo_secret_')
    for ident in registered:
        if ident.startswith(families) and ident in index['localization'] and index['localization'][ident].get('ru_ru'):
            assert ident in items, ident
    return {'registeredItems': len(items), 'groups': dict(Counter(r['group'] for r in items.values())),
            'withExplicitRecipeResult': len(indexed), 'withoutExplicitRecipeResult': len(items) - len(indexed)}


def audit(candidate, base, signed, runtime_path, index_path):
    receipt = read(candidate / 'manifest.json')
    signed_base = json.loads(base64.b64decode(read(signed)['payload']))
    assert signed_base['sequence'] == receipt['baseRelease']
    base_rows = {r['path']: r for r in signed_base['files']}
    files = {path: base / path for path in base_rows if path in (GUIDE, GROUPS) or path.startswith(QUESTS + '/')}
    for path, file in files.items():
        assert sha(file) == base_rows[path]['sha256'], path
    for row in receipt['paths']:
        path = row['path']
        file = candidate / 'overlay' / path
        assert row['previousSha256'] == base_rows.get(path, {}).get('sha256'), path
        assert sha(file) == row['sha256'] and file.stat().st_size == row['size'], path
        files[path] = file
    index = read(index_path)
    assert sha(runtime_path) == index['runtime']['sha256']
    runtime_input = read(runtime_path.parent.parent / 'input.json')
    runtime_jars = runtime_input['includedJarSha256'] | runtime_input['excludedClientJarSha256']
    current_jars = {Path(path).name: row['sha256'] for path, row in base_rows.items() if path.startswith('mods/')}
    assert current_jars == runtime_jars | {Path(GUIDE).name: base_rows[GUIDE]['sha256']}
    for name, digest in runtime_input['configSha256'].items():
        assert digest == base_rows[f'config/{name}']['sha256'] == sha(base / 'config' / name), name
    with ZipFile(files[GUIDE]) as bundle:
        assert not any('/recipe/' in name or '/recipes/' in name or '/tags/' in name for name in bundle.namelist())
        guide_bytes = bundle.read('assets/erez_ntm/course/guide.json.gz')
        assert hashlib.sha256(guide_bytes).hexdigest() == receipt['course']['guideSha256']
        guide = json.loads(gzip.decompress(guide_bytes))
        groups = files[GROUPS].read_text(encoding='utf-8-sig').splitlines()
        quests = inspect_quests(bundle, base, files, groups, guide)
    runtime = read(runtime_path)
    recipes = inspect_recipes(guide, runtime, index)
    armory = inspect_armory(guide, runtime, index, receipt) if 'armoryItems' in receipt['course'] else None
    return {'passed': not quests['missingFromReadingRoute'] and not recipes['recipesMissingAnyQuantity'],
            'candidate': candidate.name, 'baseSequence': signed_base['sequence'],
            'capturedModHashesMatchedInBaseManifest': len(runtime_jars), 'ntmConfigFilesMatched': list(runtime_input['configSha256']),
            'runtimeSha256': sha(runtime_path), 'guideSha256': hashlib.sha256(guide_bytes).hexdigest(),
            'questBook': quests, 'recipeReference': recipes, 'armory': armory}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('candidate', type=Path)
    parser.add_argument('--base', type=Path, default=WORK / 'today-release62/source')
    parser.add_argument('--manifest', type=Path, default=WORK / 'today-release62/signed/releases/archipelago/techmagic-0-1-0-alpha-62-ntm-defense/manifest.json')
    parser.add_argument('--runtime', type=Path, default=WORK / 'ntm-course/runtime-kq536akf/server/ntm-live-recipes.json')
    parser.add_argument('--index', type=Path, default=WORK / 'ntm-course/index.json')
    parser.add_argument('--output', type=Path)
    args = parser.parse_args()
    report = audit(args.candidate, args.base, args.manifest, args.runtime, args.index)
    output = json.dumps(report, ensure_ascii=False, indent=2)
    if args.output:
        args.output.parent.mkdir(parents=True, exist_ok=True)
        args.output.write_text(output + '\n', encoding='utf-8')
        print(f"Audit saved to {args.output}")
    else:
        print(output)
    raise SystemExit(0 if report['passed'] else 1)


if __name__ == '__main__':
    main()
