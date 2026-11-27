import json
import struct
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
MODS = ROOT / '.verification/social-economy-r1/client/mods'

def strings(data):
    if data[:4] != b'\xca\xfe\xba\xbe':
        return []
    count = struct.unpack_from('>H', data, 8)[0]
    pos, idx, out = 10, 1, []
    sizes = {3: 4, 4: 4, 5: 8, 6: 8, 7: 2, 8: 2, 9: 4, 10: 4,
             11: 4, 12: 4, 15: 3, 16: 2, 17: 4, 18: 4, 19: 2, 20: 2}
    while idx < count:
        tag = data[pos]
        pos += 1
        if tag == 1:
            size = struct.unpack_from('>H', data, pos)[0]
            pos += 2
            out.append(data[pos:pos+size].decode('utf-8', errors='replace'))
            pos += size
        else:
            pos += sizes[tag]
        idx += 2 if tag in (5, 6) else 1
    return out

if __name__ == '__main__':
    out = {}
    for glob, terms in [('open-parties*', ['oclaims', 'opac', 'oparties']), ('emotecraft*', ['key.', 'keybind', 'openMenu']), ('couplesmod*', ['propos', 'marry', 'engagement']), ('exposure*', ['key.exposure', 'keybind.exposure'])]:
        jar = next(MODS.glob(glob))
        found = set()
        with zipfile.ZipFile(jar) as z:
            for name in z.namelist():
                if name.endswith('.class'):
                    for s in strings(z.read(name)):
                        if len(s) < 150 and not any(t in s for t in ['java/', 'Ljava']) and any(t.lower() in s.lower() for t in terms):
                            found.add(s)
        out[jar.name] = sorted(found)[:100]
    print(json.dumps(out))
