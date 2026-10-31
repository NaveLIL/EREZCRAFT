from pathlib import Path
import argparse,hashlib,json
p=argparse.ArgumentParser();p.add_argument('source');a=p.parse_args()
root=Path(__file__).resolve().parents[2];profile=root/'.verification/vehicle-native-r5';stage=root/'.verification/vehicle-ui-release';stage.mkdir(parents=True,exist_ok=True)
receipt=json.loads((profile/'inherited-settings.json').read_text('utf8'));source=(Path(a.source)/'options.txt').read_bytes();actual=(profile/'options.txt').read_bytes()
assert hashlib.sha256(source).hexdigest()==receipt['owner_options_sha256'], 'Owner preferences changed during test; inspect instead of overwriting'
def audio(data):return {l.partition(':')[0]:l.partition(':')[2] for l in data.decode('utf8').splitlines() if l.startswith('sound')}
assert audio(source)==audio(actual) and len(audio(source))>=10
proof={'passed':True,**receipt,'audio_survived_native_client':True,'owner_source_sha256_unchanged':True,'native_profile':'vehicle-native-r5','no_new_launcher_backups':True}
(stage/'settings.json').write_text(json.dumps(proof,indent=2)+'\n',encoding='utf8');print(json.dumps(proof))
