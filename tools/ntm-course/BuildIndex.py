"""Build the Russian NTM reference index from a pinned Minecraft pack and observed recipe registry."""
import argparse
from collections import Counter, defaultdict
from contextlib import contextmanager
import hashlib
import json
from pathlib import Path
import re
import tomllib
from zipfile import ZipFile


ROOT = Path(__file__).resolve().parents[2]
DEFAULT_PACK = ROOT / '.verification/port-market/launcher-trial-4/source'
DEFAULT_VANILLA_ASSETS = Path('D:/EREZCRAFT/data/stable/runtime/assets')
OUT = ROOT / '.verification/ntm-course/index.json'
NTM_FILE = 'ntm-decentralized-neoforge-1.21.1-1.0.0-beta.14.jar'
NTM_SHA256 = '13ca8d280c492993ab7b8918d5758312e019bbb4fadfb0b8028ab0c640da1891'
RECIPE = re.compile(r'data/([a-z0-9_.-]+)/recipes?/([a-z0-9_./-]+)\.json\Z')
LANGUAGE = re.compile(r'assets/([a-z0-9_.-]+)/lang/(ru_ru|en_us)\.json\Z')
RESOURCE_ID = re.compile(r'#?[a-z0-9_.-]+:[a-z0-9_./-]+\Z')
MATERIAL = re.compile(r'[a-z0-9_./-]+\Z')
CONDITION_FIELDS = ('neoforge:conditions', 'forge:conditions', 'conditions')
INPUT_FIELDS = (
    'ingredient', 'ingredients', 'input', 'inputs', 'input_items', 'input_fluids', 'input_materials',
    'input_state', 'key', 'targets', 'item', 'feed', 'pcb', 'solder',
)
OUTPUT_FIELDS = (
    'result', 'results', 'output', 'outputs', 'output_items', 'output_fluids', 'output_material',
    'output_material_2', 'output_materials', 'products', 'dead_end_items',
)
SPECIAL_CRAFTING = {
    'hbm:cargo_shell': ('Грузовой снаряд', 'Результат хранит данные вложенного предмета. В таблице JEI проверяйте допустимые варианты.'),
    'hbm:duct_retype': ('Назначить жидкость трубе', 'Жидкость берётся из идентификатора. Заготовка и результат имеют один тип трубы, меняется метка жидкости.'),
    'hbm:duct_untype': ('Сбросить метку жидкости', 'Труба с назначенной жидкостью возвращается к обычному виду. Материал трубы сохраняется.'),
    'hbm:grenade_assembly': ('Особая сборка гранаты', 'Варианты вычисляются по игровым компонентам. Смотрите вкладку сборки в JEI.'),
    'hbm:mku': ('Особый рецепт MKU', 'Комбинация зависит от сида мира. Одинаковый рецепт для всех миров отсутствует.'),
    'hbm:rbmk_fuel_disassembly': ('Разборка стержня РБМК', 'Состав выдачи зависит от самого игрового стержня и его состояния.'),
    'hbm:scraps_split': ('Разделить порцию лома', 'Рецепт делит содержимое порции, когда материала хватает хотя бы на две части.'),
}


def sha(path):
    with path.open('rb') as file:
        return hashlib.file_digest(file, 'sha256').hexdigest()


def pack_sha(path):
    if not path.is_dir():
        return sha(path)
    digest = hashlib.sha256()
    for member in sorted(path.rglob('*')):
        if member.is_symlink():
            raise ValueError(f'Symbolic link inside data pack: {member}')
        if member.is_file():
            digest.update(member.relative_to(path).as_posix().encode('utf-8') + b'\0' + sha(member).encode('ascii') + b'\n')
    return digest.hexdigest()


@contextmanager
def scan(path):
    if path.is_dir():
        paths = {f.relative_to(path).as_posix(): f for f in path.rglob('*.json') if f.is_file()}
        yield sorted(paths), lambda name: paths[name].read_bytes()
    else:
        with ZipFile(path) as file:
            yield sorted(file.namelist()), file.read


def load_json(content, source):
    try:
        return json.loads(content.decode('utf-8-sig'))
    except (ValueError, UnicodeError) as exc:
        raise ValueError(f'{source}: {exc}') from exc


def refers_ntm(value):
    if isinstance(value, str):
        return value.startswith(('hbm:', '#hbm:'))
    if isinstance(value, list):
        return any(map(refers_ntm, value))
    if isinstance(value, dict):
        return any(map(refers_ntm, value.values()))
    return False


def refs(value):
    if isinstance(value, str):
        if RESOURCE_ID.fullmatch(value):
            yield value
    elif isinstance(value, list):
        for item in value:
            yield from refs(item)
    elif isinstance(value, dict):
        for key, child in value.items():
            if key in {'components', 'component_predicates', 'type_data'}:
                continue
            if key == 'tag' and isinstance(child, str) and RESOURCE_ID.fullmatch(child):
                yield '#' + child.lstrip('#')
            elif key == 'material' and isinstance(child, str) and MATERIAL.fullmatch(child):
                yield 'material:' + child
            else:
                yield from refs(child)


def reference_set(data, fields):
    return {item for field in fields for item in refs(data.get(field))}


def declarations(mods, optional_packs):
    rows = defaultdict(list)
    languages = dict(ru_ru={}, en_us={})
    auxiliary = {}
    errors = []
    for source in [*mods, *optional_packs]:
        is_ntm = source.name == NTM_FILE
        with scan(source) as (names, read):
            for name in names:
                match = RECIPE.fullmatch(name)
                lang = LANGUAGE.fullmatch(name)
                is_aux = is_ntm and name.startswith(('data/hbm/hbm/', 'data/hbm/fluid_property/', 'data/hbm/qmaw/')) and name.endswith('.json')
                if not (match or lang or is_aux):
                    continue
                try:
                    data = load_json(read(name), f'{source.name}!{name}')
                except ValueError as error:
                    if is_ntm or match and match[1] == 'hbm':
                        raise
                    errors.append(f'{source.name}!{name}')
                    continue
                if lang and isinstance(data, dict):
                    languages[lang[2]].update({key: value for key, value in data.items() if isinstance(value, str)})
                elif is_aux:
                    key = 'hbm:' + name.removeprefix('data/hbm/')
                    auxiliary[key] = {'origin': source.name, 'data': data}
                elif match and isinstance(data, dict) and (is_ntm or match[1] == 'hbm' or refers_ntm(data)):
                    row_id = match[1] + ':' + match[2]
                    rows[row_id].append({'origin': source.name, 'path': name, 'data': data})
    return rows, languages, auxiliary, errors


def availability(conditions, runtime):
    verdicts = [check_condition(condition, runtime['recipeFlags'], runtime['modVersions']) for condition in conditions]
    if False in verdicts:
        return 'condition_false'
    return 'condition_unknown' if None in verdicts else 'absent_from_recipe_manager'


def check_condition(condition, flags, mod_versions):
    if not isinstance(condition, dict):
        return None
    kind = condition.get('type')
    if kind == 'hbm:flag':
        name = condition.get('name', '')
        if not isinstance(name, str) or name.lstrip('!') not in flags:
            return None
        return flags[name.lstrip('!')] != name.startswith('!')
    if kind == 'neoforge:mod_loaded':
        return condition.get('modid') in mod_versions
    if kind in {'neoforge:false', 'neoforge:true'}:
        return kind.endswith(':true')
    if kind == 'neoforge:not':
        v = check_condition(condition.get('value'), flags, mod_versions)
        return None if v is None else not v
    if kind in {'neoforge:and', 'neoforge:or'}:
        values = condition.get('values', [])
        outcomes = [check_condition(v, flags, mod_versions) for v in values]
        decisive = kind == 'neoforge:or'
        if decisive in outcomes:
            return decisive
        return None if None in outcomes else not decisive
    return None


def index_recipe(recipe_id, declared, live, runtime):
    if live:
        status = 'active' if declared else 'dynamic'
        source = live.get('resourcePack', 'runtime')
        # Server manager has already applied pack order. The winning raw JSON comes from that server.
        data = live.get('data') if live.get('data') is not None else declared[-1]['data'] if declared else {}
    else:
        status = 'declared' if runtime is None else 'not_loaded'
        source = declared[-1]['origin']
        data = declared[-1]['data']
    kind = live.get('type') if live else data.get('type', 'unknown')
    serializer = live.get('serializer') if live else data.get('type', kind)
    path = recipe_id.split(':', 1)[1]
    group = path.split('/', 1)[0] if '/' in path else 'root'
    conditions = [condition for key in CONDITION_FIELDS if isinstance(data.get(key), list) for condition in data[key]]
    inputs, outputs = reference_set(data, INPUT_FIELDS), reference_set(data, OUTPUT_FIELDS)
    members = data.get('materials')
    if data.get('type') == 'hbm:material_distribution' and members:
        outputs.update(refs(members))
    if live and not inputs:
        inputs.update(live.get('ingredients', []))
    if live and live.get('result'):
        outputs.add(live['result']['id'])
    row = dict(id=recipe_id, group=group, type=kind, serializer=serializer, origin=source, status=status,
               conditions=conditions, inputs=sorted(inputs), outputs=sorted(outputs), data=data)
    if recipe_id in SPECIAL_CRAFTING:
        title, explanation = SPECIAL_CRAFTING[recipe_id]
        row['special'] = {'kind': 'state_dependent', 'title': title, 'explanation': explanation}
    if kind == 'hbm:gas_centrifuge':
        row['stage'] = data['stage']
        if data.get('next'):
            row['nextStage'] = data['next']
    if status == 'not_loaded':
        row['availabilityReason'] = availability(conditions, runtime)
    if declared:
        row['declarations'] = [{key: value for key, value in origin.items() if key != 'data'} for origin in declared]
        if len(declared) > 1:
            row['overrides'] = declared
    if live:
        for key in ('machineName', 'pools', 'ingredients', 'result', 'generated'):
            if key in live:
                row[key] = live[key]
    return row


def localization(languages, rows, related_items):
    keys = set()
    for recipe in rows:
        for value in (*recipe['inputs'], *recipe['outputs'], *recipe.get('ingredients', [])):
            keys.add(value.lstrip('#'))
    keys.update(related_items)
    localized = {}
    for identifier in sorted(keys):
        namespace, path = identifier.split(':', 1)
        simple = path.replace('/', '.')
        if namespace == 'material':
            candidates = (f'hbmmat.{path}', f'material.{path}', f'material.hbm.{path}')
        else:
            candidates = [f'{x}.{namespace}.{simple}' for x in ('item', 'block', 'fluid', 'tag.item', 'tag.fluid')]
        labels = {language: next((translations[k] for k in candidates if k in translations), None)
                  for language, translations in languages.items()}
        if any(labels.values()):
            localized[identifier] = {key: value for key, value in labels.items() if value}
    return localized


def add_vanilla_language(languages, assets, index_id):
    if not assets or not (index := assets / 'indexes' / f'{index_id}.json').is_file():
        return None
    objects = load_json(index.read_bytes(), index)['objects']
    asset = objects['minecraft/lang/ru_ru.json']
    digest = asset['hash']
    obj = assets / 'objects' / digest[:2] / digest
    payload = obj.read_bytes()
    if hashlib.sha1(payload).hexdigest() != digest or len(payload) != asset['size']:
        raise ValueError('Vanilla Russian language asset does not match its local Mojang index')
    # A pack can supply its own override for any of these vanilla keys.
    languages['ru_ru'] = load_json(payload, obj) | languages['ru_ru']
    return digest


def read_runtime(path, pack, relevant_files, datapacks):
    if path is None:
        return None, False
    observed = load_json(path.read_bytes(), path)
    if observed.get('passed') is not True or observed.get('schemaVersion') != 1:
        raise ValueError('The runtime evidence must be a successful compatible export')
    if observed['modVersions'].get('hbm') != '1.0.0-beta.14':
        raise ValueError('Runtime export uses a different release of NTM')
    manifest = path.parent.parent / 'input.json'
    if not manifest.is_file():
        return observed, False
    proof = load_json(manifest.read_bytes(), manifest)
    jar_hashes = proof['includedJarSha256'] | proof['excludedClientJarSha256']
    current = {jar.name: sha(jar) for jar in relevant_files}
    config = {name: sha(pack / 'config' / name) for name in proof['configSha256']}
    declared_packs = {path.name: pack_sha(path) for path in datapacks}
    if current != jar_hashes or config != proof['configSha256'] or declared_packs != proof.get('datapackSha256', {}):
        raise ValueError('Runtime export was captured with different JARs, NTM configs or external datapacks')
    for name in declared_packs:
        if f'file/{name}' not in observed['loadedPacks']:
            raise ValueError(f'The expected data pack is not active: {name}')
    return observed, True


def build(pack, runtime_path, datapacks, outfile, vanilla_assets, vanilla_index):
    ntm = pack / 'mods' / NTM_FILE
    digest = sha(ntm)
    if digest != NTM_SHA256:
        raise ValueError('Expected the exact pinned EREZCRAFT beta.14 JAR')
    mods = sorted((pack / 'mods').glob('*.jar'))
    runtime, evidence_bound = read_runtime(runtime_path, pack, mods, datapacks)
    resource_packs = sorted((pack / 'resourcepacks').glob('*.zip'))
    declared, languages, auxiliary, parse_errors = declarations(mods, [*datapacks, *resource_packs])
    vanilla_language_sha1 = add_vanilla_language(languages, vanilla_assets, vanilla_index)
    live_rows = runtime['recipes'] if runtime else []
    live = {record['id']: record for record in live_rows}
    if len(live) != len(live_rows):
        raise ValueError('Duplicate recipe IDs in runtime evidence')
    rows = [index_recipe(key, declared[key], live.get(key), runtime) for key in sorted(declared.keys() | live.keys())]
    coverage = Counter(row['status'] for row in rows)
    group_counts = defaultdict(Counter)
    for row in rows:
        group_counts[row['group']][row['status']] += 1
    packaged_count = sum(source['origin'] == NTM_FILE for sources in declared.values() for source in sources)
    related_items = runtime.get('items', []) if runtime else []
    for key, value in (runtime.get('auxiliaryResources', {}) if runtime else {}).items():
        auxiliary[key] = {'origin': value['resourcePack'], 'status': 'observed', 'data': value['data']}
    config = pack / 'config/hbm-content.toml'
    content_config = tomllib.loads(config.read_text(encoding='utf-8'))
    pack_data = pack / 'config/erezcraft-pack.json'
    pack_meta = load_json(pack_data.read_bytes(), pack_data) if pack_data.is_file() else {}
    report = {
        'schemaVersion': 1,
        'pack': {'packVersion': pack_meta.get('packVersion'), 'ntmJar': NTM_FILE, 'ntmSha256': digest,
                 'contentConfig': content_config, 'contentConfigSha256': sha(config),
                 'vanillaRussianLanguageSha1': vanilla_language_sha1},
        'coverage': {'packaged': packaged_count, 'indexed': len(rows), **coverage,
                     'byGroup': {group: dict(stats) for group, stats in sorted(group_counts.items())},
                     'auxiliaryResources': len(auxiliary), 'runtimeEvidenceBound': evidence_bound,
                     'stateDependentCrafting': sum('special' in row for row in rows),
                     'parseFailuresOutsideNtm': parse_errors},
        'localization': localization(languages, rows, related_items),
        'recipes': rows,
        'auxiliaryResources': auxiliary,
    }
    if runtime:
        report['runtime'] = {key: runtime[key] for key in ('recipeManagerCount', 'loadedPacks', 'modVersions',
                             'recipeFlags', 'machineTables', 'blueprintPools', 'items', 'unserializedRecipes')}
        report['runtime']['sha256'] = sha(runtime_path)
    outfile.parent.mkdir(parents=True, exist_ok=True)
    outfile.write_text(json.dumps(report, ensure_ascii=False, separators=(',', ':')) + '\n', encoding='utf-8')
    print(json.dumps({'path': str(outfile), 'sha256': sha(outfile), 'packaged': packaged_count, 'indexed': len(rows),
                      'states': coverage, 'runtimeEvidenceBound': evidence_bound, 'groups': len(group_counts)}, indent=2))


def main():
    args = argparse.ArgumentParser(description=__doc__)
    args.add_argument('--pack', type=Path, default=DEFAULT_PACK)
    args.add_argument('--runtime', type=Path)
    args.add_argument('--datapack', type=Path, action='append', default=[])
    args.add_argument('--output', type=Path, default=OUT)
    args.add_argument('--vanilla-assets', type=Path, default=DEFAULT_VANILLA_ASSETS)
    args.add_argument('--vanilla-index', default='17')
    options = args.parse_args()
    if len({path.name for path in options.datapack}) != len(options.datapack):
        args.error('--datapack requires a unique name for each pack')
    build(options.pack, options.runtime, options.datapack, options.output, options.vanilla_assets, options.vanilla_index)


if __name__ == '__main__':
    main()
