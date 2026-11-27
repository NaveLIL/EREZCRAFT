from pathlib import Path
import json
ROOT=Path(__file__).resolve().parents[2]
for lang,label in [('en_us','%1$s was struck by a vehicle'),('ru_ru','%1$s попал под транспорт')]:
 p=ROOT/f'src/main/resources/assets/interstice/lang/{lang}.json';d=json.loads(p.read_text('utf-8'))
 d['death.attack.interstice.vehicle_impact']=label;d['death.attack.interstice.vehicle_impact.player']=label+' (%2$s)'
 p.write_text(json.dumps(d,ensure_ascii=False,indent=2)+'\n','utf-8')
