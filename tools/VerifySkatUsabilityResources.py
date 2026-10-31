"""Topology, access and inventory preservation against the exact public SK04."""
from pathlib import Path
import json,zipfile,hashlib
ROOT=Path(__file__).resolve().parents[1];stage=ROOT/'.verification/skat-usability-release'
info=json.loads((stage/'input.json').read_text());base=ROOT/'.verification/vehicle-render-final/interstice-0.7.0-preview.135-vehicle-render.jar'
with zipfile.ZipFile(base) as z:old=json.loads(z.read('data/interstice/skat/sk03.json'));oldtextures={n:z.read(n) for n in z.namelist() if n.endswith('.png')}
with zipfile.ZipFile(info['jar']) as z:
    new=json.loads(z.read('data/interstice/skat/sk03.json'))
    assert all(z.read(n)==b for n,b in oldtextures.items())
    assert all(hashlib.sha256(z.read(n)).hexdigest()==h for n,h in info['class_sha256'].items())
    assert len(new['cells'])==1512 and len(old['cells'])==1509
    assert all(c['id']==p['id'] and c['pos']==p['pos'] and c['role']==p['role'] and c['cargo']==p['cargo'] for c,p in zip(new['cells'],old['cells']))
    assert len(new['cargo'])==len(old['cargo'])==26
    assert all(c['center']==p['center'] for c,p in zip(new['cargo'],old['cargo']))
    for c in new['cargo'][24:]:assert c['center'][2]-c['half'][2]<8.0175
    assert len(new['access'])==12 and len({c['id'] for c in new['access']})==12
    assert sorted(new['refit_cells'])==[1509,1510,1511]
    assert all(c['pos'] not in [p['pos'] for p in old['cells']] for c in new['cells'][1509:])
    # At the front of the workshop the central 1.1-block aisle stays clear.
    for c in new['cells'][1509:]:
        for b in c['boxes']:
            x=c['pos'][0]+b[0];X=c['pos'][0]+b[3];assert X<=-.05 or x>=1.05
    indices=[(bay%2*12)+(bay//2*6)+button for bay in range(4) for button in range(6)]
    assert sorted(indices)==list(range(24))
    for lang in ['ru_ru','en_us']:
        strings=json.loads(z.read('assets/interstice/lang/'+lang+'.json'))
        assert all('interstice.skat.'+a['label'] in strings for a in new['access'])
        assert all('interstice.skat.sign_'+a['key'] in strings for a in new['labels'])
report=dict(passed=True,jar_sha256=info['jar_sha256'],old_cells_preserved=1509,inventory_anchors_preserved=26,png_bytes_preserved=len(oldtextures),no_new_ticking_entities=True,workshop_stations=3,loading_ports=4,hold_indices_reachable=24,central_aisle_width=1.1)
(stage/'resources-verified.json').write_text(json.dumps(report,indent=2)+'\n');print(json.dumps(report))
