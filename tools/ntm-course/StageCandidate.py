"""Prepare a local managed course delta against a verified pack fixture."""
import argparse
import hashlib
import json
from pathlib import Path
import shutil
from zipfile import ZipFile


ROOT = Path(__file__).resolve().parents[2]
WORK = ROOT / '.verification/ntm-course'
BASE = ROOT / '.verification/port-market/launcher-trial-4/source'
GROUPS = 'config/heracles/groups.txt'
GUIDE = 'assets/erez_ntm/course/guide.json.gz'


def sha(file):
    with file.open('rb') as stream:
        return hashlib.file_digest(stream, 'sha256').hexdigest()


def main():
    args = argparse.ArgumentParser(description=__doc__)
    args.add_argument('revision', type=int)
    args.add_argument('--base', type=Path, default=BASE)
    args.add_argument('--changed-only', action='store_true')
    options = args.parse_args()
    number = options.revision
    assert 1 <= number < 100
    target = WORK / f'candidate-{number}'
    target.mkdir()
    course = WORK / 'generated'
    artifact = ROOT / 'build/libs/erez-ntm-course-0.1.0.jar'
    proof = json.loads((course / 'course-proof.json').read_text(encoding='utf8'))
    config = json.loads((options.base / 'config/erezcraft-pack.json').read_text(encoding='utf8'))
    base_release = config['deliveryRelease']
    assert isinstance(base_release, int) and base_release > 0
    with ZipFile(artifact) as bundle:
        assert hashlib.sha256(bundle.read(GUIDE)).hexdigest() == proof['guideSha256']
        for fig in proof['figures']:
            assert bundle.read(f'assets/erez_ntm/textures/course/{fig}.png').startswith(b'\x89PNG')
    changes = {f'mods/{artifact.name}': artifact, GROUPS: course / GROUPS}
    quest_inputs = course / 'config/heracles/quests'
    quests = sorted(quest_inputs.glob('*.json'))
    assert len(quests) == proof['lessons']
    changes.update({f'config/heracles/quests/{item.name}': item for item in quests})
    receipt = []
    for name, file in sorted(changes.items()):
        initial = options.base / name
        previous = sha(initial) if initial.is_file() else None
        current = sha(file)
        if options.changed_only and previous == current:
            continue
        dest = target / 'overlay' / name
        dest.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(file, dest)
        receipt.append({'path': name, 'size': dest.stat().st_size, 'sha256': current, 'policy': 'managed',
                        'previousSha256': previous})
    manifest = {'status': 'local unsigned candidate', 'baseRelease': base_release, 'baseNTM': '1.0.0-beta.14',
                'paths': receipt, 'course': proof}
    (target / 'manifest.json').write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + '\n', encoding='utf8')
    replaced = sum(row['previousSha256'] is not None for row in receipt)
    print(f'Local candidate with {len(receipt)} entries, {replaced} replacements. {target}')


if __name__ == '__main__':
    main()
