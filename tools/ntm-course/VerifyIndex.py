"""Verify coverage against the pinned NTM archive and its successful dedicated registry capture."""
import argparse
from collections import Counter
import json
from pathlib import Path
from zipfile import ZipFile

from BuildIndex import DEFAULT_PACK, NTM_FILE, NTM_SHA256, RECIPE, ROOT, sha


def read_tag(pack, mod, path):
    jar = next((pack / 'mods').glob(mod))
    with ZipFile(jar) as archive:
        return json.loads(archive.read(f'data/c/tags/item/{path}.json'))['values']


def verify(pack, index_path, runtime_path):
    archive = pack / 'mods' / NTM_FILE
    assert sha(archive) == NTM_SHA256
    index = json.loads(index_path.read_text(encoding='utf-8'))
    runtime = json.loads(runtime_path.read_text(encoding='utf-8'))
    report = index['coverage']
    assert runtime['passed'] and report['runtimeEvidenceBound']
    assert index['runtime']['sha256'] == sha(runtime_path)
    rows_by_id = {row['id']: row for row in index['recipes']}
    runtime_by_id = {row['id']: row for row in runtime['recipes']}
    assert len(rows_by_id) == report['indexed'] == len(index['recipes'])
    assert len(runtime_by_id) == len(runtime['recipes'])

    archive_ids = set()
    with ZipFile(archive) as source:
        for path in source.namelist():
            if match := RECIPE.fullmatch(path):
                row_id = match[1] + ':' + match[2]
                archive_ids.add(row_id)
                line = rows_by_id[row_id]
                assert line['status'] in {'active', 'not_loaded'}
                assert {'origin': NTM_FILE, 'path': path} in line['declarations']
                if line['status'] == 'not_loaded':
                    assert line['data'] == json.loads(source.read(path))
    assert len(archive_ids) == report['packaged'] == 6227
    active_ids = {key for key, row in rows_by_id.items() if row['status'] in {'active', 'dynamic'}}
    assert active_ids == runtime_by_id.keys()
    for key, runtime_row in runtime_by_id.items():
        row = rows_by_id[key]
        for field in ('type', 'serializer', 'data'):
            assert row[field] == runtime_row[field], f'{key}: unexpected {field}'

    statuses = Counter(row['status'] for row in rows_by_id.values())
    assert set(statuses) == {'active', 'dynamic', 'not_loaded'}
    assert all(row['availabilityReason'] == 'condition_false' for row in rows_by_id.values() if row['status'] == 'not_loaded')
    assert statuses == {'active': 5937, 'dynamic': 5, 'not_loaded': 290}
    assert all(row['type'] == 'create:cutting' for row in rows_by_id.values() if row['status'] == 'dynamic')
    assert not runtime['unserializedRecipes']
    assert len(runtime['machineTables']) == 51
    assert all(rows_by_id[key]['type'] == table for table, ids in runtime['machineTables'].items() for key in ids)
    assert len(runtime['auxiliaryResources']) == report['auxiliaryResources']
    assert all(index['auxiliaryResources'][key]['data'] == value['data'] for key, value in runtime['auxiliaryResources'].items())
    assert sum('special' in row for row in rows_by_id.values()) == report['stateDependentCrafting'] == 7

    press = 'hbm:press/press.plate_lead'
    shredder = 'hbm:shredder/shredder.ores_lead'
    assert rows_by_id[press]['inputs'] == ['#c:ingots/lead']
    assert rows_by_id[press]['outputs'] == ['hbm:plate_lead']
    assert rows_by_id[shredder]['inputs'] == ['#c:ores/lead']
    for id_ in (press, shredder):
        assert rows_by_id[id_]['status'] == 'active'
    for prefix, ns in [('Mekanism-1.21.1-*.jar', 'mekanism'), ('Modern-Industrialization-*.jar', 'modern_industrialization')]:
        for tag in ('ingots/lead', 'ores/lead'):
            assert any(isinstance(key, str) and key.startswith(ns + ':') for key in read_tag(pack, prefix, tag))
    assert index['localization']['hbm:plate_lead']['ru_ru']
    assert index['localization']['minecraft:apple']['ru_ru']
    assert index['localization']['material:aluminum']['ru_ru']

    return {'passed': True, 'indexSha256': sha(index_path), 'runtimeSha256': sha(runtime_path),
            'ntmSha256': NTM_SHA256, 'modVersion': runtime['modVersions']['hbm'],
            'packagedRecipes': len(archive_ids), 'indexedRecipeIds': len(rows_by_id), 'statuses': statuses,
            'machineTables': len(runtime['machineTables']), 'auxiliaryResources': len(runtime['auxiliaryResources']),
            'stateDependentCrafting': report['stateDependentCrafting'], 'serializedRuntimeRows': len(runtime_by_id),
            'russianLabels': sum('ru_ru' in label for label in index['localization'].values()),
            'crossModLeadTags': ['mekanism', 'modern_industrialization'],
            'crossModLeadRecipes': [press, shredder], 'runtimeOverridesMatch': True}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--pack', type=Path, default=DEFAULT_PACK)
    parser.add_argument('--index', type=Path, default=ROOT / '.verification/ntm-course/index.json')
    parser.add_argument('--runtime', type=Path, required=True)
    parser.add_argument('--output', type=Path, default=ROOT / '.verification/ntm-course/coverage-proof.json')
    args = parser.parse_args()
    summary = verify(args.pack, args.index, args.runtime)
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(summary, indent=2) + '\n', encoding='utf-8')
    print(json.dumps(summary, indent=2))


if __name__ == '__main__':
    main()
