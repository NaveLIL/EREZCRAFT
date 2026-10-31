"""Read-only inheritance of owner preferences into new disposable profiles."""
from pathlib import Path
import hashlib

def digest(data):
    return hashlib.sha256(data).hexdigest()

def seed_options(source_profile, new_profile, overrides=None):
    source=Path(source_profile).resolve();target=Path(new_profile).resolve()
    assert source!=target and '.verification' in target.parts, 'Disposable destination required'
    original=source/'options.txt';destination=target/'options.txt'
    assert original.is_file() and not original.is_symlink() and not destination.exists()
    data=original.read_bytes();assert 0<len(data)<=2*1024**2
    text=data.decode('utf8');assert any(l.startswith('version:') for l in text.splitlines())
    overrides=dict(overrides or {})
    assert not any(k.startswith('sound') for k in overrides), 'Tests must retain owner audio preferences'
    assert all(':' not in k and '\n' not in k and '\n' not in str(v) for k,v in overrides.items())
    missing=dict(overrides);lines=[]
    for line in text.splitlines():
        key=line.partition(':')[0]
        if key in overrides:lines.append(f'{key}:{overrides[key]}');missing.pop(key,None)
        else:lines.append(line)
    lines.extend(f'{k}:{v}' for k,v in missing.items())
    inherited=('\n'.join(lines)+'\n').encode('utf8') if overrides else data
    destination.write_bytes(inherited)
    assert original.read_bytes()==data, 'Source preferences changed while preparing test'
    def sound(raw):return {line.partition(':')[0]:line.partition(':')[2] for line in raw.decode('utf8').splitlines() if line.startswith('sound')}
    assert sound(data)==sound(inherited)
    return {'owner_options_sha256':digest(data),'seeded_options_sha256':digest(inherited),'sound_keys_inherited':len(sound(data)),
            'overridden_keys':sorted(overrides),'all_other_option_lines_inherited':True,'owner_options_written':False,
            'worlds_or_credentials_copied':False}
