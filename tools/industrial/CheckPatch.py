from pathlib import Path
import json,re,subprocess,zipfile
ROOT=Path(__file__).resolve().parents[2];STAGE=ROOT/'.verification/industrial-bootstrap-r1'
info=json.loads((STAGE/'candidate.json').read_text());base=ROOT/'.verification/vehicle-contacts-r1/interstice-0.7.0-preview.149-vehicle-contacts-1fa3ac98f4.jar'
def methods(jar):
 text=subprocess.check_output([str(ROOT/'.verification/toolchain/jdk-21.0.12.1+1/bin/javap.exe'),'-c','-p','-classpath',str(jar),'pro.erez.interstice.gear.FieldJournal'],encoding='utf8');out={};current=None
 for line in text.splitlines():
  if re.match(r'^  (?:public|private|protected).*\(.*\).*;$',line) or line=='  static {};':current=line.strip();out[current]=[]
  elif current and line.strip()!='}':out[current].append(re.sub(r'#\d+','#',line.rstrip()))
 return {k:'\n'.join(v).strip() for k,v in out.items()}
old,new=methods(base),methods(info['jar']);assert old.keys()==new.keys();changed=[k for k in old if old[k]!=new[k]]
assert set(changed)=={'public static void refresh(net.minecraft.world.item.ItemStack, net.minecraft.server.level.ServerPlayer);','static {};'},changed
with zipfile.ZipFile(base) as a,zipfile.ZipFile(info['jar']) as b:
 before={n:a.read(n) for n in a.namelist()};after={n:b.read(n) for n in b.namelist()}
 for n,v in before.items():
  if n.startswith('data/') or n.startswith('assets/') and '/lang/' not in n or n.endswith('.class') and n!='pro/erez/interstice/gear/FieldJournal.class':assert after[n]==v,n
 for lang in ['ru_ru','en_us']:
  n=f'assets/interstice/lang/{lang}.json';original=json.loads(before[n]);current=json.loads(after[n]);assert all(current[k]==v for k,v in original.items()),lang
report=dict(passed=True,changed_methods=changed,other_methods_preserved=len(old)-2,all_old_data_models_textures_classes_except_journal_preserved=True,all_old_translations_preserved=True)
(STAGE/'patch-check.json').write_text(json.dumps(report,indent=2)+'\n');print(json.dumps(report))
